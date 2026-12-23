# NEXORON Zira Core v1.0

Zira Core is the first backend foundation for an autonomous development manager.
It provides persistent task records, provider routing, development/review delegation,
a restricted unittest runner, an HTTP API, and human-gated release approval.

## Install
```bash
python -m venv .venv
source .venv/bin/activate  # Windows: .venv\\Scripts\\activate
pip install -r requirements.txt
```

## Configure
Set `GEMINI_API_KEY` and/or `OPENAI_API_KEY` in the environment. Do not put keys
in source code or commit them. Default routing uses Gemini for development and
OpenAI for review, with fallback to the other provider.

## Run
```bash
python -m zira
```
API listens on `http://127.0.0.1:8765`. It is bound to localhost by default.
Interactive API docs: `http://127.0.0.1:8765/docs`.

## Current capabilities
- SQLite WAL persistent tasks, project notes and event history.
- Gemini/OpenAI async provider adapters with fallback routing.
- Task planning/development and independent review calls.
- Bounded retry loop.
- Optional Python unittest discovery runner.
- Release candidates require explicit human approval.

## Important limitations
- This is a foundation/MVP, not a fully autonomous code-writing agent yet.
- The current developer provider returns proposed changes as text. It does not
  apply patches to a repository, create branches, or commit code.
- The test runner executes the configured workspace's tests but is not a hostile
  code sandbox. Run untrusted generated code in an isolated container with no
  secrets, restricted network, resource limits and a disposable workspace.
- API has no authentication yet and must remain localhost-only until authentication
  and authorization are added.
- No automatic production deployment or release publishing is implemented.
- Real provider API calls require installed SDKs and valid API keys.


## Product Studio (v1.1 foundation)
`zira.product_studio.ProductStudio` adds a four-stage NEXORON product workflow:
1. Inventor concept.
2. Independent design challenge.
3. Commercial assessment and low-cost validation.
4. Zira synthesis into a decision brief.

Example:
```python
import asyncio
from zira.product_studio import ProductBrief, ProductStudio
from zira.providers import GeminiProvider, OpenAIProvider, ProviderRouter

async def main():
    gemini = ProviderRouter(GeminiProvider(), OpenAIProvider())
    openai = ProviderRouter(OpenAIProvider(), GeminiProvider())
    studio = ProductStudio(gemini, openai, openai, gemini)
    result = await studio.develop(ProductBrief(
        name="NEXORON product concept",
        problem="Describe the customer problem",
        target_customer="Describe the buyer",
        constraints="Materials, size, safety, manufacturing constraints",
        budget_gbp=100,
    ))
    print(result.zira_decision_brief)

asyncio.run(main())
```
This is a three-role workflow using two model-provider families, with Zira as the
synthesis/orchestration stage. It is not three independent AI models. The default
example routes Gemini and OpenAI into different roles. Commercial and novelty claims
remain hypotheses until externally verified. No automatic patent filing, spending,
supplier contact, or product launch occurs.


## Product portfolio pipeline (v1.2)
- Persist product ideas and their four-stage AI review records in the same SQLite database.
- Track stages: `idea`, `reviewed`, `prototype`, `validate_market`, `hold`, `reject`.
- A decision cannot be recorded until a review is attached.
- HTTP endpoints: `POST /products`, `GET /products`, `GET /products/{id}`,
  and `POST /products/{id}/decision`.
- Human decisions remain explicit. AI review does not automatically authorise spending,
  contacting buyers, filing IP, or launching products.


## Adaptive learning memory (v1.3)
- Stores explicit lessons, outcomes, categories, tags and optional 1-5 ratings in SQLite.
- Retrieves relevant prior lessons for new product briefs and injects them into each AI role.
- Exposes `/learning/lessons` (POST and GET) and `/learning/summary` (GET).
- Learning is auditable and based on recorded feedback/outcomes. It does not retrain
  model weights, autonomously rewrite its own code, or treat unverified AI claims as facts.
- Keep sensitive information and secrets out of lesson records.
\n\n## Version 1.3 release note\nPersistent adaptive learning memory added. Zira can store explicit feedback, prototype outcomes and lessons, retrieve relevant experience for future product briefs, and expose a summary of what has been learned. All 13 automated tests passed in the local test run.\n

## Version 1.4: opportunity intelligence and website preview
- Adds an evidence-led opportunity assessment workflow. It analyses evidence supplied
  in the request and retrieves relevant stored lessons; it does not itself browse the web.
- Adds a static responsive landing-page generator and localhost-only preview server.
- API endpoints: `POST /opportunities/assess`, `POST /websites/build`,
  `POST /websites/{slug}/preview`.
- Website generation creates a simple HTML landing page. It does not provide hosting,
  domain registration, payment processing, CMS, analytics or production security.
- Preview binds to `127.0.0.1` only. Public hosting requires a separate deployment setup
  and explicit approval.


## Version 1.5: multi-page websites and deployment handoff
- Website builder accepts optional named pages and creates linked HTML pages with shared navigation.
- Text is HTML-escaped; generated pages use no external scripts or third-party assets.
- `POST /websites/build` accepts a `pages` object, for example:
  `{"about":{"title":"About","headline":"Our story","description":"What we do"}}`.
- `POST /websites/{slug}/package` creates a ZIP archive suitable for uploading to a static hosting provider.
- `POST /websites/{slug}/stop` stops a localhost preview server started by Zira.
- Preview remains bound to `127.0.0.1`. Packaging is not deployment: no domain, hosting account,
  DNS, payment system, database-backed contact form or public publishing is configured.
- Zira still needs authenticated access controls before any public or remote operation.


## Version 1.6: verification and decision gates
- Adds a persistent verification ledger for customer problem, demand, engineering,
  safety, costs, IP, and manufacturing checks.
- Each check records a status, evidence and source. A passed or failed check cannot
  be recorded without evidence text.
- Reports distinguish early-stage, validation-in-progress, blocked, and ready-for-human-release-review.
- AI opinions do not count as verification. Even when every check passes, the system
  only signals readiness for a human release review. It does not approve a launch.
- API: `POST /verification/checks` and `GET /verification/{project_id}`.


## Version 1.7: Android heartbeat integration
- Adds authenticated read-only `GET /heartbeat`, protected by `ZIRA_HEARTBEAT_TOKEN`.
- The endpoint reports active NEXORON product and blocked/failed task attention signals.
- Adds Android WorkManager Kotlin reference integration, notification helper and manifest permission snippet.
- WorkManager persists scheduled work while offline and waits for connectivity; execution timing is approximate.
- The worker retries network and server errors. It does not execute tasks or take external actions.
- The Android source is a reference integration and has not been compiled against a particular app.
- Keep the backend localhost-only until deployed behind HTTPS with authentication and access controls.

## Version 1.8: user-approved long-term memory
- Adds a separate SQLite `personal_memories` store for facts explicitly saved by the user.
- Authenticated endpoints: `POST /memory`, `GET /memory`, `GET /memory/search`, `DELETE /memory/{id}`.
- Chat retrieves a small set of relevant saved memories and supplies them as context, not instructions.
- No automatic harvesting of conversations. The client must ask for confirmation before calling `POST /memory`.
- Users can inspect and delete individual records. Keep secrets and highly sensitive personal information out of memory.
- Uses the existing `ZIRA_HEARTBEAT_TOKEN` bearer token. Keep the service localhost-only until deployed behind HTTPS with appropriate access controls.
