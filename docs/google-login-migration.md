# Google-only login and account-scoped memory migration

## Current verified implementation
- The deployed Worker exposes `sync:get` and `sync:put` using a client-generated 64-character Sync Code.
- It hashes the Sync Code and stores encrypted JSON in the existing D1 `sync_data` table.
- The web app keeps the Sync Code in localStorage and uses AES-GCM to encrypt the snapshot before upload.
- This is not Google authentication and does not provide account-based identity.
- The current UI stores Chat, Memory, Tasks and Approvals in localStorage. The service worker caches the app shell; it does not provide offline AI inference.

## Target architecture
1. Google Identity Services returns an ID token in the browser.
2. The browser sends that ID token to the Worker over HTTPS.
3. The Worker verifies the token with Google's token verification endpoint and checks:
   - issuer is Google;
   - audience exactly matches `GOOGLE_CLIENT_ID`;
   - token has not expired;
   - `email_verified` is true;
   - stable Google `sub` is present.
4. The Worker derives a non-reversible account key from `sub` using SHA-256 with a server-side pepper. Never use email as the primary key.
5. Every cloud data read/write requires a freshly verified Google ID token. D1 rows are selected only by the derived account key.
6. The client keeps a local cache for offline reading. When online and authenticated, it syncs Chat, Memory and Tasks to that account's row.
7. Sign-out clears the active account session from the UI; it must not erase local data without an explicit choice.

## Required Worker environment
- `GOOGLE_CLIENT_ID`: OAuth Web client ID (public identifier, but must match the ID token audience).
- `GOOGLE_SUBJECT_PEPPER`: high-entropy secret used only by the Worker to derive account keys.
- Existing `OPENROUTER_API_KEY` and Workers AI binding remain unchanged.
- Existing D1 binding `DB` remains unchanged.

## Additive D1 migration
Apply `cloudflare/migrations/0002_google_account_data.sql`. It creates a separate table and leaves legacy `sync_data` intact. Do not drop or migrate legacy Sync Code rows automatically.

## API contract (proposed)
- `POST { action: "auth:google", idToken }` -> verified minimal profile (Google subject is never returned to the browser).
- `POST { action: "account:get", idToken }` -> account-scoped cloud snapshot.
- `POST { action: "account:put", idToken, data }` -> account-scoped snapshot write.
- Existing `speech:transcribe` and AI chat requests remain compatible.
- Legacy `sync:get` / `sync:put` remain available during migration only; remove their UI after account sync is proven and legacy data export/import is available.

## Data migration and safety
- Do not silently merge different Sync Codes or Google accounts.
- On first Google sign-in, if local data exists and cloud data is empty, ask whether to upload it.
- If cloud data exists, show timestamps and ask before replacing local data.
- Preserve a JSON export before account migration.
- Do not delete the old `sync_data` table until the user has verified migration and has a backup.

## Acceptance tests
- Valid Google ID token succeeds; expired, forged, wrong-audience and unverified-email tokens fail.
- Two distinct Google subjects cannot read or overwrite each other's data.
- Missing/invalid token is rejected for every account data endpoint.
- First-login upload and returning-device restore both work.
- Offline: cached Chat/Memory/Tasks remain readable and editable locally; AI requests clearly report that network is required.
- Online reconnect syncs only to the currently authenticated account.
- Existing chat, image, audio transcription and AI proxy paths continue to pass regression tests.
- APK build, install and real-device tests are required before release.

## External prerequisite
A Google OAuth 2.0 **Web application** client ID is required for Google Identity Services. It must include the production website origin and any Android WebView/TWA origin used by the app. The client ID is not an API secret; do not paste a Google client secret into the frontend. The Worker must verify tokens server-side.
