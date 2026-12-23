# Zira 0.4 hybrid intelligence

Local is the default; no provider credential or paid endpoint is built in. AI settings are available on the avatar screen.

## Local
Open AI settings, use the official model page to review the Gemma terms, download the **gemma3-1b-it-int4.task** (approximately 555 MB), then use Install downloaded .task. The app verifies the known SHA-256 for that exact published bundle and copies it into app-private storage. Keep at least 1.2 GB free during import. The model weights are intentionally not included in the APK. Pick the .task file, not a .litertlm file. MediaPipe GenAI 0.10.25 uses the CPU, max 2048 combined input/output tokens. Native inference happens on a single background worker, with bounded recent chat and manually stored local notes. Device speed, compatibility, and output quality require actual phone testing.

## Cloud (optional)
The separate single-user server under backend/zira/mobile_cloud.py accepts one authenticated JSON chat endpoint, not arbitrary actions. Deploy this app alone behind a trusted HTTPS reverse proxy (do not expose the development Core API). Use a persistent volume for the budget SQLite database. Only set secrets on the server environment:

- OPENAI_API_KEY (server only, dedicated OpenAI project)
- ZIRA_CHAT_TOKEN (cryptographically random secret at least 32 characters)
- ZIRA_CHAT_BUDGET_DB (path on persistent volume)
- ZIRA_MONTHLY_BUDGET_USD (default 5; conservative reservations)

Install backend requirements and run from backend: `uvicorn zira.mobile_cloud:app --host 127.0.0.1 --port 8080` behind HTTPS. In the Zira app, enter that HTTPS base address and the private Zira token (not the OpenAI key). The Android token is encrypted with Android Keystore; the phone never receives the OpenAI key. Configure an OpenAI project budget and restrict the API key to permitted models. Verify current API prices and model permissions before deploying.

## Routing
- Local: no cloud chat calls, no OpenAI charges.
- Hybrid: explicitly selected opt-in; routes longer / technical prompts to Sol, other prompts to local. If the local model isn't installed or fails, Luna is used if configured. Cloud failures may fall back to local when available. Recent conversation may be sent to cloud, but the separately stored local notes are not attached.
- Cloud Luna / Cloud Sol: explicitly choose the model for all non-device chat commands.
- The app labels the source of each AI reply. Memory commands, greeting, wardrobe, voice, and existing 3D character remain.
- Server reserves a deliberately pessimistic amount using published Dec 2026 rates and a fixed 512 output-token cap before requests. It rejects further requests at the configured monthly reservation budget. It does not guarantee external provider billing, taxes, changes in token rates, hosting, calls outside this gateway, or exact GBP conversion. Timeout/error reservations are retained to avoid unaccounted-for spend. No upstream retries.

No live cloud service, API key, or model file is provisioned by this source commit. The user needs to opt into model download and/or provision an authenticated server; no paid service is started automatically.
