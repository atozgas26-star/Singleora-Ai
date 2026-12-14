import http from 'node:http';
import crypto from 'node:crypto';
import { URL } from 'node:url';
import WebSocket, { WebSocketServer } from 'ws';

/**
 * SIGNALORA AI — Minimal Read-Only DhanHQ API V2 HTTPS/WSS Backend Relay
 *
 * Purpose:
 * - Keeps DHAN_CLIENT_ID and DHAN_ACCESS_TOKEN exclusively on the Owner's server.
 * - Authenticates the private Android client using timing-safe Bearer token validation (OWNER_RELAY_TOKEN).
 * - Exposes ONLY read-only DhanHQ V2 market-data endpoints (REST + WebSocket).
 * - Hard-blocks all order placement, modification, cancellation, eDIS, kill-switch, and execution paths.
 */

const PORT = Number.parseInt(process.env.PORT || '8787', 10);
const HOST = process.env.HOST || '0.0.0.0';
const OWNER_RELAY_TOKEN = (process.env.OWNER_RELAY_TOKEN || '').trim();
const DHAN_CLIENT_ID = (process.env.DHAN_CLIENT_ID || '').trim();
const DHAN_ACCESS_TOKEN = (process.env.DHAN_ACCESS_TOKEN || '').trim();
const DHAN_REST_URL = (process.env.DHAN_REST_URL || 'https://api.dhan.co/v2').replace(/\/+$/, '');
const DHAN_WS_URL = (process.env.DHAN_WS_URL || 'wss://api-feed.dhan.co').replace(/\/+$/, '');
const DHAN_SCRIP_MASTER_CSV_URL =
  process.env.DHAN_SCRIP_MASTER_CSV_URL || 'https://images.dhan.co/api-data/api-scrip-master.csv';

const MAX_BODY_BYTES = 256 * 1024;

const PROHIBITED_ORDER_PATHS = [
  '/orders',
  '/super/orders',
  '/forever',
  '/edis',
  '/killswitch',
  '/positions/convert',
  '/sliceorder',
  '/tradebook',
  '/holdings',
  '/fundlimit',
];

// Explicit allowlist of read-only market-data relay routes -> official DhanHQ V2 paths
const ALLOWED_POST_ROUTES = new Map([
  ['/api/v1/dhan/quote', '/marketfeed/quote'],
  ['/api/v1/dhan/optionchain', '/optionchain'],
  ['/api/v1/dhan/optionchain/expirylist', '/optionchain/expirylist'],
  ['/api/v1/dhan/charts/intraday', '/charts/intraday'],
  ['/api/v1/dhan/charts/historical', '/charts/historical'],
]);

function timingSafeTokenEquals(a, b) {
  if (!a || !b) return false;
  const bufA = Buffer.from(a, 'utf8');
  const bufB = Buffer.from(b, 'utf8');
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function extractClientToken(req, parsedUrl) {
  const authHeader = (req.headers['authorization'] || '').trim();
  if (authHeader.toLowerCase().startsWith('bearer ')) {
    return authHeader.slice(7).trim();
  }
  const accessHeader = (req.headers['access-token'] || '').trim();
  if (accessHeader) return accessHeader;
  const queryToken = parsedUrl.searchParams.get('token');
  return queryToken ? queryToken.trim() : '';
}

function isAuthorizedClient(req, parsedUrl) {
  if (!OWNER_RELAY_TOKEN) return false;
  const provided = extractClientToken(req, parsedUrl);
  return timingSafeTokenEquals(provided, OWNER_RELAY_TOKEN);
}

function hasOrderExecutionPath(pathname) {
  const lower = pathname.toLowerCase();
  return PROHIBITED_ORDER_PATHS.some((blocked) => lower.includes(blocked));
}

function sendJson(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
  });
  res.end(body);
}

async function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(new Error('PAYLOAD_TOO_LARGE'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      const raw = Buffer.concat(chunks).toString('utf8');
      try {
        JSON.parse(raw || '{}');
        resolve(raw || '{}');
      } catch {
        reject(new Error('INVALID_JSON'));
      }
    });
    req.on('error', reject);
  });
}

function ensureServerDhanCredentials(res) {
  if (!DHAN_CLIENT_ID || !DHAN_ACCESS_TOKEN) {
    sendJson(res, 503, {
      errorCode: 'CONNECTION_NOT_CONFIGURED',
      errorMessage:
        'Server-side DHAN_CLIENT_ID or DHAN_ACCESS_TOKEN is not configured in environment variables.',
    });
    return false;
  }
  return true;
}

const server = http.createServer(async (req, res) => {
  const parsedUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  const pathname = parsedUrl.pathname;

  if (hasOrderExecutionPath(pathname)) {
    return sendJson(res, 403, {
      errorCode: 'ORDER_EXECUTION_PROHIBITED',
      errorMessage: 'SIGNALORA AI relay is strictly read-only. All order/trading endpoints are blocked.',
    });
  }

  if (!isAuthorizedClient(req, parsedUrl)) {
    return sendJson(res, 401, {
      errorCode: 'UNAUTHORIZED_RELAY_CLIENT',
      errorMessage: 'Missing or invalid Owner relay bearer token.',
    });
  }

  if (req.method === 'GET' && pathname === '/api/v1/health') {
    if (!ensureServerDhanCredentials(res)) return;
    try {
      const upstream = await fetch(`${DHAN_REST_URL}/profile`, {
        method: 'GET',
        headers: {
          Accept: 'application/json',
          'access-token': DHAN_ACCESS_TOKEN,
          'client-id': DHAN_CLIENT_ID,
        },
      });
      const text = await upstream.text();
      res.writeHead(upstream.status, {
        'Content-Type': 'application/json; charset=utf-8',
        'Cache-Control': 'no-store',
      });
      res.end(text);
    } catch (err) {
      sendJson(res, 502, {
        errorCode: 'DHAN_UPSTREAM_UNREACHABLE',
        errorMessage: err instanceof Error ? err.message : 'Unable to reach DhanHQ REST API',
      });
    }
    return;
  }

  if (req.method === 'GET' && pathname === '/api/v1/instruments') {
    try {
      const upstream = await fetch(DHAN_SCRIP_MASTER_CSV_URL, {
        method: 'GET',
        headers: { Accept: 'text/csv,text/plain,*/*' },
      });
      if (!upstream.ok) {
        return sendJson(res, upstream.status, {
          errorCode: 'INSTRUMENT_MASTER_UNAVAILABLE',
          errorMessage: `Dhan scrip master CSV returned HTTP ${upstream.status}`,
        });
      }
      const csv = await upstream.text();
      res.writeHead(200, {
        'Content-Type': 'text/csv; charset=utf-8',
        'Cache-Control': 'public, max-age=3600',
      });
      res.end(csv);
    } catch (err) {
      sendJson(res, 502, {
        errorCode: 'INSTRUMENT_MASTER_ERROR',
        errorMessage: err instanceof Error ? err.message : 'Failed to fetch Dhan scrip master CSV',
      });
    }
    return;
  }

  if (req.method === 'POST' && ALLOWED_POST_ROUTES.has(pathname)) {
    if (!ensureServerDhanCredentials(res)) return;
    let bodyText;
    try {
      bodyText = await readJsonBody(req);
    } catch (err) {
      const code = err instanceof Error && err.message === 'PAYLOAD_TOO_LARGE' ? 413 : 400;
      return sendJson(res, code, {
        errorCode: err instanceof Error ? err.message : 'BAD_REQUEST',
        errorMessage: 'Request body must be valid JSON within size limits.',
      });
    }

    const dhanPath = ALLOWED_POST_ROUTES.get(pathname);
    try {
      const upstream = await fetch(`${DHAN_REST_URL}${dhanPath}`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'application/json',
          'access-token': DHAN_ACCESS_TOKEN,
          'client-id': DHAN_CLIENT_ID,
        },
        body: bodyText,
      });
      const text = await upstream.text();
      res.writeHead(upstream.status, {
        'Content-Type': 'application/json; charset=utf-8',
        'Cache-Control': 'no-store',
      });
      res.end(text);
    } catch (err) {
      sendJson(res, 502, {
        errorCode: 'DHAN_UPSTREAM_ERROR',
        errorMessage: err instanceof Error ? err.message : 'DhanHQ upstream request failed',
      });
    }
    return;
  }

  sendJson(res, 404, {
    errorCode: 'ROUTE_NOT_FOUND',
    errorMessage: 'Only read-only DhanHQ V2 market-data relay routes are supported.',
  });
});

// Authenticated WSS relay -> official wss://api-feed.dhan.co (keeps Dhan credentials server-side)
const wss = new WebSocketServer({ noServer: true });

server.on('upgrade', (req, socket, head) => {
  const parsedUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  if (parsedUrl.pathname !== '/ws' && parsedUrl.pathname !== '/api/v1/ws') {
    socket.write('HTTP/1.1 404 Not Found\r\n\r\n');
    socket.destroy();
    return;
  }
  if (!isAuthorizedClient(req, parsedUrl)) {
    socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
    socket.destroy();
    return;
  }
  if (!DHAN_CLIENT_ID || !DHAN_ACCESS_TOKEN) {
    socket.write('HTTP/1.1 503 Service Unavailable\r\n\r\n');
    socket.destroy();
    return;
  }
  wss.handleUpgrade(req, socket, head, (clientWs) => {
    wss.emit('connection', clientWs);
  });
});

wss.on('connection', (clientWs) => {
  const upstreamUrl =
    `${DHAN_WS_URL}?version=2&token=${encodeURIComponent(DHAN_ACCESS_TOKEN)}` +
    `&clientId=${encodeURIComponent(DHAN_CLIENT_ID)}&authType=2`;

  const upstreamWs = new WebSocket(upstreamUrl);
  const pendingClientFrames = [];

  upstreamWs.on('open', () => {
    while (pendingClientFrames.length > 0) {
      const next = pendingClientFrames.shift();
      if (upstreamWs.readyState === WebSocket.OPEN) {
        upstreamWs.send(next.data, { binary: next.isBinary });
      }
    }
  });

  // Pass through official Dhan binary packets (or text frames) without modification
  upstreamWs.on('message', (data, isBinary) => {
    if (clientWs.readyState === WebSocket.OPEN) {
      clientWs.send(data, { binary: isBinary });
    }
  });

  upstreamWs.on('close', (code, reason) => {
    if (clientWs.readyState === WebSocket.OPEN) {
      clientWs.close(code || 1000, reason?.toString() || 'DhanHQ upstream closed');
    }
  });

  upstreamWs.on('error', () => {
    if (clientWs.readyState === WebSocket.OPEN) {
      clientWs.close(1011, 'DhanHQ upstream WebSocket error');
    }
  });

  // Allow ONLY DhanHQ subscribe/unsubscribe frames (RequestCode 15, 17, 21, 22)
  clientWs.on('message', (data, isBinary) => {
    if (isBinary) return;
    try {
      const msg = JSON.parse(data.toString('utf8'));
      const allowedCodes = new Set([15, 17, 21, 22]);
      if (!allowedCodes.has(Number(msg.RequestCode))) {
        return;
      }
      const cleanFrame = JSON.stringify({
        RequestCode: Number(msg.RequestCode),
        InstrumentCount: Number(msg.InstrumentCount || (Array.isArray(msg.InstrumentList) ? msg.InstrumentList.length : 0)),
        InstrumentList: Array.isArray(msg.InstrumentList) ? msg.InstrumentList.slice(0, 100) : [],
      });
      if (upstreamWs.readyState === WebSocket.OPEN) {
        upstreamWs.send(cleanFrame, { binary: false });
      } else if (upstreamWs.readyState === WebSocket.CONNECTING) {
        pendingClientFrames.push({ data: cleanFrame, isBinary: false });
      }
    } catch {
      // Ignore malformed JSON frames
    }
  });

  clientWs.on('close', () => {
    if (upstreamWs.readyState === WebSocket.OPEN || upstreamWs.readyState === WebSocket.CONNECTING) {
      upstreamWs.close(1000, 'Client disconnected');
    }
  });
});

server.listen(PORT, HOST, () => {
  console.log(
    `[signalora-dhan-relay] Read-only DhanHQ V2 relay listening on http://${HOST}:${PORT} (order APIs permanently blocked)`,
  );
});
