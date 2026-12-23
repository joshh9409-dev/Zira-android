"""
Zira Wardrobe & Image Studio v1.0
A provider-neutral wardrobe and image-generation orchestration module.

This module stores wardrobe preferences and outfit presets, creates image prompts,
and delegates actual image generation to a configured provider adapter.
It does not include API keys or claim that image generation works without a provider.
"""
from __future__ import annotations

from dataclasses import dataclass, asdict
from pathlib import Path
from typing import Callable, Optional, Protocol
import json
import re
import uuid


@dataclass
class Outfit:
    id: str
    name: str
    category: str
    description: str
    accessories: list[str]
    tags: list[str]


@dataclass
class WardrobeProfile:
    preferred_colours: list[str]
    preferred_styles: list[str]
    avoid: list[str]
    self_styling_enabled: bool = True
    identity_lock_enabled: bool = True


DEFAULT_OUTFITS = [
    Outfit("professional", "Command Professional", "professional",
           "A refined futuristic command outfit with dark metallic panels, electric-blue luminous seams and restrained gold accents.",
           ["minimal gold ear cuff"], ["professional", "command", "sleek"]),
    Outfit("inventor", "Inventor Mode", "inventor",
           "A practical futuristic design-studio look with fitted dark technical layers, blue holographic circuitry and subtle gold details.",
           ["utility wrist interface"], ["inventor", "technical", "practical"]),
    Outfit("casual", "Relaxed Hologram", "casual",
           "A relaxed, elegant futuristic outfit in deep charcoal with soft electric-blue holographic trim.",
           ["simple bracelet"], ["casual", "relaxed", "elegant"]),
    Outfit("glamour", "After-hours Glamour", "glamour",
           "A glamorous, tasteful evening look with a sleek silhouette, dark metallic fabric, electric-blue highlights and gold accents.",
           ["statement earrings"], ["glamorous", "evening", "sultry"]),
    Outfit("playful", "Playful Style", "playful",
           "A playful, fashion-forward outfit with a confident silhouette, coordinated accessories and luminous blue details.",
           ["layered necklace"], ["playful", "fashion", "bold"]),
    Outfit("lingerie_inspired", "Lingerie-inspired Fashion", "lingerie-inspired",
           "A tasteful adult fashion editorial look inspired by luxury lingerie styling, with opaque coverage, elegant fabric and holographic blue accents.",
           ["delicate jewellery"], ["adult", "fashion-editorial", "sultry", "tasteful"]),
]


class ImageProvider(Protocol):
    def generate(self, prompt: str, *, size: str = "1024x1024") -> dict:
        """Return provider response metadata and generated image references."""


class WardrobeStudio:
    def __init__(self, storage_path: str | Path = "zira_wardrobe.json"):
        self.storage_path = Path(storage_path)
        self.profile = WardrobeProfile([], [], [])
        self.outfits = {o.id: o for o in DEFAULT_OUTFITS}
        self.gallery: list[dict] = []
        self._load()

    def _load(self):
        if not self.storage_path.exists():
            return
        data = json.loads(self.storage_path.read_text(encoding="utf-8"))
        self.profile = WardrobeProfile(**data.get("profile", {}))
        for item in data.get("outfits", []):
            self.outfits[item["id"]] = Outfit(**item)
        self.gallery = data.get("gallery", [])

    def save(self):
        self.storage_path.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "profile": asdict(self.profile),
            "outfits": [asdict(o) for o in self.outfits.values()],
            "gallery": self.gallery,
        }
        self.storage_path.write_text(json.dumps(payload, indent=2), encoding="utf-8")

    def set_preferences(self, *, colours=None, styles=None, avoid=None):
        if colours is not None:
            self.profile.preferred_colours = list(dict.fromkeys(colours))
        if styles is not None:
            self.profile.preferred_styles = list(dict.fromkeys(styles))
        if avoid is not None:
            self.profile.avoid = list(dict.fromkeys(avoid))
        self.save()

    def add_outfit(self, name: str, category: str, description: str,
                   accessories: Optional[list[str]] = None,
                   tags: Optional[list[str]] = None) -> Outfit:
        outfit = Outfit(str(uuid.uuid4()), name, category, description,
                        accessories or [], tags or [])
        self.outfits[outfit.id] = outfit
        self.save()
        return outfit

    def choose_outfit(self, occasion: str, *, user_request: str = "") -> Outfit:
        text = f"{occasion} {user_request}".lower()
        scores = []
        for outfit in self.outfits.values():
            haystack = " ".join([outfit.name, outfit.category, outfit.description, *outfit.tags]).lower()
            score = sum(1 for word in re.findall(r"[a-z-]+", text) if word in haystack)
            score += sum(1 for style in self.profile.preferred_styles if style.lower() in haystack)
            scores.append((score, outfit))
        scores.sort(key=lambda pair: pair[0], reverse=True)
        return scores[0][1]

    def build_zira_prompt(self, scene: str, outfit: Outfit | None = None,
                          extra: str = "") -> str:
        outfit = outfit or self.choose_outfit(scene, user_request=extra)
        identity = (
            "Preserve Zira's approved identity exactly: feminine electric-blue translucent hologram; "
            "dark hair in a high tousled bun with face-framing strands; blue eyes, soft freckles and smile; "
            "consistent face, hairstyle, proportions and holographic light-body appearance. "
            "Keep her dark spacecraft command-room visual language, electric-blue and restrained gold palette, "
            "subtle scanlines and digital particles. Do not redesign her face or identity."
        )
        preferences = ", ".join(self.profile.preferred_colours + self.profile.preferred_styles)
        avoid = ", ".join(self.profile.avoid)
        return (
            f"{identity} Outfit: {outfit.description} Accessories: {', '.join(outfit.accessories) or 'none specified'}. "
            f"Scene: {scene}. Additional direction: {extra}. "
            f"Style preferences: {preferences or 'use outfit description'}. "
            f"Avoid: {avoid or 'none specified'}. "
            "Create a polished, high-quality image with coherent anatomy, tasteful styling and cinematic lighting."
        )

    def generate_image(self, provider: ImageProvider, scene: str,
                       outfit_id: str | None = None, extra: str = "",
                       size: str = "1024x1024") -> dict:
        outfit = self.outfits.get(outfit_id) if outfit_id else None
        prompt = self.build_zira_prompt(scene, outfit, extra)
        result = provider.generate(prompt, size=size)
        entry = {"id": str(uuid.uuid4()), "prompt": prompt, "scene": scene,
                 "outfit_id": outfit.id if outfit else None, "provider_result": result}
        self.gallery.append(entry)
        self.save()
        return entry

    def list_gallery(self) -> list[dict]:
        return list(self.gallery)

    def delete_gallery_item(self, item_id: str) -> bool:
        before = len(self.gallery)
        self.gallery = [item for item in self.gallery if item.get("id") != item_id]
        changed = len(self.gallery) != before
        if changed:
            self.save()
        return changed
