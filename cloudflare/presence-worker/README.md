# V-Merge VPN Online Presence Counter (Cloudflare Workers)

Anonymous live-user counter backed by a single Cloudflare Durable Object (SQLite-backed, available on the free plan).

## Privacy
- Stores only a random ephemeral session UUID and timestamp in memory.
- Sessions expire automatically after 120 seconds without a heartbeat (or immediately on `/leave`).
- Does not store IP addresses, emails, device IDs, or personal data.

## Deploy
1. Install Node.js and run inside `cloudflare/presence-worker`:
   ```bash
   npx wrangler login
   npx wrangler deploy
   ```
2. Copy the deployed URL (for example `https://vmerge-vpn-presence.<your-subdomain>.workers.dev`).
3. Set `PRESENCE_API_URL` in the **Secrets** panel in AI Studio (or in `.env` when building locally / in CI).
4. Rebuild the app — the live online badge will appear automatically in the top-left corner of the main screen.

## Endpoints
- `POST /heartbeat` — body `{"id":"<uuid>"}` -> `{"online": 12, "ttlSeconds": 120}`
- `POST /leave` — body `{"id":"<uuid>"}` -> `{"online": 11, "ttlSeconds": 120}`
- `GET /count` -> `{"online": 11, "ttlSeconds": 120}`
