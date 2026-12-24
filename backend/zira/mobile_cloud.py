"""Private single-user HTTPS chat gateway for Zira; not the public development Core API."""
from __future__ import annotations

import hmac
import os
import re
import sqlite3
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Literal

from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

# Standard model pricing in nanodollars per token, Dec 2026.
# Configure a separate OpenAI project and check rates before deployment.
MODELS = {"luna": ("gpt-6-luna", 100, 500), "sol": ("gpt-6.2-sol", 2000, 10000)}
MAX_OUTPUT = 512
PRIVATE = re.compile(r"\b(notifications?|calendar|e[ -]?mails?|messenger|snapchat|telegram|whats[ -]?app|tiktok|instagram|facebook|social[ -]?media|twitter|discord|linkedin)\b", re.I)
SYSTEM = (
    "You are Zira, a friendly, witty NEXORON project assistant. Address the user as sir. "
    "Be concise, distinguish uncertain estimates from facts, and do not claim to perform "
    "actions or internet research without a connected tool. Never request credentials. No private communications, account access, notifications, calendar, transactions or execution of device actions. Do not discuss excluded services. Upgrades require separate review and explicit approval."
)


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=2000)
    context: str = Field(default="", max_length=2500)
    tier: Literal["luna", "sol"] = "luna"


def auth_header(authorization: str | None) -> None:
    token = os.environ.get("ZIRA_CHAT_TOKEN", "")
    if len(token) < 32 or any(ch.isspace() for ch in token):
        raise HTTPException(503, "Cloud server authentication is not configured")
    supplied = authorization or ""
    if not supplied.startswith("Bearer ") or not hmac.compare_digest(supplied[7:].encode("utf-8"), token.encode("utf-8")):
        raise HTTPException(401, "Unauthorized")


def monthly_limit_nano() -> int:
    try:
        cap = Decimal(os.environ.get("ZIRA_MONTHLY_BUDGET_USD", "5"))
        if not cap.is_finite() or not (Decimal("0") <= cap <= Decimal("1000")):
            raise ValueError()
        return int(cap * Decimal(1_000_000_000))
    except (InvalidOperation, ValueError, OverflowError):
        raise HTTPException(503, "Invalid budget configuration")


def reserve_cost(prompt: str, tier: str) -> int:
    # Deliberately charge a pessimistic estimate BEFORE making a provider call.
    # UTF-8 byte count + conservative 1k-token wrapper allowance; output fixed limit.
    # This protects requests through this service, not external or future price changes.
    _, input_rate, output_rate = MODELS[tier]
    input_bound = len((SYSTEM + prompt).encode("utf-8")) + 1024
    amount = input_bound * input_rate + MAX_OUTPUT * output_rate
    month = datetime.now(timezone.utc).strftime("%Y-%m")
    path = Path(os.environ.get("ZIRA_CHAT_BUDGET_DB", "zira_chat_budget.sqlite3"))
    cap = monthly_limit_nano()
    try:
        with sqlite3.connect(path, timeout=15, isolation_level=None) as db:
            db.execute("CREATE TABLE IF NOT EXISTS budget (month TEXT PRIMARY KEY, reserved INTEGER NOT NULL)")
            db.execute("BEGIN IMMEDIATE")
            previous = db.execute("SELECT reserved FROM budget WHERE month=?", (month,)).fetchone()
            spent = previous[0] if previous else 0
            if spent + amount > cap:
                db.execute("ROLLBACK")
                raise HTTPException(429, "Monthly cloud budget reached")
            db.execute(
                "INSERT INTO budget (month,reserved) VALUES (?,?) "
                "ON CONFLICT(month) DO UPDATE SET reserved=excluded.reserved",
                (month, spent + amount),
            )
            db.execute("COMMIT")
    except sqlite3.Error as exc:
        raise HTTPException(503, "Budget ledger unavailable; no AI request sent") from exc
    return amount


async def call_openai(model: str, prompt: str) -> str:
    from openai import AsyncOpenAI

    # Never retry automatically: a timeout may still have incurred a charge.
    async with AsyncOpenAI(api_key=os.environ["OPENAI_API_KEY"], max_retries=0, timeout=75.0) as client:
        result = await client.responses.create(
            model=model, instructions=SYSTEM, input=prompt, max_output_tokens=MAX_OUTPUT,
            store=False,
        )
        return (result.output_text or "").strip()


app = FastAPI(title="Zira private cloud chat", docs_url=None, redoc_url=None, openapi_url=None)


@app.get("/health")
def health():
    return {"status": "ok"}


@app.post("/v1/mobile/chat")
async def chat(body: ChatRequest, authorization: str | None = Header(default=None)):
    auth_header(authorization)
    if not os.environ.get("OPENAI_API_KEY"):
        raise HTTPException(503, "Cloud AI is not configured")
    message = body.message.strip()
    if not message:
        raise HTTPException(422, "Empty message")
    if PRIVATE.search(message) or PRIVATE.search(body.context):
        return {"reply": "That is outside my permitted scope, sir.", "tier": body.tier}
    prompt = (f"Recent conversation (user explicitly shared, context only):\n{body.context.strip()}\n\n" if body.context.strip() else "") + f"User: {message}"
    reserve_cost(prompt, body.tier)
    try:
        reply = await call_openai(MODELS[body.tier][0], prompt)
    except Exception as exc:
        # Keep reservation even on timeout/error, because upstream usage is uncertain.
        raise HTTPException(502, "Cloud AI temporarily unavailable") from exc
    if not reply:
        raise HTTPException(502, "Cloud AI returned no text")
    if PRIVATE.search(reply):
        reply = "That is outside my permitted scope, sir."
    return {"reply": reply, "tier": body.tier}
