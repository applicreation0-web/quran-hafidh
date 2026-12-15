# Haafidh 2.1.0 code 75 — TajweedFormer V4 transition

Status: isolated engineering branch; NOT a replacement engine, APK or release.
Base: 2dd2bb824d3ca44d69d7a66bb07aa62c3ebbfe25 (versionCode 74, fix/haafidh-210-code74-native-coherence). Audit 49589095828 succeeded; Android emulator only, not physical BOOX/acoustic receipt. Merged in PR #37 at ef9ec6fd04f5e984455b32ceec6c1d43b8f31359; comparison verified zero behind and only code 75 documents/scripts differed at that point. Binding handoff: docs/HAAFIDH_CODE74_TRANSFER_CODE75.md.
Code 74 remains unchanged and may continue receiving corrections independently. Reconcile its newest verified commits before qualifying 75; do not overwrite them. The code 74 acceptance contract in docs/HAAFIDH_CODE74_PAGE_REVIEW.md is binding.

## Frozen behavior
- Same dashboard, correction levels/families, FR/EN/WO, Patrick Hand, cream/black, historical icons, Mushaf geometry, FR/WO corpus, Hifz scheduling, progress, backup, signature and audio scope. No new UI except already requested code 74 corrections.
- Personal default: verified omissions, consonant substitutions and short-vowel substitutions. User-extensible registry of qualified families; other families off by default. No new default sensitivity, no acoustic threshold invented.
- Distinguish correct, self-corrected, selected confirmed fault, unselected confirmed fault, neutral unrecognized/unqualified. Accent is not a fault without sufficient evidence. Identical event selection for counter, rail, highlighting, correction and journal. Do not equate missing recognition with an omission.
- Correction at page end, only in masked reading/active review/corrective reread; preserve manual page navigation and page gate across lifecycle/process recreation. No automatic page jump. Retry validates only target; manual acknowledgement secondary after effective attempt or technical failure, not silence. Husary scoped playback, two extra scheduled reviews for confirmed faults only, no extra Hifz credit.

## Actual code seams inspected
- hifz-app/build.gradle.kts: minSdk 26, versionCode 74, AL_HEEKMA_ENABLED, explicit offline verification and model.onnx asset check.
- VoiceInference.java: callback interface; open() reflects HeekmaInference. Capture is currently owned by native provider.
- OfflineTilawa.java: asset presence, warmup, native lifecycle, generation fencing, pause/resume, drain and finalization.
- VoiceCorrectionLevel.java: hardcoded HEEKMA_ENGINE and native final diagnostic structure, profile registry now uses VoiceFaultProfile from the qualified code 74 baseline; preserve its selection and confirmed-only semantics.
- VoiceQuickReview.java, VoiceTakeStore.java, HifzSessionActivity.java: consume native reports, retry, page review and journal. Preserve semantics, do not manufacture Hikma-labelled evidence from V4. Retain old journal records and backup compatibility.
- Android SDK V4 is not an ONNX drop-in. Introduce a versioned backend adapter behind VoiceInference, retain single microphone owner and generation checks; adapt structured final evidence with truthful engine ID. Use SDK's settled tokens for reveal, not speculative text; validate missing terminal word separately. Explicitly qualify pause/resume, background, silence, multipage and corrective retry before replacing runtime.

## Verified vendor constraints — 2026-12-15
https://sdk.quranlab.ai/docs/quickstart/android
https://sdk.quranlab.ai/docs/concepts
https://sdk.quranlab.ai/docs/upgrade
https://sdk.quranlab.ai/docs/feedback
https://sdk.quranlab.ai/docs/engine

Android AAR, minSdk 26, ARM ABIs, key plus initial network activation/download (~55.5 MB); model protected and not an interchangeable ONNX asset. The SDK may need connectivity later and can revoke access. SDK 4.x analytics are mandatory; vendor-controlled optional recording-sharing prompt exists. Do not add a credential to Git, upload private assets, enable recording sharing or bypass licence/attestation.
The app currently forbids INTERNET and network-capable APIs. User decision 2026-12-15: option A accepted for code 75 only, including occasional connectivity for official activation/renewal. Preserve code 74 offline guard and restrict any code 75 build-policy exception to the official V4 SDK and its necessary permissions; no unrelated networking, no recording sharing, no personal data upload by Haafidh. SDK 4 mandatory anonymous operational analytics remain a documented vendor constraint; inspect actual behavior, do not claim zero telemetry. A legitimate key is still required.

V4 provides decoded tokens, acoustic heads, calibrated thresholds and reference units; it provides no finished fault scorer. Implement only documented reference computation and vendor test vectors, never bespoke acoustic rules or fake Hikma evidence. Only validated classes may be actionable after qualification. No claims of Ghunnah/Qalqalah accuracy from raw heads. Keep technical sensitivity distinct from user-visible families; use version-specific official calibration rather than hardcoded values. Do not silently switch to another motor if V4 is unavailable.

## Mandatory connection alerts (user decision 2026-12-15)
- Use official lease behavior: nominal 7 days for attested production installs, 24 hours for standard/development, possible 24-hour grace if server unreachable, not on refusal. Source: https://sdk.quranlab.ai/docs/4/offline. Check actual BOOX class; no assumed attestation.
- Silent renewal via official SDK when online. No warning while authorization is valid and no renewal need is known. When offline and renewal is approaching, warn ahead only from verified SDK expiry/status if exposed; otherwise use a clearly labeled conservative reminder based on reliable official signals, not an invented expiry date. No fake precision. Deduplicate warnings and clear after verified successful renewal.
- When official needs_connection occurs, distinguish initial model download from lease renewal via errorCause.needs if exposed; offer retry after internet connection. Refusal, download failure and key problems get distinct messages. No unnecessary redownload. Do not interrupt an already running session solely due to nominal lease expiry. Never record false learner faults due to SDK unavailability or lost audio.
- Nonintrusive cream/black Patrick Hand text, FR/EN/WO. No permanent icon, new dashboard fault family or change to fault counts. Check before beginning vocal sessions; all nonvoice Hifz functionality, manual reading, acquired progress and calendar remain usable. No silent fallback or new backend without separate decision.
- Verify activation, online renewal, offline warm/cold start, grace, actual error, retry, alert clearing, Wi-Fi reconnect, no network/credential leaks and preservation of session state on BOOX and Android. See https://sdk.quranlab.ai/docs/problems and https://sdk.quranlab.ai/docs/quickstart/android.

## SDK integration and test APK gates (verified 2026-12-15)
- Official Android dependency: ai.quranlab:tajweedformer:4.1.2 as stated by the current Android quick start; model revision is separately served and must be recorded from the SDK, never inferred from the AAR version. ARM64/ARMv7 only in the published Android AAR; do not treat the code 74 x86_64 emulator run as V4 qualification.
- Development key must be created by an authorized user at https://sdk.quranlab.ai/ after signing in with Hugging Face; register the exact test application ID separately from production (proposed com.quransafeguard.hifz.tajweedformer75). Register applicable signing certificate digest through official portal; keep keys out of public Git and public CI artifacts. No key is available/verified in this session. No private assets or audio in public artifacts.
- Native listen() ends when backgrounded; use the documented push PCM session with single microphone owner for continuity, or qualify another supported lifecycle mechanism. No invented pause acknowledgement or false completion. Source: https://sdk.quranlab.ai/docs/quickstart/android.
- Vendor calibrated check expects one complete ayah from start to stop. Joined ayat alter pronunciation at the boundary; no flag at the affected terminal word. Page slices, joined verses, unfinished recitations and omissions require bounded alignment/qualification, not direct whole-page CTC comparison. Source: https://sdk.quranlab.ai/docs/engine. No Ghunna flag from unsupported readouts. Preserve default three fault families; unresolved evidence is neutral.
- TajweedCtcReference.java and TajweedCtcReferenceTest.java are an exact forward-likelihood numerical oracle and exhaustive tiny-path tests, not a production scorer or SDK adapter. Tests not yet executed in Android/CI. Implement and verify the efficient windowed calculation, model version calibration, reference, live word alignment and whole-take vector comparisons before enabling any V4 verdict.
- No version bump, APK, signed artifact or active runtime switch yet. An APK running only Hikma must never be labelled a V4 test. A debug-only side-by-side APK may be produced after real V4 activation and end-to-end integration, without waiting for historical production signing.

## Qualification / release gates
1. Freeze actual newest code 74 commit and confirm all outstanding page-review obligations (including neutral word state, page lock, checkbox/retry and family registry).
2. Implement accepted scoped connectivity decision and obtain legitimate development key; pin exact supported SDK and actual model version, keep keys outside Git; verify BOOX attestation and offline behavior. No audio retained or sent by Haafidh.
3. Build adapter against official SDK and official calibration/reference vectors; preserve app-level lifecycle and existing user experience.
4. Same recordings against 74 and 75: clean Husary, native/non-native clean speakers, omission/short vowel/consonant deliberate mistakes, final word, self-correction, repeated and similar words, noise, silence, interruptions, actual device latency. Distinguish simulated and real audio; declare benchmark to vendor when required.
5. Audit all FR/EN/WO display/profile combinations, dashboard and journal/retry parity, Hifz schedule/Joker, restore/migration, no private assets in public Git or CI, verify merged manifest, no historical signing until qualification.
6. Only after these gates: bump versionCode to 75 (2.1.0), assemble test and final artifacts separately; preserve code 74 release path. Current branch still reports 74 deliberately: no mislabeled release.
