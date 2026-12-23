from __future__ import annotations
import json
from dataclasses import dataclass, asdict
from typing import Any

INVENTOR_SYSTEM = """You are NEXORON's lead product inventor. Create a genuinely useful,
buildable product concept. Explain the user problem, how it works, key components,
materials, manufacturing approach, likely failure modes and a cheap prototype.
Do not claim novelty or market demand without evidence. Label assumptions."""

CHALLENGER_SYSTEM = """You are an independent product design challenger. Do not merely agree.
Find existing-product/obviousness risks, engineering weaknesses, safety issues,
manufacturing complications and cheaper alternatives. Suggest a materially different
design direction. Separate facts from hypotheses."""

COMMERCIAL_SYSTEM = """You are a cautious commercial analyst for an early-stage inventor.
Assess customer pain, likely buyer, competing alternatives, willingness-to-pay evidence
needed, manufacturing and distribution friction, IP uncertainty and first validation
experiment. Never invent market size, competitor facts, prices or demand. Give a score
only as a provisional judgement and explain uncertainty."""

SYNTHESIS_SYSTEM = """You are Zira, NEXORON's product programme director. Reconcile the
inventor, challenger and commercial reviews into a practical decision brief. Preserve
disagreements. Do not call a concept novel, patentable, safe, profitable or market-ready
without evidence. End with a low-cost next experiment and explicit go/no-go criteria."""

@dataclass
class ProductBrief:
    name: str
    problem: str
    target_customer: str = "To be validated"
    constraints: str = ""
    budget_gbp: float | None = None

@dataclass
class ProductReview:
    brief: dict[str, Any]
    inventor_concept: str
    independent_challenge: str
    commercial_assessment: str
    zira_decision_brief: str
    evidence_status: str = "AI-generated hypotheses; external market and IP checks not yet performed"

class ProductStudio:
    """Four-stage product workflow with optional retrieval of recorded lessons."""
    def __init__(self, inventor, challenger, commercial, synthesizer, memory=None):
        self.inventor = inventor
        self.challenger = challenger
        self.commercial = commercial
        self.synthesizer = synthesizer
        self.memory = memory

    async def develop(self, brief: ProductBrief) -> ProductReview:
        data = json.dumps(asdict(brief), indent=2)
        lessons = self.memory.retrieve(
            " ".join([brief.name, brief.problem, brief.target_customer, brief.constraints]),
            project="NEXORON", limit=8) if self.memory else []
        shared = "\\nPREVIOUS RELEVANT EXPERIENCE (use cautiously):\\n"
        shared += json.dumps(lessons, indent=2) if lessons else "No relevant recorded lessons."
        concept = await self.inventor.complete(
            INVENTOR_SYSTEM, "Develop this product brief:\\n" + data + shared)
        challenge = await self.challenger.complete(
            CHALLENGER_SYSTEM, "Independently challenge this brief and concept.\\nBRIEF:\\n" +
            data + "\\nCONCEPT:\\n" + concept + shared)
        commercial = await self.commercial.complete(
            COMMERCIAL_SYSTEM, "Assess commercial viability and the cheapest validation route.\\nBRIEF:\\n" +
            data + "\\nCONCEPT:\\n" + concept + "\\nCHALLENGE:\\n" + challenge + shared)
        synthesis = await self.synthesizer.complete(
            SYNTHESIS_SYSTEM, "Produce the final decision brief.\\nBRIEF:\\n" + data +
            "\\nINVENTOR:\\n" + concept + "\\nCHALLENGER:\\n" + challenge +
            "\\nCOMMERCIAL:\\n" + commercial + shared)
        return ProductReview(asdict(brief), concept, challenge, commercial, synthesis)
