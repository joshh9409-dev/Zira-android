from __future__ import annotations
from dataclasses import dataclass, asdict
from typing import Any
import json, time, uuid

@dataclass
class Evidence:
    claim: str
    source_name: str
    source_url: str = ""
    observed_at: str = ""
    evidence_type: str = "market"
    confidence: str = "unverified"
    notes: str = ""

@dataclass
class OpportunityBrief:
    product_name: str
    customer_problem: str
    target_customer: str
    evidence: list[Evidence]
    constraints: str = ""
    budget_gbp: float | None = None

OPPORTUNITY_SYSTEM = """You are NEXORON's opportunity analyst. Assess this product opportunity
using only the supplied evidence. Separate verified evidence, inference and unknowns.
Evaluate problem severity, buyer clarity, alternatives/competition, willingness-to-pay
evidence, feasibility, route to first customer and low-cost next experiment.
Do not invent market size, competitor facts, sales, prices or citations. If evidence is
weak, say so and recommend research rather than a confident score."""

class OpportunityIntelligence:
    def __init__(self, analyst, memory=None):
        self.analyst, self.memory = analyst, memory

    async def assess(self, brief: OpportunityBrief) -> dict[str, Any]:
        evidence = [asdict(e) for e in brief.evidence]
        lessons = self.memory.retrieve(
            " ".join([brief.product_name, brief.customer_problem, brief.target_customer]),
            project="NEXORON", limit=8) if self.memory else []
        prompt = json.dumps({"opportunity": asdict(brief), "evidence": evidence,
                             "relevant_lessons": lessons}, indent=2)
        analysis = await self.analyst.complete(OPPORTUNITY_SYSTEM, prompt)
        return {"id": uuid.uuid4().hex, "created_at": time.time(),
                "brief": asdict(brief), "analysis": analysis,
                "evidence_count": len(evidence),
                "evidence_status": "Evidence supplied by user or connected research source; verify URLs and dates independently."}
