# Zira recovery integration bundle (source assembly, not an APK)

This bundle assembles the uploaded Zira modules into one consistent working layout.
It does not replace the original ZIPs or any GitHub repository.

## Included
- Android Compose hologram screen and motion controller from the `existing-ui-v1_9` folder.
- Wardrobe and image-studio Compose screen v1.2.
- Perchance prompt/share/import bridge v1.4.
- Android emotional TTS wrapper v1.2.
- Zira Core v1.8 backend, including task/product workflows, verification, learning, memory and heartbeat.
- Personality Engine v1.1 (preferred over v1.0).
- Wardrobe Python module and personality/memory adapter from the v1.1 integration archive.
- 3D object inspection module v1.0 (optional backend extension).
- Android heartbeat worker/notification reference files.
- Unity 3D Controller v2 as an optional Unity-only component.
- NEXORON LLM Cache v1.2 as a standalone backend package (not yet connected to Core).

## Important build status
This is a source integration assembly. The uploaded archives did not include an Android Gradle project:
there is no `settings.gradle`, app `build.gradle`, Gradle wrapper, complete manifest, launcher Activity,
navigation/ViewModel, or complete app resources. Therefore this bundle cannot yet produce an APK.
The Kotlin components have not been compiled together, and the Honor Magic V5 has not been device-tested.

## Architecture and integration boundaries
- Android UI files are under `android/app/src/main/...`; add them to the actual Android app module.
- Backend source is under `backend/`. The `zira` package is the Core v1.8 backend.
- `zira_personality`, `zira_wardrobe`, and `zira_3d` are separate Python packages copied alongside Core.
  The wardrobe adapter is a starter adapter and still needs concrete personality/memory implementations.
- Perchance remains a user-driven browser workflow. Zira copies/shares prompts and imports an image selected by the user; it does not automate generation.
- Android emotional voice uses installed Android TTS and offers only subtle pitch/rate changes.
- Unity controller is not part of the native Android build unless a Unity player is deliberately embedded.
- The Core heartbeat integration is read-only. It does not run tasks or take external actions.
- Keep backend private until authentication and HTTPS deployment are configured. Core README documents the localhost-only MVP boundary.

## Next required work to make an installable app
1. Recover or select the complete Android Gradle project and launcher Activity.
2. Merge these components into its existing package structure, resolve Compose/AndroidX dependencies and navigation/ViewModel wiring.
3. Wire wardrobe preferences to the v1.8 personal-memory API with explicit user confirmation.
4. Wire the personality engine output to Android response prompts and avatar/voice state.
5. Add a real image-provider backend or keep Perchance as the explicit manual handoff.
6. Configure backend authentication and HTTPS before connecting the phone remotely.
7. Compile debug APK, run unit/instrumentation tests, then test on the Honor Magic V5 including fold/unfold and overlay behaviour.

## Source precedence
- Personality Engine v1.1 supersedes v1.0.
- Wardrobe + personality/memory integration v1.1 is used for the backend adapter; Wardrobe Android UI v1.2 is used for the Android screen.
- Core v1.8 is the backend base.
- The older Unity emotion controller is retained only as optional source, not merged into native Android.


See `SOURCE_VERSION_AUDIT.md` for the audit of the additional uploads and why older duplicates were not copied into the active source tree.
