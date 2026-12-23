# Zira Android Hologram UI v1.8

This is a Jetpack Compose UI starter for the approved Zira shipboard-AI visual direction.

## Included
- Full-body hologram artwork cropped from the approved concept image.
- Dark spacecraft-style interface with blue holographic panels and gold active accent.
- Subtle breathing-scale, sway and vertical-float animation.
- Scanline and particle effects, projection rings.
- Click callbacks for voice and action controls.

## Integration
1. Copy `app/src/main/res/drawable/zira_hologram.png` into the Android app's `app/src/main/res/drawable/`.
2. Copy `ZiraHologramScreen.kt` into package `com.nexoron.zira.ui`, or change the package and `R` import to match your app.
3. Ensure the app uses Jetpack Compose and Material 3.
4. In an Activity or navigation destination, call `ZiraHologramScreen(onVoiceTap = { ... }, onAction = { action -> ... })`.

## Important limitations
- This is a UI component and asset pack, not a complete APK or standalone Android project.
- The supplied approved concept image is a still image. The current animation adds subtle projection movement, not true skeletal animation, walking, facial expressions, lip-sync or independent hand gestures.
- The voice/action callbacks are integration points; they are not connected to the Zira backend yet.
- The Kotlin source has not been compiled against your app's Gradle/dependency versions or tested on your Honor Magic V5.
- For genuine walking and expressive movement while keeping her exact identity, the next asset should be a rigged 3D avatar or a set of consistent animation frames generated from the approved reference.
