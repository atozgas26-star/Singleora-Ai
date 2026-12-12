import test from 'node:test';
import assert from 'node:assert/strict';
import { createProxyServer } from '../src/server.mjs';
import { computeGrowwChecksum, parseInstrumentCsv } from '../src/growwClient.mjs';

const SAMPLE_CSV = [
  'exchange,exchange_token,trading_symbol,groww_symbol,name,instrument_type,segment,underlying_symbol,expiry_date,strike_price,lot_size,tick_size,buy_allowed,sell_allowed',
  'NSE,1001,RELIANCE,NSE-RELIANCE,Reliance Industries Ltd,EQ,CASH,RELIANCE,,,1,0.05,1,1',
  'NSE,2001,NIFTY26MAY24500CE,NSE-NIFTY-26May26-24500-CE,NIFTY 24500 CE,CE,FNO,NIFTY,2026-05-26,24500,75,0.05,1,1',
  'NSE,2002,NIFTY26MAYFUT,NSE-NIFTY-26May26-FUT,NIFTY MAY FUT,FUT,FNO,NIFTY,2026-05-26,,75,0.05,1,1',
  'BSE,3001,SENSEX26MAY80000PE,BSE-SENSEX-26May26-80000-PE,SENSEX 80000 PE,PE,FNO,SENSEX,2026-05-26,80000,20,0.05,1,1'
].join('\n');

async function startTestServer(env = {}, fetchImpl) {
  const server = createProxyServer({ env, fetchImpl });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  return {
    baseUrl: `http://127.0.0.1:${addr.port}`,
    close: () => new Promise((resolve) => server.close(resolve))
  };
}

test('parses Groww instrument.csv rows across NSE/BSE equities, futures, and options', () => {
  const rows = parseInstrumentCsv(SAMPLE_CSV);
  assert.equal(rows.length, 4);
  assert.equal(rows[0].growwSymbol, 'NSE-RELIANCE');
  assert.equal(rows[1].lotSize, 75);
  assert.equal(rows[1].strikePrice, 24500);
  assert.equal(rows[3].exchange, 'BSE');
  assert.equal(rows[3].underlyingSymbol, 'SENSEX');
});

test('Stage A Free Trial blocks live quote & option chain with 402 SUBSCRIPTION_REQUIRED while allowing instrument CSV', async () => {
  const mockFetch = async (url) => {
    if (String(url).includes('instrument.csv')) {
      return new Response(SAMPLE_CSV, { status: 200 });
    }
    throw new Error(`Unexpected upstream call: ${url}`);
  };
  const srv = await startTestServer(
    { GROWW_SUBSCRIPTION_ACTIVE: 'false', GROWW_PROVIDER_ENABLED: 'true' },
    mockFetch
  );
  try {
    const instResp = await fetch(`${srv.baseUrl}/api/v1/instruments?underlying=NIFTY`);
    assert.equal(instResp.status, 200);
    const instJson = await instResp.json();
    assert.equal(instJson.matchedCount, 2);

    const quoteResp = await fetch(`${srv.baseUrl}/api/v1/quote?symbol=RELIANCE`);
    assert.equal(quoteResp.status, 402);
    const quoteJson = await quoteResp.json();
    assert.equal(quoteJson.code, 'SUBSCRIPTION_REQUIRED');

    const chainResp = await fetch(`${srv.baseUrl}/api/v1/option-chain?underlying=NIFTY`);
    assert.equal(chainResp.status, 402);
    const chainJson = await chainResp.json();
    assert.equal(chainJson.code, 'SUBSCRIPTION_REQUIRED');
  } finally {
    await srv.close();
  }
});

test('Stage B Paid Subscription fails gracefully with 401 AUTHENTICATION_FAILED when access token missing or rejected', async () => {
  const mockFetch = async () => new Response(JSON.stringify({ status: 'FAILURE', error: { message: 'Invalid token' } }), { status: 401 });
  const srvMissing = await startTestServer({ GROWW_SUBSCRIPTION_ACTIVE: 'true' }, mockFetch);
  try {
    const resp = await fetch(`${srvMissing.baseUrl}/api/v1/quote?symbol=RELIANCE`);
    assert.equal(resp.status, 401);
    const body = await resp.json();
    assert.equal(body.code, 'AUTHENTICATION_FAILED');
  } finally {
    await srvMissing.close();
  }

  const srvRejected = await startTestServer({ GROWW_SUBSCRIPTION_ACTIVE: 'true', GROWW_ACCESS_TOKEN: 'expired-tok' }, mockFetch);
  try {
    const resp = await fetch(`${srvRejected.baseUrl}/api/v1/option-chain?underlying=NIFTY`);
    assert.equal(resp.status, 401);
    const body = await resp.json();
    assert.equal(body.code, 'AUTHENTICATION_FAILED');
  } finally {
    await srvRejected.close();
  }
});

test('Stage B normalizes Groww quote, option chain with Greeks (including Rho), and checksum token refresh', async () => {
  const mockFetch = async (url, init) => {
    const u = String(url);
    if (u.includes('/token/api/access')) {
      const parsedBody = JSON.parse(init.body);
      assert.equal(parsedBody.key_type, 'approval');
      assert.equal(parsedBody.checksum, computeGrowwChecksum('sec-123', parsedBody.timestamp));
      return new Response(JSON.stringify({ token: 'live-token-xyz', expiry: '2026-05-13T06:00:00+05:30' }), { status: 200 });
    }
    if (u.includes('/live-data/quote')) {
      return new Response(
        JSON.stringify({
          status: 'SUCCESS',
          payload: {
            last_price: 2945.5,
            ohlc: { open: 2910, high: 2955, low: 2902, close: 2915 },
            volume: 420000,
            last_trade_time: 1760000200
          }
        }),
        { status: 200 }
      );
    }
    if (u.includes('/option-chain/')) {
      return new Response(
        JSON.stringify({
          status: 'SUCCESS',
          payload: {
            underlying_ltp: 24520,
            strikes: {
              '24500': {
                CE: { ltp: 145.5, open_interest: 420000, volume: 180000, greeks: { delta: 0.54, gamma: 0.001, theta: -14.2, vega: 11.4, rho: 3.1, iv: 13.8 } },
                PE: { ltp: 112.0, open_interest: 510000, volume: 165000, greeks: { delta: -0.46, gamma: 0.001, theta: -13.1, vega: 11.2, rho: -2.9, iv: 14.1 } }
              }
            }
          }
        }),
        { status: 200 }
      );
    }
    return new Response('{}', { status: 404 });
  };

  const srv = await startTestServer(
    {
      GROWW_SUBSCRIPTION_ACTIVE: 'true',
      GROWW_PROVIDER_ENABLED: 'true',
      GROWW_API_KEY: 'key-123',
      GROWW_API_SECRET: 'sec-123'
    },
    mockFetch
  );

  try {
    const authResp = await fetch(`${srv.baseUrl}/api/v1/groww/refresh-auth`, { method: 'POST' });
    assert.equal(authResp.status, 200);

    const qResp = await fetch(`${srv.baseUrl}/api/v1/quote?symbol=RELIANCE`);
    assert.equal(qResp.status, 200);
    const qJson = await qResp.json();
    assert.equal(qJson.ltp, 2945.5);
    assert.equal(qJson.freshness, 'REAL_TIME');

    const ocResp = await fetch(`${srv.baseUrl}/api/v1/option-chain?underlying=NIFTY&expiry_date=2026-05-26`);
    assert.equal(ocResp.status, 200);
    const ocJson = await ocResp.json();
    assert.equal(ocJson.strikes.length, 1);
    assert.equal(ocJson.strikes[0].callRho, 3.1);
    assert.equal(ocJson.strikes[0].greeksSource, 'PROVIDER_SUPPLIED');
  } finally {
    await srv.close();
  }
});

test('Order execution endpoints are permanently blocked with 403 ORDER_EXECUTION_DISABLED', async () => {
  const srv = await startTestServer({ GROWW_SUBSCRIPTION_ACTIVE: 'true' });
  try {
    const resp = await fetch(`${srv.baseUrl}/api/v1/orders/create`, { method: 'POST' });
    assert.equal(resp.status, 403);
    const json = await resp.json();
    assert.equal(json.code, 'ORDER_EXECUTION_DISABLED');
  } finally {
    await srv.close();
  }
});

test('Full instrument CSV parsing returns all >500 rows with breakdown and health explicitly reports REST polling only', async () => {
  const header = 'exchange,exchange_token,trading_symbol,groww_symbol,name,instrument_type,segment,underlying_symbol,expiry_date,strike_price,lot_size,tick_size,buy_allowed,sell_allowed';
  const rows = [header];
  for (let i = 1; i <= 750; i++) {
    rows.push(`NSE,${i},SYM${i},NSE-SYM${i},Company ${i},EQ,CASH,SYM${i},,,1,0.05,1,1`);
  }
  rows.push('BSE,9001,SENSEX26MAY80000CE,BSE-SENSEX-26May26-80000-CE,SENSEX CE,CE,FNO,SENSEX,2026-05-26,80000,20,0.05,1,1');
  const bigCsv = rows.join('\n');

  const parsed = parseInstrumentCsv(bigCsv);
  assert.equal(parsed.length, 751);

  const mockFetch = async (url) => {
    if (String(url).includes('instrument.csv')) {
      return new Response(bigCsv, { status: 200 });
    }
    return new Response('{}', { status: 404 });
  };
  const srv = await startTestServer({ GROWW_SUBSCRIPTION_ACTIVE: 'false', GROWW_PROVIDER_ENABLED: 'true' }, mockFetch);
  try {
    const instResp = await fetch(`${srv.baseUrl}/api/v1/instruments?full=true`);
    assert.equal(instResp.status, 200);
    const instJson = await instResp.json();
    assert.equal(instJson.totalCached, 751);
    assert.equal(instJson.returnedCount, 751);
    assert.equal(instJson.instruments.length, 751);
    assert.equal(instJson.breakdown.nseCount, 750);
    assert.equal(instJson.breakdown.bseCount, 1);

    const healthResp = await fetch(`${srv.baseUrl}/api/v1/health`);
    assert.equal(healthResp.status, 200);
    const healthJson = await healthResp.json();
    assert.equal(healthJson.websocketImplemented, false);
    assert.equal(healthJson.transportMode, 'REST_POLLING_ONLY');
  } finally {
    await srv.close();
  }
});

