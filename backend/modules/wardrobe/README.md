# Zira Wardrobe & Image Studio v1.0

A provider-neutral module for Zira's wardrobe, preference profile, identity-consistent prompt construction, image-provider delegation and gallery metadata.

## Included
- Professional, inventor, casual, glamour, playful and tasteful lingerie-inspired fashion presets.
- Custom outfit creation and accessory lists.
- Persistent, editable colour/style preferences and avoid-list.
- Self-styling selection based on occasion and stored preferences.
- Image prompt builder that preserves Zira's approved face, hairstyle, proportions and holographic identity.
- Provider adapter interface and gallery metadata storage.
- Unit tests using a mock image provider.

## Important integration boundary
This package does **not** contain an image-generation API key or a live provider. `generate_image()` delegates to an adapter implementing `generate(prompt, size=...)`. Connect a real image-generation service and store its credentials securely on the backend before live image generation is available. The mock provider in tests does not create a real image.

## Quick start
```python
from zira_wardrobe import WardrobeStudio

studio = WardrobeStudio("data/zira_wardrobe.json")
studio.set_preferences(colours=["electric blue", "black"], styles=["glamorous", "minimal"])
outfit = studio.choose_outfit("evening", user_request="sultry but elegant")
prompt = studio.build_zira_prompt("shipboard observation deck", outfit)
print(prompt)
```

To enable actual generation, implement the `ImageProvider` protocol and pass the adapter to `studio.generate_image(...)`.

## Android integration
See `android/ZiraWardrobeState.kt` for a UI state model and callbacks. It is a Compose integration starter, not a complete Android application. Wire callbacks to the backend API and a real image provider. The gallery screen stores metadata/remote image references; it does not persist image binaries itself.

## Safety and privacy
- Wardrobe preferences are stored locally in the module's JSON file unless the host app changes the storage adapter.
- No camera, microphone, social-app, or notification access is included.
- Image generation is an explicit user-requested action in this starter. Add a visible approval step before sending prompts to a remote provider.
- Do not store sensitive personal data in wardrobe preferences.

## v1.1 personality and memory integration
`zira_wardrobe.integration.ZiraStyleCoordinator` accepts adapters for the existing personality and memory services. Personality supplies active mode/emotion; memory supplies explicitly approved wardrobe preferences. The coordinator selects an outfit and builds an identity-preserving self-image prompt. Connect the adapters to the host app's actual Zira APIs. Demo adapters are for tests only.
