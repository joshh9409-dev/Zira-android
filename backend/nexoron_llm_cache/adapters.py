"""Provider adapters for NEXORON LLM Cache.

Optional dependencies:
  pip install openai
  pip install google-genai
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Protocol

from llm_cache import SQLiteLLMCache


class LLMRequest(Protocol):
    provider: str
    model: str
    prompt: Any
    system: str | None
    temperature: float | None
    tools: Any
    extra: dict[str, Any] | None


@dataclass(frozen=True)
class Request:
    provider: str
    model: str
    prompt: Any
    system: str | None = None
    temperature: float | None = None
    tools: Any = None
    extra: dict[str, Any] | None = None
    ttl: float | None = None


class Adapter(Protocol):
    async def fetch(self, req: LLMRequest) -> str: ...


@dataclass(frozen=True)
class OpenAIAdapter:
    client: Any

    async def fetch(self, req: LLMRequest) -> str:
        kwargs: dict[str, Any] = {"model": req.model, "input": req.prompt}
        if req.system:
            kwargs["instructions"] = req.system
        if req.temperature is not None:
            kwargs["temperature"] = req.temperature
        if req.tools:
            kwargs["tools"] = req.tools
        if req.extra:
            # Extra provider parameters are deliberately applied last.
            kwargs.update(req.extra)
        resp = await self.client.responses.create(**kwargs)
        return (getattr(resp, "output_text", None) or "").strip()


@dataclass(frozen=True)
class GeminiAdapter:
    client: Any

    async def fetch(self, req: LLMRequest) -> str:
        # google-genai exposes async calls through client.aio.
        from google.genai import types

        cfg_kwargs: dict[str, Any] = {}
        if req.system:
            cfg_kwargs["system_instruction"] = req.system
        if req.temperature is not None:
            cfg_kwargs["temperature"] = req.temperature
        if req.tools:
            cfg_kwargs["tools"] = req.tools
        if req.extra:
            cfg_kwargs.update(req.extra)

        config = types.GenerateContentConfig(**cfg_kwargs) if cfg_kwargs else None
        resp = await self.client.aio.models.generate_content(
            model=req.model,
            contents=req.prompt,
            config=config,
        )
        return (getattr(resp, "text", None) or "").strip()


async def ask_cached(cache: SQLiteLLMCache, adapter: Adapter,
                     req: LLMRequest, *, ttl: float | None = None) -> str:
    """Fetch through the cache, sharing identical in-flight requests."""
    return await cache.get_or_create(
        lambda: adapter.fetch(req),
        provider=req.provider,
        model=req.model,
        prompt=req.prompt,
        temperature=req.temperature,
        system=req.system,
        tools=req.tools,
        extra=req.extra,
        ttl=ttl,
    )
