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
- Finish the LiteRT-LM on-device model integration, verify its Kotlin/Java build, download and checksum validation, and real-device CPU inference. The app must label its 614 MB model download and distinguish text-only offline AI from online search, vision, and speech.
- Google-account-scoped sync is now implemented in the v1.8 branch and Worker v1.20; verify a real Google login, encrypted upload/restore, and two-device conflict flow before release. Legacy Sync Code data remains untouched.
- Validate Burmese, English, and S'gaw Karen prompts and speech recognition. Do not claim language parity until measured.
- Audit TTS availability and voice quality on the target Redmi K80 Ultra.
- Add regression checks for Google-only login, cloud sync isolation, image payloads, speech payloads, and offline behavior.
- Website and Android preview are labelled Version 1.8; production main remains Version 1.7 until all acceptance gates pass.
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

- Added an opt-in Web Search toggle in chat. The Worker retrieves up to eight DuckDuckGo HTML results, passes them as untrusted reference material to the model, and returns source URLs. Search is off by default.
- Added the isolated Preview website to Worker CORS allow-list; the Preview browser smoke test confirmed the v1.8 page, Burmese chat reply, and no observed CORS/network error.
- Added browser-side API timeout and JSON/error handling to make failed requests more actionable.
- Added Google-account-scoped cloud sync. Google ID tokens are verified server-side; account identifiers are SHA-256 hashed; short-lived session tokens are stored hashed with a 30-day expiry; cloud data is encrypted with AES-GCM using a Cloudflare Worker secret before being stored in D1. Existing Sync Code data remains untouched.
- Applied additive D1 tables for `google_account_data` and `google_sessions`; legacy `sync_data` was preserved.
- Deployed Worker v1.21 with Preview CORS, Google-account sync, opt-in Web Search, and Whisper large-v3-turbo speech transcription.
- CI run #82 passed for the latest app/backend source at the time of this status update. It verified Cloud Sync and Whisper endpoint acceptance (HTTP 200), invalid Google identity rejection (unless edge security blocks the CI-origin request), Google account sync wiring and encryption, opt-in Web Search wiring, Screen Vision bridge checks, proactive voice checks, Android debug APK build, package/version identity, and APK signature v1/v2.
- Browser automation verified the Preview Website and a live Burmese chat exchange. A separate browser run verified Web Search freshness: the first run exposed stale results, so the Worker was updated to use browser headers and current-year query expansion. A repeat browser test returned Android 17 with eight source links in Burmese. Search remains opt-in.

## Still not verified / not complete

- Real Android install and runtime test on the target Redmi K80 Ultra. CI validates the APK build and signature only; it does not install the app on that physical device.
- Burmese speech recognition quality in a real room and with the phone's actual speech-recognition provider. Worker v1.21 uses Whisper large-v3-turbo with Burmese as the default language hint and Auto/English options; CI verifies payload/schema acceptance, not transcript accuracy.
- Burmese TTS voice availability and naturalness on the target device. The Android app now checks my-MM support and exposes the Android TTS language-data installer; actual installed voice quality still depends on the device's TTS engine and language data.
- Screen Vision capture lifecycle, screen rotation/dimensions, and screenshot analysis on the physical device.
- Google Login and cross-device Cloud Sync with a real user Google account. Backend encryption, session storage, D1 schema and client conflict handling are implemented, but no authenticated user login or two-device restore has been performed.
- S'gaw Karen text-response guidance has been added to the online and offline prompts, but quality has not been measured. Whisper's voice-language selector currently supports Auto, Burmese and English only; S'gaw Karen speech recognition/TTS remains unsupported.
- On-device Offline AI integration is now in progress: LiteRT-LM 0.18.0 and Qwen3-0.6B (614 MB) download/verification/native bridge code have been added to the v1.8 branch. The first APK build failed due Java/Kotlin JVM target mismatch; the target was aligned to JVM 17 and the next CI build is pending. No offline inference has yet been run on the Redmi K80 Ultra.
- Wake-word operation is app-open only and requires Android speech-recognition services; it is not an always-on background service.
- Final signed release APK / Play Store release is not prepared. Current CI artifacts are debug/test builds only.


## Latest offline AI implementation (2026-11-30)
- Added Kotlin support and Google's LiteRT-LM Android runtime (litertlm-android 0.18.0).
- Added a Qwen3-0.6B model downloader using the public LiteRT Community model file, with minimum-size and SHA-256 integrity checks. The model is stored in the app's private files directory and is not bundled in the APK.
- Added a single-threaded native inference manager using the CPU backend, plus WebView bridge callbacks for download progress, local answers, and status.
- Added explicit Offline AI mode and a one-time model download control. When offline, text prompts route to the local model; image understanding remains online-only.
- The model is approximately 614 MB. The user must download it once on the Android device while online. The local model is a compact assistant and must not be represented as equal to the online model.
- First compile exposed a Java/Kotlin JVM target mismatch. Both were aligned to JVM 17; final compilation and real-device inference remain pending.


## Latest speech and offline integration updates (2026-11-30)
- Upgraded the online speech backend to Cloudflare Workers AI Whisper large-v3-turbo. The Worker accepts the browser's base64 WAV payload, passes the base64 string to the model, and accepts language hints.
- Added a voice-language selector defaulting to Burmese, with Auto and English choices. The Worker supplies a Burmese transcription prompt when my is selected.
- Added Android TTS diagnostics for the my-MM locale and a control that opens the Android TTS language-data installer. This checks language availability only; it does not prove natural Burmese pronunciation.
- Added cautious S'gaw Karen text-response guidance to both online and offline assistants. S'gaw Karen language quality remains unmeasured, and speech support is not available in the current selector.
- Offline model context now includes up to ten recent messages, eight memories, and eight tasks on the first local inference turn after app start.
- Worker v1.21 is live and its health endpoint reports Whisper large-v3-turbo with base64 input.


## Verified CI build 118 (2026-11-30)
- GitHub Actions run 118 completed successfully at commit 5a0957f048ee5fa0295d511f4f991d566852a700.
- Live backend health check passed; Worker 1.21 was reachable.
- Cloud Sync legacy endpoint, Whisper large-v3-turbo base64 audio payload, Burmese language hint, and OpenRouter chat smoke tests passed.
- Static checks passed for Google-account sync/session encryption, Preview CORS, opt-in Web Search, Screen Vision bridge, proactive voice safeguards, Burmese TTS diagnostics, Burmese/English speech selection, and on-device LiteRT-LM wiring.
- Android debug APK build, package/version identity, and v1/v2 signature verification passed. Artifact: Phaw-AI-Android-APK (debug/test only).
- This CI run did not install the APK on the physical Redmi K80 Ultra, download the 614 MB model, run local inference, test Burmese TTS naturalness, or complete a real Google-account/two-device sync.
- Production main branch remains Version 1.7; v1.8 remains isolated on upgrade/version-1.8.


## Side-by-side preview APK build 132 (2026-11-30)
- Added a preview product flavor with application ID com.phaw.ai.preview, version name 1.8-preview, and app label Phaw AI Preview. It installs alongside the existing com.phaw.ai app and does not require uninstalling the existing app.
- Kept the production-ID debug flavor at com.phaw.ai, version 1.8, for future release signing; do not install it over an existing signed app unless the original signing key is available.
- GitHub Actions run 132 passed all validation, Worker smoke tests, both APK builds, package/version checks, app-label check, and v1/v2 signature verification.
- The side-by-side preview APK artifact contains both production-ID debug and preview-ID debug packages. The preview package is the safe one to use for target-device testing.
- The preview APK is still a debug/test build, not a release-signed Play Store package.

## Latest validation update (2026-11-30, 22:30 Myanmar time)

- GitHub Actions run #138 completed successfully at commit `5b05f42c53e7a1d0be600521dc998cfb1f6e2be5`.
- The Worker Web Search implementation was changed from unreliable HTML scraping to the OpenRouter `openrouter:web_search` server tool. Search is opt-in, capped at five results and one search use per request; citation annotations are returned to the app.
- Cloudflare Worker script update completed successfully. Preview website deployment is live on Render.
- Live browser retest: Burmese greeting chat returned a non-empty Burmese response; Web Search returned a current answer with external source URLs; the Web Search toggle was turned off after testing.
- CI passed Worker JavaScript syntax, Google sync encryption/session wiring, Web Search tool/citation wiring, Screen Vision bridge checks, proactive voice safeguards, Android build, package/version identity, and APK v2 signature checks.
- CI artifact `Phaw-AI-Android-APK` (artifact ID `15398966552`) contains production-debug and preview-debug APKs. These are engineering/test builds, not release-signed Play Store APKs.
- Production `main` / Version 1.7 remains unchanged.
- Still not verified: installation and runtime on the user's Redmi K80 Ultra; real Google sign-in and two-device sync; Burmese speech recognition accuracy and natural TTS; Screen Vision capture lifecycle; first-time Qwen3 model download and offline inference; S'gaw Karen voice support. These remain release blockers.
