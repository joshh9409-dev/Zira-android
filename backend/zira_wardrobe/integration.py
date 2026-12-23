from __future__ import annotations
from dataclasses import asdict, dataclass
from typing import Protocol
from zira_wardrobe import WardrobeStudio

@dataclass
class ZiraContext:
    active_mode: str
    emotion: str
    occasion: str
    styles: list[str]
    colours: list[str]
    avoid: list[str]

class PersonalityContextSource(Protocol):
    def get_current_context(self) -> dict: ...

class MemoryPreferenceSource(Protocol):
    def get_wardrobe_preferences(self) -> dict: ...

class ZiraStyleCoordinator:
    MODE_OCCASIONS = {
        "professional": "professional command briefing",
        "inventor": "inventor design session",
        "companion": "casual conversation",
        "briefing": "professional briefing",
    }

    def __init__(self, studio: WardrobeStudio, personality=None, memory=None):
        self.studio, self.personality, self.memory = studio, personality, memory

    def refresh_context(self, occasion_override=None):
        p = self.personality.get_current_context() if self.personality else {}
        m = self.memory.get_wardrobe_preferences() if self.memory else {}
        mode = str(p.get("mode", "companion")).lower()
        context = ZiraContext(
            mode, str(p.get("emotion", "neutral")),
            str(occasion_override or p.get("occasion") or self.MODE_OCCASIONS.get(mode, "casual conversation")),
            list(m.get("styles", [])), list(m.get("colours", [])), list(m.get("avoid", []))
        )
        # Only explicitly approved preferences supplied by the memory adapter are applied.
        self.studio.set_preferences(colours=context.colours, styles=context.styles, avoid=context.avoid)
        return context

    def choose_zira_outfit(self, occasion_override=None):
        context = self.refresh_context(occasion_override)
        outfit = self.studio.choose_outfit(context.occasion,
                    user_request=f"{context.active_mode} mode {context.emotion} expression")
        return {"context": asdict(context), "outfit": asdict(outfit)}

    def build_self_image_prompt(self, scene, occasion_override=None, extra_direction=""):
        choice = self.choose_zira_outfit(occasion_override)
        outfit = self.studio.outfits[choice["outfit"]["id"]]
        return {"context": choice["context"], "outfit": choice["outfit"],
                "prompt": self.studio.build_zira_prompt(scene, outfit, extra_direction)}

class DemoPersonality:
    def __init__(self, mode="inventor", emotion="focused"):
        self.mode, self.emotion = mode, emotion
    def get_current_context(self):
        return {"mode": self.mode, "emotion": self.emotion}

class DemoMemory:
    def get_wardrobe_preferences(self):
        return {"styles": ["glamorous", "sleek"], "colours": ["electric blue", "black"], "avoid": []}
