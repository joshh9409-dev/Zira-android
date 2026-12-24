# Zira 0.7 development checkpoint
This branch is intentionally not a phone release. It keeps the 0.6.1 GLB and existing application ID; the replacement avatar is a separate approval prototype. Existing app data is not intentionally migrated or deleted.

Implemented in this branch:
- Main screen now shows recent conversation turns and an expandable text chat (the latest command/error remains visible separately).
- User-selectable local conversational tone, and bounded relevant-note retrieval over explicitly approved notes only. Teach Zira presents a separate review before the note is saved. Notes and local personality are not uploaded to cloud providers.
- Local TTS picks a conservative expression from selected tone; Qwen is labelled correctly.
- Explicit on-device camera frame labelling, no recording, no storage, no upload. No claim of full scene understanding.
- On-request snapshot of the actual 3D avatar, with a separate button that writes it to Pictures/Zira on Android 10+; NOT general AI image generation.
- Optional floating shortcut using explicit Android overlay permission and a visible foreground notification; no accessibility, no screen content read, no mic/camera, stops when locked. Not a full animated hologram overlay.
- Optional stable APK signing through GitHub Actions secrets with a user-controlled keystore. Do not commit key material. No key has been configured; builds without secrets remain debug-signed and may not update previous installs. Preserve data by using the same package/signing key with increasing versionCode. Never advise uninstall before data export/backup.

Privacy: text by default; voice only once the unlocked user enables local wake and says Hey Zira; existing lock, command review, and private-area restrictions remain. Cloud is opt-in, no new paid service deployed.

Not yet complete: replacement avatar approval and Android integration; accurate face/hair/translucent hologram texture; physically verified seated/walking motions; real speech-synchronized facial animation; 3D outfit changes; full multimodal visual understanding, built-in general image generation, richer research backend, reliable voice on the physical Honor phone, full 3D system overlay, stable signing configuration, and device test. The Avatar v2 prototype uses the MakeHuman 2020 CC0 base mesh, adult target, weights, skeleton and facial morph targets. Custom costume, hair, circuitry and procedural clips created separately; preview lighting is not portable to Android automatically.

No one should install the development build solely because its CI succeeds. Phone smoke test and user avatar approval are separate gates.
