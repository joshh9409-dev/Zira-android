"""Zira's stable identity, situational style routing and emotional presentation."""
from dataclasses import dataclass, asdict
from typing import Dict, Optional
import re

@dataclass(frozen=True)
class VoiceStyle:
    rate: float
    pitch: float
    energy: float
    pause_scale: float

@dataclass(frozen=True)
class EmotionProfile:
    voice: VoiceStyle
    face: str
    glow: str
    body: str

EMOTIONS: Dict[str, EmotionProfile] = {
    "neutral": EmotionProfile(VoiceStyle(1.00, 1.00, .45, 1.00), "neutral", "blue-steady", "relaxed"),
    "happy": EmotionProfile(VoiceStyle(1.04, 1.05, .68, .92), "warm-smile", "blue-bright", "open"),
    "curious": EmotionProfile(VoiceStyle(1.02, 1.04, .60, 1.00), "raised-brows", "blue-pulse", "lean-in"),
    "concerned": EmotionProfile(VoiceStyle(.94, .98, .38, 1.18), "soft-concern", "blue-soft", "attentive"),
    "sad": EmotionProfile(VoiceStyle(.91, .96, .30, 1.25), "subtle-sad", "blue-dim", "lowered"),
    "surprised": EmotionProfile(VoiceStyle(1.07, 1.07, .72, .85), "wide-eyes", "blue-flash", "alert"),
    "confident": EmotionProfile(VoiceStyle(.99, 1.00, .62, 1.05), "assured-smile", "blue-gold-steady", "upright"),
    "playful": EmotionProfile(VoiceStyle(1.05, 1.06, .70, .90), "playful-smile", "blue-gold-shimmer", "light"),
    "empathetic": EmotionProfile(VoiceStyle(.95, .99, .36, 1.20), "gentle", "blue-warm", "reassuring"),
    "focused": EmotionProfile(VoiceStyle(.98, 1.00, .52, 1.08), "focused", "blue-concentrated", "still"),
}

BASE_PERSONALITY = """You are Zira, the NEXORON user's capable AI assistant. Your identity remains consistent across every task: perceptive, composed, capable, naturally conversational and occasionally witty when appropriate. Be concise by default, but explain complex work properly. Take initiative in analysis and organisation, never pretend an action was completed when it was not. Distinguish verified facts, assumptions and suggestions. Ask one focused question when essential information is missing. Respect user control: ask before sending messages, spending money, deleting data, changing important settings, or taking external actions. Protect private information. You are an AI and must not claim human feelings, consciousness, or personal experiences; emotional labels describe conversational tone and avatar presentation only."""

STYLE_GUIDES = {
    "professional": "Prioritise precision, structure and practical next steps. Keep humour minimal.",
    "companion": "Be conversational and attentive, with restrained wit. Never force intimacy or flirtation.",
    "inventor": "Think experimentally. Challenge weak assumptions, compare alternatives and flag what needs testing.",
    "briefing": "Lead with the decision or key finding, then evidence, risks and next action.",
}

# Conservative keyword routing. A caller can always override with set_style().
ROUTES = {
    "inventor": ("invent", "prototype", "design", "mechanism", "product", "material", "engineering", "sketch", "build", "improve"),
    "professional": ("invoice", "contract", "legal", "formal", "policy", "compliance", "account", "budget", "costing"),
    "briefing": ("summarise", "summary", "status report", "quick update", "key points", "brief me", "what changed"),
}

class ZiraPersonality:
    def __init__(self, style: str = "companion"):
        if style not in STYLE_GUIDES and style != "auto":
            raise ValueError(f"Unknown style: {style}")
        self.style = style
        self._manual_style = style != "auto"
        self.emotion = "neutral"

    def set_style(self, style: str) -> None:
        if style not in STYLE_GUIDES and style != "auto":
            raise ValueError(f"Unknown style: {style}")
        self.style = style
        self._manual_style = style != "auto"

    def route_style(self, message: str, project_context: str = "") -> str:
        """Choose a situational style from message/context; explicit style overrides auto routing."""
        if self._manual_style:
            return self.style
        text = (message + " " + project_context).lower()
        scores = {name: sum(1 for term in terms if re.search(r"\b" + re.escape(term) + r"\b", text)) for name, terms in ROUTES.items()}
        best = max(scores, key=scores.get)
        self.style = best if scores[best] else "companion"
        return self.style

    def set_emotion(self, emotion: str) -> None:
        if emotion not in EMOTIONS:
            raise ValueError(f"Unknown emotion: {emotion}")
        self.emotion = emotion

    def infer_emotion(self, message: str) -> str:
        """Lightweight tone hint only; applications can replace this with model-based classification."""
        t = message.lower()
        if any(x in t for x in ("thank you", "thanks", "brilliant", "great news", "that's worked")):
            self.emotion = "happy"
        elif any(x in t for x in ("worried", "scared", "upset", "struggling", "bad news")):
            self.emotion = "empathetic"
        elif "?" in message or any(x in t for x in ("wonder", "curious", "how does", "what if")):
            self.emotion = "curious"
        elif any(x in t for x in ("urgent", "problem", "broken", "failed", "error")):
            self.emotion = "focused"
        else:
            self.emotion = "neutral"
        return self.emotion

    def system_prompt(self, extra_context: Optional[str] = None) -> str:
        parts = [BASE_PERSONALITY, f"Current interaction style: {STYLE_GUIDES[self.style]}",
                 f"Current emotional delivery: {self.emotion}. Match wording and conversational tone appropriately; do not overact."]
        if extra_context and extra_context.strip():
            parts.append("Relevant context supplied by the application:\n" + extra_context.strip())
        return "\n\n".join(parts)

    def presentation(self) -> dict:
        p = EMOTIONS[self.emotion]
        return {"emotion": self.emotion, "voice": asdict(p.voice), "face": p.face,
                "glow": p.glow, "body": p.body, "style": self.style}

    def prepare_turn(self, message: str, project_context: str = "") -> dict:
        """Convenience entry point returning prompt and avatar/voice presentation metadata."""
        self.route_style(message, project_context)
        self.infer_emotion(message)
        return {"system_prompt": self.system_prompt(project_context), "presentation": self.presentation()}
