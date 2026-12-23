# Zira animation controls v1

This package contains an engine-neutral Kotlin controller for the existing Zira GLB.

## What is supported now
- Uses the existing `Head` bone for subtle idle head motion.
- Exposes a per-frame speech amplitude input for mouth animation.
- Includes a timed blink envelope, ready for facial morph targets.
- Does not alter the original GLB or its 65-joint skeleton.

## Current model limitation
The current GLB has one `Body` mesh, one skin, 65 joints and one `Zira_Idle_Breathing` animation. It has no facial morph targets and no jaw bone. Therefore blink and mouth movement will remain inactive until the model is updated with `Blink_L`, `Blink_R` and `Mouth_Open` morph targets (or equivalent renderer-supported controls).

## Integration
Implement `ZiraAvatarRig` using the bone and morph-target APIs in the Android renderer. Call `update(deltaSeconds, speechLevel, isSpeaking)` once per frame. `speechLevel` should be a normalized 0..1 audio envelope or viseme-derived mouth-open value. Set morph indices in `ZiraFaceMorphs` after the face morphs exist.

Do not run the GLB idle animation and the procedural head rotation at full weight simultaneously unless the renderer supports animation blending. Otherwise use the GLB clip for breathing and this controller for head motion only.
