import http from 'node:http';
import { GrowwApiClient } from './growwClient.mjs';

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    ...extraHeaders
  });
  res.end(body);
}

export function createRateLimiter({ maxRequests = 60, windowMs = 60_000 } = {}) {
  const buckets = new Map();
  return function checkLimit(clientKey) {
    const now = Date.now();
    const entry = buckets.get(clientKey);
    if (!entry || now - entry.windowStart >= windowMs) {
      buckets.set(clientKey, { windowStart: now, count: 1 });
      return { allowed: true, remaining: Math.max(0, maxRequests - 1) };
    }
    if (entry.count >= maxRequests) {
      return { allowed: false, remaining: 0 };
    }
    entry.count += 1;
    return { allowed: true, remaining: Math.max(0, maxRequests - entry.count) };
  };
}

export function createProxyServer({ env = process.env, fetchImpl = globalThis.fetch } = {}) {
  const groww = new GrowwApiClient({ env, fetchImpl });
  const maxPerMin = Number.parseInt(env.RATE_LIMIT_MAX_PER_MIN || '60', 10) || 60;
  const checkRateLimit = createRateLimiter({ maxRequests: maxPerMin, windowMs: 60_000 });
  const sharedClientToken = (env.PROXY_SHARED_CLIENT_TOKEN || '').trim();

  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url || '/', 'https://proxy.signalora.internal');
    const pathname = url.pathname;
    const method = (req.method || 'GET').toUpperCase();

    // Hard block all broker execution routes — Signals-Only enforcement
    if (
      pathname.startsWith('/api/v1/order') ||
      pathname.startsWith('/api/v1/place-order') ||
      pathname.startsWith('/api/v1/trade')
    ) {
      return sendJson(res, 403, {
        status: 'FORBIDDEN',
        code: 'ORDER_EXECUTION_DISABLED',
        message: 'Signalora AI is strictly Signals-Only. Broker order execution is permanently disabled.'
      });
    }

    const clientIp = req.headers['x-forwarded-for']?.toString().split(',')[0]?.trim() || req.socket?.remoteAddress || 'unknown';
    const rl = checkRateLimit(clientIp);
    const rateHeaders = { 'X-RateLimit-Remaining': String(rl.remaining) };
    if (!rl.allowed) {
      return sendJson(
        res,
        429,
        { status: 'RATE_LIMITED', code: 'RATE_LIMITED', message: 'Proxy rate limit exceeded. Retry in 60s.' },
        rateHeaders
      );
    }

    if (pathname !== '/api/v1/health' && sharedClientToken) {
      const authHeader = req.headers['authorization'] || '';
      const provided = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
      if (provided !== sharedClientToken) {
        return sendJson(
          res,
          401,
          { status: 'AUTHENTICATION_FAILED', code: 'AUTHENTICATION_FAILED', message: 'Unauthorized client request.' },
          rateHeaders
        );
      }
    }

    try {
      if (method === 'GET' && pathname === '/api/v1/health') {
        const diag = groww.getDiagnosticsSummary();
        return sendJson(res, 200, { ok: true, ...diag }, rateHeaders);
      }

      if (method === 'GET' && pathname === '/api/v1/instruments') {
        const rawLimit = url.searchParams.get('limit');
        const parsedLimit = rawLimit ? Number.parseInt(rawLimit, 10) : undefined;
        const data = await groww.fetchInstrumentMaster({
          underlying: url.searchParams.get('underlying') || undefined,
          segment: url.searchParams.get('segment') || undefined,
          exchange: url.searchParams.get('exchange') || undefined,
          forceRefresh: url.searchParams.get('refresh') === 'true',
          full: url.searchParams.get('full') === 'true',
          limit: Number.isFinite(parsedLimit) ? parsedLimit : undefined
        });
        return sendJson(res, 200, { ok: true, ...data }, rateHeaders);
      }

      if (method === 'POST' && pathname === '/api/v1/groww/test-connection') {
        const diag = groww.getDiagnosticsSummary();
        let instrumentMasterReachable = false;
        let instrumentCount = 0;
        let masterError = null;
        try {
          const master = await groww.fetchInstrumentMaster();
          instrumentMasterReachable = master.totalCached > 0;
          instrumentCount = master.totalCached;
        } catch (err) {
          masterError = err.message;
        }
        return sendJson(
          res,
          200,
          {
            ok: instrumentMasterReachable,
            ...diag,
            instrumentMasterReachable,
            instrumentCount,
            message: !diag.subscriptionActive
              ? 'Stage A Connected (Free Trial): Instrument Master verified; Paid Groww Trading API subscription required for live stream.'
              : diag.accessTokenPresent
                ? 'Stage B Connected: Paid Groww Trading API ready.'
                : 'Stage B Pending Token: Refresh Groww access token.',
            masterError
          },
          rateHeaders
        );
      }

      if (method === 'POST' && pathname === '/api/v1/groww/validate-credentials') {
        const diag = groww.getDiagnosticsSummary();
        if (!diag.credentialsConfigured) {
          return sendJson(
            res,
            401,
            {
              ok: false,
              code: 'AUTHENTICATION_FAILED',
              ...diag,
              message: 'Server environment missing GROWW_API_KEY/GROWW_API_SECRET or GROWW_ACCESS_TOKEN.'
            },
            rateHeaders
          );
        }
        return sendJson(
          res,
          200,
          {
            ok: true,
            code: diag.subscriptionActive ? 'CONNECTED' : 'SUBSCRIPTION_REQUIRED',
            ...diag,
            message: diag.subscriptionActive
              ? 'Server-side Groww credentials configured and Paid Subscription active.'
              : 'Server-side Groww credentials configured. Paid subscription inactive (Stage A).'
          },
          rateHeaders
        );
      }

      if (method === 'POST' && pathname === '/api/v1/groww/refresh-auth') {
        const refreshed = await groww.refreshAccessToken();
        return sendJson(res, refreshed.status || 200, refreshed, rateHeaders);
      }

      if (method === 'GET' && pathname === '/api/v1/quote') {
        const symbol = url.searchParams.get('symbol') || url.searchParams.get('trading_symbol');
        if (!symbol) {
          return sendJson(res, 400, { ok: false, message: 'Missing required symbol parameter.' }, rateHeaders);
        }
        const exchange = url.searchParams.get('exchange') || 'NSE';
        const segment = url.searchParams.get('segment') || 'CASH';
        const result = await groww.fetchNormalizedQuote({ exchange, segment, tradingSymbol: symbol });
        return sendJson(res, result.status, result.ok ? result.data : result, rateHeaders);
      }

      if (method === 'GET' && (pathname === '/api/v1/option-chain' || pathname.startsWith('/api/v1/options/'))) {
        const pathSym = pathname.startsWith('/api/v1/options/')
          ? decodeURIComponent(pathname.slice('/api/v1/options/'.length))
          : null;
        const underlying = url.searchParams.get('underlying') || pathSym;
        if (!underlying) {
          return sendJson(res, 400, { ok: false, message: 'Missing underlying symbol.' }, rateHeaders);
        }
        const exchange = url.searchParams.get('exchange') || (underlying === 'SENSEX' || underlying === 'BANKEX' ? 'BSE' : 'NSE');
        const expiryDate = url.searchParams.get('expiry_date') || undefined;
        const result = await groww.fetchNormalizedOptionChain({ exchange, underlying, expiryDate });
        return sendJson(res, result.status, result.ok ? result.data : result, rateHeaders);
      }

      if (method === 'GET' && pathname.startsWith('/api/v1/futures/')) {
        const futSym = decodeURIComponent(pathname.slice('/api/v1/futures/'.length));
        const exchange = url.searchParams.get('exchange') || (futSym.includes('SENSEX') || futSym.includes('BANKEX') ? 'BSE' : 'NSE');
        const result = await groww.fetchNormalizedQuote({ exchange, segment: 'FNO', tradingSymbol: futSym });
        return sendJson(res, result.status, result.ok ? result.data : result, rateHeaders);
      }

      if (method === 'GET' && pathname === '/api/v1/historical/candles') {
        const symbol = url.searchParams.get('symbol') || url.searchParams.get('trading_symbol');
        const startTime = url.searchParams.get('start_time');
        const endTime = url.searchParams.get('end_time');
        if (!symbol || !startTime || !endTime) {
          return sendJson(res, 400, { ok: false, message: 'symbol, start_time, and end_time are required.' }, rateHeaders);
        }
        const exchange = url.searchParams.get('exchange') || 'NSE';
        const segment = url.searchParams.get('segment') || 'CASH';
        const interval = Number.parseInt(url.searchParams.get('interval_in_minutes') || '15', 10) || 15;
        const result = await groww.fetchNormalizedCandles({
          exchange,
          segment,
          tradingSymbol: symbol,
          startTime,
          endTime,
          intervalInMinutes: interval
        });
        return sendJson(res, result.status, result.ok ? result.data : result, rateHeaders);
      }

      return sendJson(res, 404, { ok: false, message: `Route ${method} ${pathname} not found.` }, rateHeaders);
    } catch (err) {
      return sendJson(
        res,
        502,
        { ok: false, code: 'DISCONNECTED', message: err?.message || 'Unexpected proxy failure' },
        rateHeaders
      );
    }
  });

  return server;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const port = Number.parseInt(process.env.PORT || '8080', 10) || 8080;
  const server = createProxyServer();
  server.listen(port, () => {
    console.log(`Signalora Groww Market-Data Proxy listening on port ${port} (Signals-Only Mode)`);
  });
}
