# SIGNALORA AI — Secure DhanHQ API V2 Backend Relay

Minimal, read-only HTTPS/WSS market-data relay designed for **SIGNALORA AI** so your official **Dhan Client ID** and **Dhan Access Token** remain exclusively on your private server rather than on the Android device.

## Security Guarantees

- **Read-Only Market Data Only**: Only official DhanHQ V2 market-data endpoints (`/profile`, `/marketfeed/quote`, `/optionchain`, `/optionchain/expirylist`, `/charts/intraday`, `/charts/historical`, scrip master CSV, and `wss://api-feed.dhan.co`) are proxied.
- **Order Execution Permanently Blocked**: Every order/trading route (`/orders`, `/super/orders`, `/forever`, `/edis`, `/killswitch`, `/positions/convert`, `/sliceorder`, `/tradebook`) returns HTTP `403 ORDER_EXECUTION_PROHIBITED`.
- **Authenticated Private Access**: Validates the Android app's Bearer token against `OWNER_RELAY_TOKEN` using constant-time comparison.
- **TLS Termination**: Deploy behind HTTPS/WSS (e.g., Cloud Run, Railway, Render, Fly.io, or Nginx + Let's Encrypt) because the Android app enforces `https://` and `wss://`.

## Setup

1. Install dependencies (Node.js 20+):
   ```bash
   cd backend-dhan-proxy
   npm install
   ```
2. Create `.env` from `.env.example` and populate:
   - `OWNER_RELAY_TOKEN`: generate with `openssl rand -hex 32`
   - `DHAN_CLIENT_ID`: your Dhan Client ID
   - `DHAN_ACCESS_TOKEN`: your DhanHQ V2 Access Token (requires an **active Dhan Data API subscription**; Trading API alone does not include Market Data API)
3. Start behind HTTPS/WSS:
   ```bash
   npm start
   ```
4. In the **SIGNALORA AI** Android app → **Owner Control Centre**:
   - Select **DhanHQ Secure Backend (HTTPS/WSS Relay)**
   - Enter your deployed HTTPS REST URL (e.g. `https://your-relay.example.com`) and WSS URL (`wss://your-relay.example.com/ws`)
   - Enter your `OWNER_RELAY_TOKEN` in the token field and tap **Save** → **Test Connection**.
