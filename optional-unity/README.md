# Zira Unity 3D Controller v2

This is the next code layer for Zira's rigged Unity character.

## What it adds
- Five states: `idle`, `listening`, `thinking`, `speaking`, `attending`.
- Animator bool parameters for those states.
- Randomised blinking using face blendshapes.
- Smooth smile and brow expression changes.
- Subtle chest breathing.
- Basic audio-amplitude mouth movement while the voice AudioSource plays.
- Blendshape index validation to avoid out-of-range errors.

## Unity setup
1. Import a rigged Zira character with a humanoid or compatible Animator rig.
2. Add this script to a GameObject named exactly `ZiraController`.
3. Assign the face `SkinnedMeshRenderer`, Animator, chest bone, optional head bone, and voice AudioSource in the Inspector.
4. Confirm the face mesh has the blendshapes assigned to the five indices in the Inspector. Index values are model-specific; do not assume the defaults match your model.
5. Add Animator bool parameters named `IsListening`, `IsThinking`, `IsSpeaking`, and `IsAttending`, then create transitions that use them.
6. Call `SetState` with one of the five state names.

## Android bridge
When Unity is embedded in an Android app, call:
```java
UnityPlayer.UnitySendMessage("ZiraController", "SetState", "listening");
```
The target GameObject must be active and named `ZiraController`. Call `speaking` when voice playback starts and `idle` when it ends.

## Honest limitations
- No rigged 3D model is included. This script requires the model, bones, face mesh, blendshapes and Animator Controller.
- Audio amplitude creates approximate mouth opening, not accurate phoneme/viseme lip-sync.
- This code has not been compiled or run in Unity because the Unity project and Zira model were not supplied.
- The optional `headBone` reference is reserved for a later head-look controller; this version does not rotate it.
