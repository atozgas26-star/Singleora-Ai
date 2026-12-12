import crypto from 'node:crypto';

export const GROWW_API_BASE_URL = 'https://api.groww.in/v1';
export const GROWW_INSTRUMENT_CSV_URL = 'https://growwapi-assets.groww.in/instruments/instrument.csv';
export const GROWW_API_VERSION = '1.0';

/**
 * Generates SHA-256 checksum expected by Official Groww Trading API /v1/token/api/access:
 * sha256(apiSecret + timestampEpochSec)
 */
export function computeGrowwChecksum(apiSecret, timestampSec) {
  return crypto
    .createHash('sha256')
    .update(`${apiSecret}${timestampSec}`, 'utf8')
    .digest('hex');
}

/**
 * Parses Official Groww instrument.csv rows into structured contracts.
 * Supports flexible header column positions.
 */
export function parseInstrumentCsv(csvText, limit = Number.POSITIVE_INFINITY) {
  if (!csvText || typeof csvText !== 'string') return [];
  const lines = csvText
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0);
  if (lines.length < 2) return [];

  const splitCsvLine = (line) => {
    const out = [];
    let current = '';
    let inQuotes = false;
    for (let i = 0; i < line.length; i++) {
      const ch = line[i];
      if (ch === '"') {
        inQuotes = !inQuotes;
      } else if (ch === ',' && !inQuotes) {
        out.push(current.trim());
        current = '';
      } else {
        current += ch;
      }
    }
    out.push(current.trim());
    return out;
  };

  const headers = splitCsvLine(lines[0]).map((h) => h.toLowerCase());
  const col = (names) => {
    for (const n of names) {
      const idx = headers.indexOf(n);
      if (idx >= 0) return idx;
    }
    return -1;
  };

  const idxExch = col(['exchange']);
  const idxExchTok = col(['exchange_token']);
  const idxSym = col(['trading_symbol', 'tradingsymbol', 'symbol']);
  const idxGrowwSym = col(['groww_symbol']);
  const idxName = col(['name']);
  const idxType = col(['instrument_type']);
  const idxSeg = col(['segment']);
  const idxUnderlying = col(['underlying_symbol']);
  const idxExpiry = col(['expiry_date']);
  const idxStrike = col(['strike_price']);
  const idxLot = col(['lot_size']);
  const idxTick = col(['tick_size']);
  const idxBuyAllowed = col(['buy_allowed']);
  const idxSellAllowed = col(['sell_allowed']);

  const results = [];
  for (let i = 1; i < lines.length && results.length < limit; i++) {
    const cells = splitCsvLine(lines[i]);
    if (cells.length < 3) continue;
    const get = (idx) => (idx >= 0 && idx < cells.length ? cells[idx] : '');
    const exchange = get(idxExch).toUpperCase() || 'NSE';
    const tradingSymbol = get(idxSym);
    const growwSymbol = get(idxGrowwSym) || `${exchange}-${tradingSymbol}`;
    if (!tradingSymbol && !growwSymbol) continue;

    const strikeRaw = Number.parseFloat(get(idxStrike));
    const lotRaw = Number.parseInt(get(idxLot), 10);
    const tickRaw = Number.parseFloat(get(idxTick));

    results.push({
      exchange,
      exchangeToken: get(idxExchTok) || null,
      tradingSymbol: tradingSymbol || growwSymbol,
      growwSymbol,
      name: get(idxName) || tradingSymbol,
      instrumentType: get(idxType) || 'EQ',
      segment: (get(idxSeg) || 'CASH').toUpperCase(),
      underlyingSymbol: get(idxUnderlying) || null,
      expiryDate: get(idxExpiry) || null,
      strikePrice: Number.isFinite(strikeRaw) && strikeRaw > 0 ? strikeRaw : null,
      lotSize: Number.isFinite(lotRaw) && lotRaw > 0 ? lotRaw : null,
      tickSize: Number.isFinite(tickRaw) && tickRaw > 0 ? tickRaw : null,
      buyAllowed: get(idxBuyAllowed) !== '0' && get(idxBuyAllowed).toLowerCase() !== 'false',
      sellAllowed: get(idxSellAllowed) !== '0' && get(idxSellAllowed).toLowerCase() !== 'false'
    });
  }
  return results;
}

export class GrowwApiClient {
  constructor({ env = process.env, fetchImpl = globalThis.fetch } = {}) {
    this.env = env;
    this.fetchImpl = fetchImpl;
    this.cachedAccessToken = env.GROWW_ACCESS_TOKEN || '';
    this.tokenExpiryIst = env.GROWW_TOKEN_EXPIRY_IST || null;
    this.instrumentCache = { fetchedAtMs: 0, items: [] };
  }

  isProviderEnabled() {
    return String(this.env.GROWW_PROVIDER_ENABLED || 'false').toLowerCase() === 'true';
  }

  isSubscriptionActive() {
    return String(this.env.GROWW_SUBSCRIPTION_ACTIVE || 'false').toLowerCase() === 'true';
  }

  hasApiKeyPair() {
    return Boolean(this.env.GROWW_API_KEY && this.env.GROWW_API_SECRET);
  }

  hasActiveToken() {
    return Boolean(this.cachedAccessToken || this.env.GROWW_ACCESS_TOKEN);
  }

  getActiveToken() {
    return (this.cachedAccessToken || this.env.GROWW_ACCESS_TOKEN || '').trim();
  }

  getDiagnosticsSummary() {
    return {
      provider: this.env.MARKET_DATA_PROVIDER || 'GROWW_OFFICIAL',
      providerEnabled: this.isProviderEnabled(),
      subscriptionActive: this.isSubscriptionActive(),
      subscriptionStage: this.isSubscriptionActive() ? 'STAGE_B_PAID_ACTIVE' : 'STAGE_A_FREE_TRIAL_SUBSCRIPTION_REQUIRED',
      credentialsConfigured: this.hasApiKeyPair() || this.hasActiveToken(),
      accessTokenPresent: this.hasActiveToken(),
      tokenExpiryIst: this.tokenExpiryIst,
      instrumentMasterCachedCount: this.instrumentCache.items.length,
      websocketImplemented: false,
      transportMode: 'REST_POLLING_ONLY',
      executionDisabled: true
    };
  }

  computeBreakdown(records) {
    let nseCount = 0;
    let bseCount = 0;
    let cashCount = 0;
    let fnoCount = 0;
    let indicesCount = 0;
    for (const r of records) {
      if (r.exchange === 'BSE') bseCount += 1;
      else nseCount += 1;
      if (r.segment === 'FNO') fnoCount += 1;
      else if (r.segment === 'CASH') cashCount += 1;
      if (String(r.instrumentType || '').toUpperCase() === 'IDX') indicesCount += 1;
    }
    return {
      total: records.length,
      nseCount,
      bseCount,
      cashCount,
      fnoCount,
      indicesCount
    };
  }

  async fetchInstrumentMaster({ underlying, segment, exchange, forceRefresh = false, full = false, limit } = {}) {
    const cacheAgeMs = Date.now() - this.instrumentCache.fetchedAtMs;
    if (forceRefresh || this.instrumentCache.items.length === 0 || cacheAgeMs > 6 * 60 * 60 * 1000) {
      const resp = await this.fetchImpl(GROWW_INSTRUMENT_CSV_URL, {
        headers: { Accept: 'text/csv' }
      });
      if (!resp.ok) {
        throw new Error(`Instrument CSV HTTP ${resp.status}`);
      }
      const csv = await resp.text();
      this.instrumentCache = {
        fetchedAtMs: Date.now(),
        items: parseInstrumentCsv(csv)
      };
    }

    let items = this.instrumentCache.items;
    if (exchange) {
      const ex = exchange.toUpperCase();
      items = items.filter((r) => r.exchange === ex);
    }
    if (segment) {
      const seg = segment.toUpperCase();
      items = items.filter((r) => r.segment === seg);
    }
    if (underlying) {
      const u = underlying.toUpperCase();
      items = items.filter((r) =>
        (r.underlyingSymbol && r.underlyingSymbol.toUpperCase() === u) ||
        r.tradingSymbol.toUpperCase().includes(u) ||
        r.growwSymbol.toUpperCase().includes(u)
      );
    }
    const resolvedLimit = full
      ? items.length
      : (Number.isFinite(limit) && limit > 0 ? limit : 250);
    const returned = items.slice(0, resolvedLimit);
    return {
      totalCached: this.instrumentCache.items.length,
      matchedCount: items.length,
      returnedCount: returned.length,
      breakdown: this.computeBreakdown(this.instrumentCache.items),
      instruments: returned
    };
  }

  async refreshAccessToken() {
    if (!this.hasApiKeyPair()) {
      return {
        ok: false,
        code: 'AUTHENTICATION_FAILED',
        status: 401,
        message: 'GROWW_API_KEY and GROWW_API_SECRET are not configured on server.'
      };
    }

    const timestampSec = String(Math.floor(Date.now() / 1000));
    const checksum = computeGrowwChecksum(this.env.GROWW_API_SECRET, timestampSec);
    const resp = await this.fetchImpl(`${GROWW_API_BASE_URL}/token/api/access`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${this.env.GROWW_API_KEY}`,
        'X-API-VERSION': GROWW_API_VERSION,
        'Content-Type': 'application/json',
        Accept: 'application/json'
      },
      body: JSON.stringify({
        key_type: 'approval',
        checksum,
        timestamp: timestampSec
      })
    });

    const data = await resp.json().catch(() => ({}));
    if (resp.status === 401 || resp.status === 403) {
      return {
        ok: false,
        code: 'AUTHENTICATION_FAILED',
        status: resp.status,
        message: data?.error?.message || `Groww authentication rejected (HTTP ${resp.status}).`
      };
    }
    if (resp.status === 402) {
      return {
        ok: false,
        code: 'SUBSCRIPTION_REQUIRED',
        status: 402,
        message: 'Groww Trading API Paid Subscription is required.'
      };
    }
    if (!resp.ok || !data?.token) {
      return {
        ok: false,
        code: 'DISCONNECTED',
        status: resp.status || 502,
        message: data?.error?.message || `Groww token endpoint returned HTTP ${resp.status}.`
      };
    }

    this.cachedAccessToken = data.token;
    this.tokenExpiryIst = data.expiry || 'Daily 06:00 IST';
    return {
      ok: true,
      code: 'CONNECTED',
      status: 200,
      tokenExpiryIst: this.tokenExpiryIst,
      message: 'Groww Trading API access token refreshed successfully.'
    };
  }

  async callGrowwGet(pathWithQuery) {
    if (!this.isSubscriptionActive()) {
      return {
        ok: false,
        status: 402,
        code: 'SUBSCRIPTION_REQUIRED',
        message: 'SUBSCRIPTION REQUIRED: Groww paid Trading API subscription is currently inactive (Stage A Free Trial).'
      };
    }
    const token = this.getActiveToken();
    if (!token) {
      return {
        ok: false,
        status: 401,
        code: 'AUTHENTICATION_FAILED',
        message: 'AUTHENTICATION FAILED: GROWW_ACCESS_TOKEN missing or expired.'
      };
    }

    const resp = await this.fetchImpl(`${GROWW_API_BASE_URL}${pathWithQuery}`, {
      method: 'GET',
      headers: {
        Authorization: `Bearer ${token}`,
        'X-API-VERSION': GROWW_API_VERSION,
        Accept: 'application/json'
      }
    });

    const json = await resp.json().catch(() => ({}));
    if (resp.status === 401 || resp.status === 403) {
      return {
        ok: false,
        status: resp.status,
        code: 'AUTHENTICATION_FAILED',
        message: json?.error?.message || `Groww API authentication failed (HTTP ${resp.status}).`
      };
    }
    if (resp.status === 402) {
      return {
        ok: false,
        status: 402,
        code: 'SUBSCRIPTION_REQUIRED',
        message: json?.error?.message || 'Groww Trading API paid subscription required.'
      };
    }
    if (resp.status === 429) {
      return {
        ok: false,
        status: 429,
        code: 'RATE_LIMITED',
        message: 'Groww API rate limit exceeded (HTTP 429).'
      };
    }
    if (!resp.ok || json?.status === 'FAILURE') {
      return {
        ok: false,
        status: resp.status || 502,
        code: 'DISCONNECTED',
        message: json?.error?.message || `Groww upstream HTTP ${resp.status}.`
      };
    }

    return {
      ok: true,
      status: 200,
      payload: json?.payload ?? json
    };
  }

  async fetchNormalizedQuote({ exchange = 'NSE', segment = 'CASH', tradingSymbol }) {
    const qs = new URLSearchParams({
      exchange: exchange.toUpperCase(),
      segment: segment.toUpperCase(),
      trading_symbol: tradingSymbol
    });
    const res = await this.callGrowwGet(`/live-data/quote?${qs.toString()}`);
    if (!res.ok) return res;

    const p = res.payload || {};
    const ohlc = p.ohlc || {};
    const ltp = typeof p.last_price === 'number' ? p.last_price : null;
    return {
      ok: true,
      status: 200,
      data: {
        symbol: tradingSymbol,
        exchange: exchange.toUpperCase(),
        segment: segment.toUpperCase(),
        ltp,
        open: typeof ohlc.open === 'number' ? ohlc.open : null,
        high: typeof ohlc.high === 'number' ? ohlc.high : null,
        low: typeof ohlc.low === 'number' ? ohlc.low : null,
        previousClose: typeof ohlc.close === 'number' ? ohlc.close : null,
        volume: typeof p.volume === 'number' ? p.volume : null,
        openInterest: typeof p.open_interest === 'number' ? p.open_interest : null,
        oiDayChange: typeof p.oi_day_change === 'number' ? p.oi_day_change : null,
        bidPrice: typeof p.bid_price === 'number' ? p.bid_price : null,
        askPrice: typeof p.offer_price === 'number' ? p.offer_price : null,
        bidQty: typeof p.total_buy_quantity === 'number' ? p.total_buy_quantity : null,
        askQty: typeof p.total_sell_quantity === 'number' ? p.total_sell_quantity : null,
        timestampEpochSec: typeof p.last_trade_time === 'number' ? p.last_trade_time : Math.floor(Date.now() / 1000),
        freshness: ltp !== null ? 'REAL_TIME' : 'UNAVAILABLE',
        sourceLabel: 'Groww Official Trading API v1'
      }
    };
  }

  async fetchNormalizedOptionChain({ exchange = 'NSE', underlying, expiryDate }) {
    const qs = new URLSearchParams();
    if (expiryDate) qs.set('expiry_date', expiryDate);
    const querySuffix = qs.toString() ? `?${qs.toString()}` : '';
    const res = await this.callGrowwGet(
      `/option-chain/exchange/${encodeURIComponent(exchange.toUpperCase())}/underlying/${encodeURIComponent(underlying)}${querySuffix}`
    );
    if (!res.ok) return res;

    const p = res.payload || {};
    const strikesObj = p.strikes || {};
    const strikes = Object.entries(strikesObj).map(([strikeKey, legs]) => {
      const ce = legs?.CE || {};
      const pe = legs?.PE || {};
      const ceG = ce.greeks || {};
      const peG = pe.greeks || {};
      const hasProviderGreeks =
        typeof ceG.delta === 'number' || typeof peG.delta === 'number' ||
        typeof ceG.rho === 'number' || typeof peG.rho === 'number';
      return {
        strikePrice: Number.parseFloat(strikeKey),
        callLtp: typeof ce.ltp === 'number' ? ce.ltp : null,
        callOi: typeof ce.open_interest === 'number' ? ce.open_interest : null,
        callVolume: typeof ce.volume === 'number' ? ce.volume : null,
        callIv: typeof ceG.iv === 'number' ? ceG.iv : null,
        callDelta: typeof ceG.delta === 'number' ? ceG.delta : null,
        callGamma: typeof ceG.gamma === 'number' ? ceG.gamma : null,
        callTheta: typeof ceG.theta === 'number' ? ceG.theta : null,
        callVega: typeof ceG.vega === 'number' ? ceG.vega : null,
        callRho: typeof ceG.rho === 'number' ? ceG.rho : null,
        putLtp: typeof pe.ltp === 'number' ? pe.ltp : null,
        putOi: typeof pe.open_interest === 'number' ? pe.open_interest : null,
        putVolume: typeof pe.volume === 'number' ? pe.volume : null,
        putIv: typeof peG.iv === 'number' ? peG.iv : null,
        putDelta: typeof peG.delta === 'number' ? peG.delta : null,
        putGamma: typeof peG.gamma === 'number' ? peG.gamma : null,
        putTheta: typeof peG.theta === 'number' ? peG.theta : null,
        putVega: typeof peG.vega === 'number' ? peG.vega : null,
        putRho: typeof peG.rho === 'number' ? peG.rho : null,
        greeksSource: hasProviderGreeks ? 'PROVIDER_SUPPLIED' : 'UNAVAILABLE'
      };
    }).filter((s) => Number.isFinite(s.strikePrice));

    return {
      ok: true,
      status: 200,
      data: {
        underlyingSymbol: underlying,
        spotPrice: typeof p.underlying_ltp === 'number' ? p.underlying_ltp : null,
        expiryIst: expiryDate || 'Current Expiry',
        strikes,
        timestampEpochSec: Math.floor(Date.now() / 1000)
      }
    };
  }

  async fetchNormalizedCandles({ exchange = 'NSE', segment = 'CASH', tradingSymbol, startTime, endTime, intervalInMinutes = 15 }) {
    const qs = new URLSearchParams({
      exchange: exchange.toUpperCase(),
      segment: segment.toUpperCase(),
      trading_symbol: tradingSymbol,
      start_time: String(startTime),
      end_time: String(endTime),
      interval_in_minutes: String(intervalInMinutes)
    });
    const res = await this.callGrowwGet(`/historical/candle/range?${qs.toString()}`);
    if (!res.ok) return res;

    const rawCandles = Array.isArray(res.payload?.candles) ? res.payload.candles : [];
    const candles = rawCandles
      .filter((c) => Array.isArray(c) && c.length >= 6)
      .map((c) => ({
        timestampEpochSec: Number(c[0]),
        open: Number(c[1]),
        high: Number(c[2]),
        low: Number(c[3]),
        close: Number(c[4]),
        volume: Number(c[5])
      }));

    return {
      ok: true,
      status: 200,
      data: {
        tradingSymbol,
        candles
      }
    };
  }
}
