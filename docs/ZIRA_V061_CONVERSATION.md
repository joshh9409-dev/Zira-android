# Zira 0.6.1 conversation repair
Base: version 0.6 pose build, original model and private-action policy preserved.

- Tap **Install free AI** -> **Download & install free AI** on Wi-Fi. The official public LiteRT Qwen 2.5 0.5B int8 / 1280-context MediaPipe TASK file is about 547 MB. A SHA-256 verification is required before replacing the previous model. The prior licensed Gemma import remains supported. Model inference must be tested on the target Honor phone; this small local model is not equivalent to a commercial cloud LLM.
- Source and license: https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct (Apache 2.0). Direct file and checksum taken from the publisher's file page.
- Recent dialogue is included in local model prompts. History is visible and clearable; storage across app restarts is separately opt-in. Approved notes remain separately managed. Cloud context is opt-in, requires updated private server, and sends only bounded recent dialogue, never notes or selected images. No server is provisioned by this build.
- Home **Photo** chooses a specific image; the included ML Kit on-device labeler provides possible categories, not full visual reasoning, OCR or facial identification. Photos/labels are not retained automatically or uploaded to Zira's cloud.
- Home **Create image** prepares a user-reviewed prompt and opens the existing Perchance hand-off. This is external generation, not a native model.
- Microphone grants can start wake detection after explicit enable; voice remains offline-only and stops when locked. TTS diagnostics and settings link are visible. No new voice recordings or notification reading.
- Existing 3D asset/poses unchanged. No native testing on Honor yet. Debug keystore differs from previous ephemeral CI builds unless separately configured.
