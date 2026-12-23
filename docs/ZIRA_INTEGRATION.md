# Zira 0.3 integration
This branch integrates the recovered project sources into the existing Android repo. No release signing key or service credentials are included.

## Android runtime
- The accepted Y-up character is stored as app/src/main/assets/zira.glb (original animated GLB). It has one skin, 65 joints and the four-second Zira_Idle_Breathing clip. The Filament 1.57.1 viewer normalizes model bounds, provides drag/pinch orbit and loops the animation at approximately 30 FPS. Rendering stops when the view detaches or becomes invisible. If Kotlin-level loading fails, the existing app's still image is used.
- Android TTS uses the recovered emotional voice module. The system recognition intent is optional and may be unavailable on some devices.
- Local mode includes typed/dictated simple commands and explicit notes ("remember ...", "memory"). It is not a language model.
- Wardrobe and Perchance use the recovered Android UI, persistent local selection and style preferences, manual copy/share/browser prompt flow and Android document picker. Selecting an outfit does not yet swap GLB meshes; image generation is manual. Imported image references are private to the app and the most recent image can be opened with Android.
- The GLB has no facial morph targets. Blink, lip-sync, walk, gestures and wardrobe mesh swaps are not implemented. The prior engine-neutral controller and static presentation are retained in docs/recovered for future work.

## Backend and optional systems
The recovered v2 bundle contains Core 1.8, Personality 1.1, Wardrobe integration 1.1, Object Intelligence, LLM cache 1.2 and optional Unity controller source. The backend is separate Python source, **not installed/running on the phone**. The cache is standalone. The heartbeat files are examples, not active runtime; there is no configured authenticated HTTPS backend. Do not expose the development API directly to the public internet. No real API credentials should be committed or included in an APK.

## Provenance
The user-provided Zira character was generated via amni-companion image3d using the Universal Base Characters donor by Quaternius (CC0 1.0); the user supplied Zira reference design and accepted the output. See https://github.com/Amnibro/amni-companion/blob/main/NOTICE.md. The third-party AGPL-3.0 toolkit itself is not bundled in this Android source. The original Blender and cloud-build instructions are retained as development aids; the previously generated animated GLB is the Android runtime asset.

## Build
Run gradle assembleDebug using JDK 17, Android SDK 35, and Gradle 8.11.1 as configured in the workflow. The debug APK is not a signed production release. The original main branch is intentionally unchanged until the integration compiles and the user can test it on-device.

The Unity emotion controller v1 is separately retained under optional-unity/emotions-v1; it is an alternative implementation, not a simultaneous second Unity component. Both Unity controllers need a configured Unity project and a suitable face rig.

Local source verification: 27 Core tests, 8 Personality tests, 6 Wardrobe tests and 11 LLM cache tests passed (52 total). The 3D analyzer test requires trimesh, which is not installed in this workspace; the Android compile and device runtime still require validation.
