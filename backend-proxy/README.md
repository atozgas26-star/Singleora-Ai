# Signalora AI — Official Groww Market-Data Backend Proxy

Read-only HTTPS proxy translating Signalora AI market-data requests into Official Groww Trading API v1 calls (`https://api.groww.in/v1`) and Instrument Master CSV synchronization (`https://growwapi-assets.groww.in/instruments/instrument.csv`).

## Security & Execution Guarantees
- **Strictly Signals & Market Data Only**: Order placement/modification/cancellation endpoints are permanently disabled and return `403 ORDER_EXECUTION_DISABLED`.
- **Zero Client Secrets**: `GROWW_API_KEY`, `GROWW_API_SECRET`, and `GROWW_ACCESS_TOKEN` reside exclusively in server `process.env`. They are never embedded in the Android APK or Firestore.
- **Stage A (Free Trial) vs Stage B (Paid Subscription)**:
  - `GROWW_SUBSCRIPTION_ACTIVE=false` (Stage A): Instrument Master sync and non-live credential/health diagnostics work; live quote, option chain, futures, and historical candle endpoints strictly return HTTP `402 SUBSCRIPTION_REQUIRED` without fabricating market data.
  - `GROWW_SUBSCRIPTION_ACTIVE=true` (Stage B): Activates live Groww API calls once a valid access token is active (`GROWW_ACCESS_TOKEN` or checksum exchange via `POST /v1/token/api/access`).

## Run & Test Locally
```bash
cd backend-proxy
npm test
PORT=8080 npm start
```
