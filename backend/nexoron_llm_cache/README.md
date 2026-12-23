# NEXORON LLM Cache v1.1

Provider-neutral async response caching with optional OpenAI and Gemini adapters.

## Install

Core cache (standard library only):
```bash
pip install -r requirements.txt
```

OpenAI adapter:
```bash
pip install openai
```

Gemini adapter:
```bash
pip install google-genai
```

## OpenAI example

```python
from openai import AsyncOpenAI
from adapters import OpenAIAdapter, Request, ask_cached
from llm_cache import SQLiteLLMCache

cache = SQLiteLLMCache(".llm_cache.sqlite3", concurrency=5, default_ttl=3600)
adapter = OpenAIAdapter(AsyncOpenAI())
req = Request(
    provider="openai",
    model="gpt-4o-mini",
    prompt="Explain content-addressed storage",
    system="Be concise",
    temperature=0.2,
)
answer = await ask_cached(cache, adapter, req)
```

## Gemini example

```python
from google import genai
from adapters import GeminiAdapter, Request, ask_cached
from llm_cache import SQLiteLLMCache

cache = SQLiteLLMCache(".llm_cache.sqlite3", concurrency=5, default_ttl=3600)
adapter = GeminiAdapter(genai.Client())
req = Request(
    provider="gemini",
    model="gemini-2.5-flash",
    prompt="Explain content-addressed storage",
    system="Be concise",
    temperature=0.2,
)
answer = await ask_cached(cache, adapter, req)
```

The Gemini adapter uses `client.aio.models.generate_content`. Tool definitions and
provider-specific `extra` values must use the schema expected by that provider.
Keep provider/model settings represented in the request so the cache key changes
whenever response-affecting inputs change.

## Run tests
```bash
python -m unittest discover -s tests -v
```

## Scope
Single-flight deduplication is process-local. SQLite persistence is shared across
processes, but this version does not coordinate in-flight requests across processes.
No live provider API calls are made by the automated tests.


## v1.2 additions

- Cross-instance/cross-process in-flight leases stored in SQLite.
- Lease expiry permits recovery if a producer process dies.
- Heartbeat renewals keep long-running requests from being claimed prematurely.
- Jittered polling reduces synchronized contention.
- Provider mock tests include the Gemini async adapter.

Single-flight is now coordinated through the shared SQLite database, assuming all
processes can access the same local database file. Do not put this SQLite database
on an unreliable network filesystem. A lease expiry can still permit a duplicate
call if a provider request outlives the lease and heartbeat cannot renew it.
