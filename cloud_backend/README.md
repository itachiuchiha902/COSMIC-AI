# LEGEND Universal Account Cloud Worker (24/7 Offline Execution)

This Cloudflare Worker runs continuously even when your Android phone is turned off or disconnected.

## What It Handles 24/7
- **Cryptographic Webhook Verification** (`POST /webhooks/:platform/:accountId`): Verifies Meta `X-Hub-Signature-256`, Telegram `X-Telegram-Bot-Api-Secret-Token`, Shopify `X-Shopify-Hmac-Sha256`, X `x-twitter-webhooks-signature`, and custom HMAC-SHA256 signatures.
- **24/7 AI Auto-Replies**: Replies automatically using your configured `GEMINI_API_KEY` and official platform messaging APIs.
- **Cron Scheduled Publishing** (`scheduled()` every 1 minute): Publishes queued posts with automatic exponential retry backoff.
- **Android App Sync** (`POST /api/sync`, `GET /api/webhooks/pending`): Syncs connected accounts, OAuth tokens, and scheduled jobs over HTTPS with `CLOUD_RELAY_SECRET`.

## Setup Steps
1. Create a Cloudflare Worker with a KV namespace binding named `LEGEND_KV`.
2. Deploy `universal_account_worker.js` and attach a Cron Trigger (`* * * * *`).
3. Set Worker secrets:
   - `CLOUD_RELAY_SECRET`: A strong random Bearer token (also enter this in LEGEND -> Accounts & Pages -> 24/7 Cloud Worker).
   - `WEBHOOK_VERIFY_TOKEN`: Meta Webhook Challenge verification string.
   - `GEMINI_API_KEY`: Optional server-side Gemini key for replies while phone is offline.
4. Copy your `https://<worker>.workers.dev` URL into the **24/7 Cloud Worker** modal inside LEGEND Accounts & Pages.
