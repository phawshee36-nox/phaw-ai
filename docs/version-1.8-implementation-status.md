# Phaw AI Version 1.8 — implementation baseline

## Release constraints
- Keep the current Version 1.7 production site and APK unchanged until Version 1.8 passes validation.
- Google/Gmail is the only supported sign-in provider.
- Do not add image generation. Image upload, image understanding, OCR, and Android Screen Vision remain in scope.
- Screen Vision UI must use the simple first-selected visual direction: restrained dark/purple card, clear copy, no sci-fi/Jarvis holograms.
- Do not call the APK release-ready until CI build, install, and real-device tests pass.

## Repository and deployment baseline (2026-11-30)
- Repository: `phawshee36-nox/phaw-ai`
- Production branch: `main`
- Production website: `https://phaw-ai.onrender.com`
- Worker endpoint: `https://phaw-ai.phawshee903.workers.dev`
- Android app: native Java Activity + WebView, package `com.phaw.ai`
- Main currently identifies itself as Version 1.7; Android Gradle versionName is 1.7 and versionCode is 8.
- Google Identity Services is present in the main website. The Worker validates Google ID tokens against the configured OAuth client ID.
- Existing Cloud Sync still uses a client-generated Sync Code and the D1 `sync_data` table. Google sign-in is not yet the identity key for cloud sync.
- The Android app already contains a one-time MediaProjection screen capture service and sends the captured image to the multimodal AI Worker.
- The Worker uses Gemini 2.5 Flash through OpenRouter for chat and image understanding, and Cloudflare Workers AI Whisper for speech transcription.
- Whisper expects an array of audio bytes. The browser currently sends a base64 WAV string; the Worker decodes it and converts it to the required byte array before calling Whisper.
- The service worker caches the app shell and local data remains in browser storage. This is offline access, not offline model inference.

## Changes started on `upgrade/version-1.8`
1. Added a Phaw Vision card in the chat view using the selected simple dark/purple design.
2. Added a Screen Vision button that calls a native Android bridge method, without attempting screen capture from the website.
3. Added a native bridge method that opens Android's MediaProjection consent flow.
4. Routed the screen-analysis result back into the Phaw chat history so the user can continue asking questions about the captured screen.
5. Kept the production `main` branch and deployed site unchanged.

## Proactive voice assistant work (2026-11-30)
- Added an explicit user-controlled `Phaw ကိုယ်တိုင်စကားစ` toggle to the v1.8 chat controls; it is off by default and persists locally.
- Proactive checks require both proactive mode and voice replies to be enabled, the chat tab to be visible, at least four minutes without user activity, no active recording or pending send, and at least 45 minutes since the last proactive utterance.
- The assistant is asked to speak only when prior conversation, saved memories, or open tasks provide a genuinely useful and grounded prompt; otherwise it returns a no-op decision.
- Proactive utterances are saved in chat history and spoken through the existing TTS path. No always-on microphone is introduced by this feature.
- Added a short, varied voice-mode greeting no more than once per 24 hours. Proactive AI checks are throttled to one request per 10 minutes even when no useful suggestion is returned; speech is discarded if the user disables voice/proactive mode while a request is pending.
- Updated the regular assistant context to encourage relevant follow-up questions and useful suggestions without forcing a question on every reply or claiming human consciousness.
- This is a first implementation, not yet device-validated. Remaining validation includes idle timing, TTS interruptions, JSON response robustness, Burmese voice quality, network failure behavior, and wake-word coexistence.

## Remaining implementation work
- Verify the Screen Vision bridge and Android MediaProjection lifecycle on a real Android device; inspect captured-image dimensions, rotation, and cleanup behavior.
- Verify image upload and screenshot understanding end-to-end against the deployed Vision-capable model.
- Add a robust browser-side timeout, HTTP status and JSON parsing guard for chat/vision requests; show actionable offline/network errors.
- Implement actual offline inference only if a small on-device model can run within Android device storage/RAM/latency limits. Until then, clearly label offline access separately from offline AI inference.
- Replace Sync Code-based identity with verified Google-account-scoped sync. Apply the additive D1 migration only after backing up the database; do not delete legacy Sync Code data.
- Validate Burmese, English, and S'gaw Karen prompts and speech recognition. Do not claim language parity until measured.
- Audit TTS availability and voice quality on the target Redmi K80 Ultra.
- Add regression checks for Google-only login, cloud sync isolation, image payloads, speech payloads, and offline behavior.
- Update website/Android version numbers to 1.8 only after the feature set is integrated and the release candidate is built.
- Build APK, verify signature and package identity, install on device, and test before sharing an install link.

## Acceptance gates
- Screen Vision is user-initiated and Android's own consent dialog is shown before capture.
- A captured screen is analyzed by a vision-capable model; the result appears in chat and can be followed up.
- Image understanding works without any image-generation feature.
- Google authentication is verified server-side; cloud records are isolated by stable Google account subject, not email.
- Local Chat, Memory, and Tasks remain available offline; the app does not falsely claim offline model inference.
- Burmese/English/S'gaw Karen, voice input/output, and online web search are tested before being marked complete.
- APK CI succeeds, APK signature/package/version are verified, and real-device installation and smoke tests pass.


## First CI validation (2026-11-30)
- GitHub Actions run #50 completed successfully on `upgrade/version-1.8` at commit `da553df1664a200aaaeae965189d08a9e1d4eaa2`.
- Passed: live Worker health check; Cloud Sync and Whisper request smoke tests; OpenRouter Burmese chat smoke test; website JavaScript syntax; Screen Vision bridge/static checks; Android manifest validation; debug APK build; APK package identity and signature verification.
- CI artifact `Phaw-AI-Android-APK` was generated for engineering validation. It is not a Version 1.8 release APK: the production site remains on `main`/Version 1.7, and no real-device Screen Vision test has been completed.
- Next gate: inspect the CI logs/artifact, finish Google-account-based cloud sync and online search/offline AI design, then install and exercise the APK on the target Android device before release.

## Additional implementation completed after baseline

- Added an opt-in Web Search toggle in chat. The Worker retrieves up to five DuckDuckGo HTML results, passes them as untrusted reference material to the model, and returns source URLs. Search is off by default.
- Added the isolated Preview website to Worker CORS allow-list; the Preview browser smoke test confirmed the v1.8 page, Burmese chat reply, and no observed CORS/network error.
- Added browser-side API timeout and JSON/error handling to make failed requests more actionable.
- Added Google-account-scoped cloud sync. Google ID tokens are verified server-side; account identifiers are SHA-256 hashed; short-lived session tokens are stored hashed with a 30-day expiry; cloud data is encrypted with AES-GCM using a Cloudflare Worker secret before being stored in D1. Existing Sync Code data remains untouched.
- Applied additive D1 tables for `google_account_data` and `google_sessions`; legacy `sync_data` was preserved.
- Deployed Worker v1.20 with Preview CORS, Google account sync, and Web Search.
- CI run #82 passed for the latest app/backend source at the time of this status update. It verified Cloud Sync and Whisper endpoint acceptance (HTTP 200), invalid Google identity rejection (unless edge security blocks the CI-origin request), Google account sync wiring and encryption, opt-in Web Search wiring, Screen Vision bridge checks, proactive voice checks, Android debug APK build, package/version identity, and APK signature v1/v2.
- Browser automation verified the Preview Website and a live Burmese chat exchange. A separate browser run enabled Web Search, queried Cloudflare Workers AI, received a Burmese answer with a source URL, and turned the toggle back off.

## Still not verified / not complete

- Real Android install and runtime test on the target Redmi K80 Ultra. CI validates the APK build and signature only; it does not install the app on that physical device.
- Burmese speech recognition quality in a real room and with the phone's actual speech-recognition provider.
- Burmese TTS voice availability and naturalness on the target device. Android TTS currently requests `my-MM`; actual installed voice quality depends on the device's TTS engine and language data.
- Screen Vision capture lifecycle, screen rotation/dimensions, and screenshot analysis on the physical device.
- Google Login and cross-device Cloud Sync with a real user Google account. CI validates code paths and rejects an invalid token; it does not perform an authenticated user login.
- S'gaw Karen language quality and speech recognition have not been measured.
- Actual on-device Offline AI inference is not implemented. Current offline capability is cached app-shell/local-data access only. Do not describe it as offline AI.
- Wake-word operation is app-open only and requires Android speech-recognition services; it is not an always-on background service.
- Final signed release APK / Play Store release is not prepared. Current APK is a debug/test build.
