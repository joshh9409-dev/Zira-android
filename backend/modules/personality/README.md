# Zira Personality Engine v1.1

Adds situational personality routing while preserving one stable Zira identity.

## What's new
- `style="auto"` chooses companion, professional, inventor or briefing style from message/context keywords.
- Explicit `set_style(...)` remains a manual override until `set_style("auto")` is selected.
- Lightweight emotional tone hints select one of ten existing emotion profiles.
- `prepare_turn(message, project_context)` returns the provider system prompt and avatar/voice presentation metadata together.
- The base identity and safety/accuracy instructions remain constant across styles.

## Example
```python
from zira_personality import ZiraPersonality
zira = ZiraPersonality(style="auto")
turn = zira.prepare_turn("Improve this prototype design", "Active project: NEXORON")
provider_system_prompt = turn["system_prompt"]
avatar_and_voice_state = turn["presentation"]
```

## Validation and limits
Run `python -m unittest discover -s tests -v` from this directory. The keyword router is intentionally simple and deterministic; production integration can replace it with model-based intent classification. Emotion inference is a tone hint, not a claim that Zira literally feels emotions. The package is not yet connected to Zira Core, Android or Unity.
