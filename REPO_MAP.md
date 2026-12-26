# REPO_MAP.md — Joyride Multi (Phase 0 REA)

## 1. Source of Truth & Identity

| Item | Exact value |
|---|---|
| Attached APK | `/data/user/0/ai.antigem/files/home/.antigem/uploads/cea7cf3dcaaf4221/joyride-multi-0.3.0.apk` (71,337,584 bytes) |
| APK build metadata | `META-INF/version-control-info.textproto`: revision `bf83df44d91cb9f2ab4599ef2d81281d92f7a90a`; `app-metadata.properties`: AGP `9.4.1` |
| Exact source repo | `https://github.com/Manishkumarsingh41/joyride-multi` @ `bf83df44` (public; commit message `Update from joyride-multi-e1feaadc.zip`) — exact match to APK |
| Local workspace | `/data/user/0/ai.antigem/files/home/projects` contains **no** Joyride checkout (only `agy-provider-new`, `new-agy-repo`, `kaggle-uncensored`, proxies) |
| Read-only inspection clone | `/data/user/0/ai.antigem/files/usr/tmp/opencode/joyride-multi` |
| GitHub auth in this environment | `DOJGAMING7` — has `pull` only on `Manishkumarsingh41/joyride-multi`, **no `push`** |

Upstream base: `fundotinc/joyride` (MIT, Skydive port). This fork adds the multi-provider OpenAI-compatible pool, auto-switch backups, local-server discovery, and on-phone Gemma.

## 2. Gradle / SDK / Dependencies

`app/build.gradle.kts`:
- `namespace = "inc.fun.joyride"`, `applicationId = "inc.fun.joyride.multi"`
- `compileSdk = 37`, `minSdk = 26`, `targetSdk = 37`, `versionCode = 30`, `versionName = "0.3.0"`
- `JavaVersion.VERSION_17`; `abiFilters = arm64-v8a, armeabi-v7a, x86_64`
- `sourceSets.main`: `java.directories.add("../kernel/service/src")`, `kotlin.directories.add("../kernel/service/src")`, `assets.directories.add("../kernel/runtime")`
- `release`: `isMinifyEnabled = true`, `isShrinkResources = true`, proguard default + `proguard-rules.pro`; signed with `SKYDROID_STORE`/`SKYDROID_PASSWORD` (alias `skydroid`) if present, else debug key
- `debug`: `applicationIdSuffix = ".debug"`
- `lint`: `checkReleaseBuilds = false`, `abortOnError = false`
- Dependencies:
  - `androidx.activity:activity:1.13.0`
  - `androidx.browser:browser:1.10.0`
  - `com.google.ai.edge.litertlm:litertlm-android:0.21.0`
  - `io.github.dokar3:quickjs-kt-android:1.0.3` (QuickJS **already present**: `com.dokar.quickjs` + `libquickjs.so`)
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2`
  - `io.github.webrtc-sdk:android:150.7871.10`
  - `testImplementation`: `junit:junit:4.13.2`, `org.json:json:20250517`
  - `androidTestImplementation`: `androidx.test:runner:1.7.0`, `androidx.test.ext:junit:1.3.0`
- **Not present**: Room, Compose, Gson, OkHttp, JS/JSON hot-sync downloader. HTTP uses `java.net.HttpURLConnection`; JSON uses `org.json`; UI is hand-built Android Views + OpenGL ES 3.0 art.
- `settings.gradle.kts`: `rootProject.name = "Joyride"`, `include(":app")`; `build.gradle.kts`: buildscript classpath `com.android.tools.build:gradle:9.4.1` and `org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.10`.
- `.github/workflows/build.yml`: triggers on **every push to `main`/`master`** + `workflow_dispatch`. Job `apk`: JDK 21, `./gradlew assembleRelease`, copies `app-release.apk` → `dist/joyride-multi-$version.apk`, `apksigner verify`, SHA256SUMS, uploads artifact, publishes GitHub Release `v$VERSION-build.$GITHUB_RUN_NUMBER`. Job `checks`: `node --test tests/*.test.mjs`, `./gradlew testDebugUnitTest`, `lintRelease` (continue-on-error).
  - **Critical conflict with Phase 1**: pushing ANY file to `main` triggers a full APK build + release. Must add `paths-ignore` for `hot_modules/**` + `PROJECT_STATE.md` + `REPO_MAP.md` (or a separate `hot-modules` branch) before Phase 1 pushes.

## 3. AndroidManifest.xml (exact)

`app/src/main/AndroidManifest.xml`:
- `<uses-sdk tools:overrideLibrary="com.google.ai.edge.litertlm, com.google.ai.edge.litert"/>`
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `FOREGROUND_SERVICE_MICROPHONE`, `ACCESS_LOCAL_NETWORK`; plus generated `inc.fun.joyride.multi.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
- `<uses-feature android:name="android.hardware.microphone" android:required="false"/>` + many optional `uses-native-library` entries
- `<queries>`: CustomTabsService, HOME, ALL_APPS, LAUNCHER, RecognitionService, TTS_SERVICE
- `<application>`: `allowBackup="false"`, `usesCleartextTraffic="true"`, `dataExtractionRules="@xml/backup"`, `theme="@style/App"`
- Components:
  - Activity `inc.fun.joyride.MainActivity` (exported, `singleTask`, MAIN/LAUNCHER)
  - `activity-alias` `${applicationId}.WidgetStart` → `.MainActivity`
  - Receiver `inc.fun.joyride.StartWidget` (APPWIDGET_UPDATE, `@xml/start_widget`)
  - Service `inc.fun.joyride.StartTile` (QS tile, `BIND_QUICK_SETTINGS_TILE`, toggleable)
  - Service `inc.fun.joyride.SignInService` (`foregroundServiceType="shortService"`)
  - Service `inc.fun.joyride.skydive.SkydiveForeground` (`mediaProjection|microphone`, exported=false)
  - Service `inc.fun.joyride.skydive.SkydiveWindows` (`BIND_ACCESSIBILITY_SERVICE`, exported=true, `@xml/accessibility`)
- `@xml/accessibility`: `flagRetrieveInteractiveWindows|flagInputMethodEditor|flagReportViewIds`, `canRetrieveWindowContent="true"`, `canPerformGestures="true"`, `typeTouchInteractionStart` etc.

## 4. Exact File Paths — Core Systems

| Role | Path |
|---|---|
| MainActivity (setup/home/launch/prompts) | `app/src/main/java/inc/fun/joyride/MainActivity.kt` (708 lines) |
| UI setup & HomeView | `app/src/main/java/inc/fun/joyride/art/SetupViews.kt` (608 lines) |
| Provider pool UI | `app/src/main/java/inc/fun/joyride/art/ProviderView.kt` (425 lines) |
| OpenGL art / menus | `app/src/main/java/inc/fun/joyride/art/{SetupGl,SetupViews,SkyView,KineticView,AppOrbit,AppTiles,GalaxyGuideView,GalaxyMenuIcons,ProviderView,Unwrap*}.{kt,java}` |
| QS tile / widget | `app/src/main/java/inc/fun/joyride/{StartTile,StartWidget,ControlsWait,AccessGuide,ChatLogin,ChatCredentials,SignInService}.kt` |
| **AccessibilityService** | `kernel/service/src/inc/fun/joyride/skydive/SkydiveWindows.kt` (155 lines) |
| **Foreground session / MediaProjection orchestrator** | `kernel/service/src/inc/fun/joyride/skydive/SkydiveForeground.kt` (279 lines) |
| **MediaProjection frame grabber (API path)** | `kernel/service/src/inc/fun/joyride/agent/ScreenGrabber.kt` (107 lines) |
| Live WebRTC screen-share (Skydive path) | `kernel/service/src/inc/fun/joyride/skydive/{SkydivePeer,SkydiveVideo,SkydiveSignaling,SkydiveCalls,SessionPeer,SessionMicrophone}.{kt,java}` |
| **Touch / gesture dispatch** | `kernel/service/src/inc/fun/joyride/skydive/SkydiveGesture.kt` (125 lines) |
| **Overlay / cursor / ink / banner** | `kernel/service/src/inc/fun/joyride/skydive/{SkydiveOverlays,SkydivePointer,SkydiveInk,SkydiveAnnouncement,InkMarks,CursorIdle,VoiceBars,VoiceSpectrum}.{kt,java}` |
| Text input / editor binding | `kernel/service/src/inc/fun/joyride/skydive/SkydiveEditor.kt` |
| **Custom Provider Pool model + storage** | `kernel/service/src/inc/fun/joyride/agent/{LlmProvider,LlmSettings,LlmClient,LlmRouter,Backups,Limits,LocalServers}.kt` |
| **Agent loop & parser & API session** | `kernel/service/src/inc/fun/joyride/agent/{AgentLoop,AgentAction,AgentPeer,AgentVoice,ScreenText,OnPhoneEngine,OnPhoneModels,OnPhonePrompt}.kt` |
| QuickJS protocol runtime (Skydive wire) | `kernel/runtime/skydive/{android,commands,peer,session}.mjs`, `timing.json` |
| Strings / theme / resources | `app/src/main/res/values/{strings,colors,styles,galaxy}.xml`, `app/src/main/res/xml/{accessibility,backup,start_widget}.xml` |

**v0.3.2 additions**: `kernel/service/src/inc/fun/joyride/skydive/SteerActivity.kt` (original full-screen messenger, replaced in v0.3.3), `kernel/service/src/inc/fun/joyride/skydive/NativeDiagnostics.kt` (one-tap draw/touch proof), `app/src/main/java/inc/fun/joyride/art/EngineView.kt` and `app/src/main/java/inc/fun/joyride/art/ToolsView.kt` (Engine/Tools screens, layouts `engine_view.xml` / `tools_view.xml`).

**v0.3.3 additions (native)**: `kernel/service/src/inc/fun/joyride/skydive/PipExpandedActivity.kt` (320dp bottom-center focusable PiP typing window, `@style/PipExpanded`), `kernel/service/src/inc/fun/joyride/agent/MiniBotBridge.kt` (off-main MiniBot / Preview / batch arrow bridge); `app/src/main/java/inc/fun/joyride/art/{ScreenKit,DrawGuideActivity,PreviewActivity,ChatActivity,HistoryActivity,WorkspaceActivity}.kt` (locked design system + 5 new screens). `AndroidManifest.xml` declares `PipExpandedActivity` and the 5 art Activities (no `SteerActivity`).

## 5. Provider Pool & Routing (exact behaviour)

`LlmProvider.kt` enum (11 entries): `CHATGPT` (Wire.SKYDIVE), `ANTHROPIC`, `GEMINI`, `OPENROUTER`, `OPENAI`, `GROQ`, `XAI`, `MISTRAL`, `DEEPSEEK`, `CUSTOM` (arbitrary OpenAI-compatible base URL), `ON_PHONE` (LiteRT Gemma).
- `Wire`: `SKYDIVE, OPENAI, ANTHROPIC, GEMINI, ON_PHONE`
- `LlmConfig(provider, baseUrl, model, key, vision = true, speak = true)`
- `LlmSettings` (`SharedPreferences("llm")`, AndroidKeyStore AES-GCM alias `joyride.llm`): keys `provider`, `model.<id>`, `vision.<id>`, `speak`, `auto_switch`, `url` (single CUSTOM endpoint), `key.<id>` (encrypted), `added.<id>`, `rest.<name>`.
- **Important**: there is only ONE arbitrary custom URL slot (`LlmProvider.CUSTOM`), not a list of user-defined custom providers. Other OpenAI-compatible providers are fixed enum entries. Auto-switch builds an ordered `LlmPlan` from configured providers (`LlmSettings.plan()`), with `Backups.order()` ranking same-provider alternate models; `LlmRouter` caches `Runner`s and rests limited models.
- `Runner` interface (`LlmRouter.kt`): `val vision: Boolean`, `fun complete(system: String, messages: List<Message>): String`, `fun cancel()`; `Message(role: Role, text: String, image: String?)` (base64 JPEG). `openRunner(context, config, patient)` in `AgentPeer.kt:327`.
- Vision detection today: `settings.vision(provider)` user toggle + `LlmClient.Model.vision` from `/models` listing + `AgentLoop.usesGrid(model)` (`gemini`, `gemma`, `qwen-?3` → 0-1000 grid). No Vision/Text-Only capability classifier or parallel text sub-agent routing yet.

## 6. Live Session Pipeline (preserve intact)

- Launch: `MainActivity.startTask(task)` → `requestVoicePermissions()` → `share()` (`MediaProjectionManager.createScreenCaptureIntent`) → `onActivityResult(SCREEN)` → `startForegroundService(SkydiveForeground)` with extras `"projection"` + `"task"` (`""` = voice mode).
- `SkydiveForeground.onStartCommand`: obtains `LlmSettings.plan()`; if `null` → `SkydivePeer` (ChatGPT Skydive WebRTC + `SkydiveVideo.captureSize()`); else → `AgentPeer` (API-key path). Both use foreground service type `mediaProjection|microphone` + `TYPE_ACCESSIBILITY_OVERLAY` annotations captured in the MediaProjection stream.
- `ScreenGrabber` (`AgentPeer`): `MediaProjection.createVirtualDisplay("Joyride", ..., VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ImageReader.surface)`; `shot()` returns base64 JPEG 70% of newest frame.
- `AgentLoop`: `Look(app, width, height, elements, listing, image, handle)` → `ask(messages)` → `ActionParser.parse()` → `AgentPhone.act()` → `AgentPeer.Phone.send(method, params, seen, keyboard)` → `SkydiveForeground.dispatch(...)` (guards `input_window == generation && w != 0`) → `SkydiveGesture.apply()` or `SkydiveEditor.apply()` or `controls.draw()`.
- `SkydiveWindows.target()` enforces safe window filtering (blocks system UI panels, permission prompts, password fields, keyguard). `navigationAllowed()` in same file.
- `SkydiveGesture`: currently `GestureDescription.Builder().addStroke(stroke).build()` — single pointer; supports `click`, `drag` phases `down/move/up`, and one-shot `drag` (`from_x,from_y,to_x,to_y`). Coordinates from capture pixel space are scaled by `screen.width()/width`, `screen.height()/height`.
- `SkydiveOverlays`: `TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN or FLAG_NOT_TOUCHABLE or FLAG_KEEP_SCREEN_ON`; hosts `SkydiveInk` (`draw(params, w, h)`; `{"xy":[x,y,...],"size":...,"color":...,"text":...}`, `clear`), `SkydivePointer`, `SkydiveAnnouncement`. Already visible in screen share.

## 7. Stock Third-Party Promotions (exact removal points)

1. `app/src/main/java/inc/fun/joyride/MainActivity.kt:147` — `browse(Uri.parse("https://discord.gg/qYBbGmwBhr"))` passed as `HomeView`'s `discord` callback.
2. `app/src/main/java/inc/fun/joyride/art/SetupViews.kt:452,515-520` — `HomeView(..., discord: () -> Unit, ...)` renders `"Join our Discord"` with `R.drawable.external` and click listener.
3. `app/src/main/res/values/strings.xml:10` — `home_credit` links `https://x.com/fundotinc`.
4. `R.drawable/external` becomes unused after removal (keep resource to avoid breaking anything else, or remove with `shrinkResources`).

## 8. Injection / Hook Points (zero-conflict)

| New capability | Clean hook point | Existing signature to preserve |
|---|---|---|
| Hot-reload manifest + JS/JSON module install | `MainActivity.show(Page.HOME)` `HomeView` footer / new `Page.SETTINGS`; add `assets/hot_modules/` or app-private files dir; QuickJS already on classpath (`io.github.dokar3:quickjs-kt-android:1.0.3`) | `HomeView(context, start, options, discord, provider, typeTask)` — change constructor only with matching call site |
| Settings menu (⚙️) + Unified TaskLauncher | `MainActivity.Page` enum (line 45), `show()` (line 128), `options()` (line 521), `startTask()` (line 578), `typeTask()` (line 426) | `private fun startTask(task: String)`, `private fun typeTask()`; route both Start & chatbox to one `TaskLauncher` |
| Playbooks / Rulebooks / Failure reflections / Macro crystallization | New `/hot_modules/` JSON + Kotlin `MemoryStore` in `kernel/service/src/inc/fun/joyride/agent/`; inject into `AgentLoop.run()` before prompt build and after `phone.act()` failure/loop detection | `AgentLoop(phone, maxSteps, blockedMs, ask: suspend (List<Message>) -> Reply)`; `AgentPhone.look()/act()/caption()` |
| 10-cursor multi-touch & teleport summoning | `SkydiveForeground.dispatch()` (line 209) add methods (e.g. `multi_touch`, `summon_cursor`), then `SkydiveGesture.apply()` builds `GestureDescription.Builder()` with up to 10 `StrokeDescription`s | `fun dispatch(method: String, p: JSONObject, done: (Boolean) -> Unit)`; `fun apply(method, p, width, height, done)` |
| Capability-aware dual-brain router + parallel coroutines | `LlmRouter` / `AgentPeer.loop` `ask` lambda; add `TextBrainPool` using existing `openRunner()` + `CoroutineScope(Dispatchers.Default)`; no new Gradle dependency | `Runner.complete(system, messages)`, `LlmRouter.complete(system: (LlmConfig) -> String, messages)` |
| Draw-lines annotations + animations + touch shield | `SkydiveOverlays.layer` (`FrameLayout`); add canvas layer + `WindowManager` shield view from `SkydiveWindows` (`TYPE_ACCESSIBILITY_OVERLAY`); PiP text bar as separate small overlay window with `FLAG_NOT_TOUCHABLE` off on PiP only | `SkydiveOverlays.draw(params,width,height)`, `point(x,y,press,travelMs)`, `announce(value)`; `SkydiveWindows.keepEndPill()` pattern |
| Chatbox / Instructions / Personality / Workspace | New `HomeView` or `Page.SETTINGS` Compose-free View classes in `app/src/main/java/inc/fun/joyride/art/`; persist in `SharedPreferences` or JSON files; prepend to `AgentLoop.system()` / `LlmRouter.complete` system callback | `AgentLoop.system(normalized: Boolean)` and `AgentPeer.loop` lambda `AgentLoop.system(AgentLoop.usesGrid(it.model))` |
| Hot-sync without APK rebuild spam | `.github/workflows/build.yml` `on.push.paths-ignore` OR separate `hot-modules` branch; fork under `DOJGAMING7` needed for push | workflow `on: push: branches: [main, master]` |

## 8B. MiniBot Command Routing Table (v1.4.0 — `hot_modules/core/minibot.js`)

**v1.4.0 FIXER / Trust state files (logical DOJ-Workspace paths → `memory.saveFact` keys; script files stay immutable):**
- `hot_modules/core/fixer.js` (`Fixer`): error-trigger only — `trigger`, `log`, `action`, `escalate`, `onFailure`, `onSuccess`, `getTrust`, `setTrust`, `reset`, `list`, `recent`, `clearLog`. Trust state machine `draft → verified → trusted → broken`, 3-strike loop breaker (`agent.stopSession()` + DOJ-AI escalation queue), 100-entry ring buffer (≤15,600 chars).
- `hot_modules/core/script_runner.js` (`JoyScriptRunner`): metadata gate enforcing `{name, version, preconditions, expected_result, on_failure, max_ms, safety}`, trust/precondition checks, `try/catch` + `max_ms` + `no_draw`, FIXER invocation on error/success.
- `workspace/_global/trust.json` → fact `workspace._global.trust.json` (`{scripts:{<name>:{state,successes,failures,consecutive_failures,consecutive_successes,last_success_at,last_failure_at,first_seen_at,preconditions,expected_result}}}`), mirrored compactly in `fixer_trust_state`.
- `workspace/_global/fixer_log.json` → fact `workspace._global.fixer_log.json` (`{entries:[{timestamp,script,error,source,action_taken,trust_before,trust_after}]}`), mirrored in `fixer_decision_log` (last 10); escalation requests in `fixer_escalation_queue` (cap 20) and `fixer_breaker_notice`.

**ChessCoPilot System 2 (v1.3.3.1)**: `hot_modules/scripts/chess_prediction.js` is 100% offline (zero `llm.*`, zero `net.*`) — pure-JS FEN ↔ 8×8, full legal moves, material + piece-square tables, alpha-beta + iterative deepening + move ordering, `solveFromFen(fen, difficulty)` → `{best, backup, threat, eval, ms, offline:true}`, per-app workspace layout `workspace/{package}/chess/board_layout.json`, `square_to_pixel` orientation-flipped 0..1000 arrows, `readBoard(packageName, sampleSquare)` 64-square template matching, `refresh()` live redraw on FEN change (4s live TTL). `hot_modules/scripts/chess_setup.js` (`ChessSetup.setupBoard`) is one-time System 1 vision calibration only, never called during normal play.

**v1.3.3.2 ANR-free main-thread guard**: `ToolsView.quickTest()` and `SkydiveForeground.localCommand()` evaluate QuickJS on Android's main thread, while `AgentBridge.dispatch()` (`AgentBridge.kt:140-148`) posts `overlay.*` to `main` with a 4s `runBlocking` timeout. `ChessCoPilot.demo()`/`renderArrows(specs, false)` therefore perform **zero** blocking `overlay.clear/drawLine/animateRipple/finger` calls (16 × 4s = 64s ANR previously), return honest `drawn:0, draw_errors:3, hint:"ui_thread_blocked"` + `proof:"draw_test"` via one safe `overlay.drawTest()` (9s visible proof; `NativeDiagnostics.onMain` executes inline on main Looper), and persist `planned_arrows` in `chess_last_result` + bounded `last_chess_draw_error` (≤480 chars). `ChessCoPilot.drawDemoArrows()` / `draw()` keep verified `vectorArrow()` success counting (`cursors.js`) on background-thread `js_call`/`refresh()`, with 10s demo / 4s live TTL. `chess fen` also uses `allowOverlay=false`. v0.3.3 shipped `overlay.drawArrows()` batch + background-thread `ToolsView.quickTest()` + inline main-thread `AgentBridge.dispatch()`, so `planned_arrows` from `chess_last_result` are painted via `MiniBotBridge.paintChessDemoArrows()`.

`JoyMiniBot.handle(text)` runs via `SkydiveForeground.localCommand()` / `MiniBotBridge.localReplyAsync()` / `PipExpandedActivity.submit()`. Every row below returns a local string in `<10ms` and **never falls through to `peer.steer()` / LLM**; unmatched text returns `null` → AI pool.

| Command (case-insensitive) | Local handler | Native / offline target |
|---|---|---|
| `show lines` / `show vectors`, `hide lines`, `clear lines` / `clear canvas` | `JoyCursors.showLines`, `clearCanvas` | `overlay.clear` |
| `play easy` / `play normal` / `play pro` | `setMode` | `memory.saveFact('minibot_state', ...)` |
| `stop` / `halt` / `stop script` | `stop` | `JoyCursors.releaseAll`, `clearCanvas` |
| `list tools` / `show tools` | `JoyTools.list()` | `installed_tools` fact |
| `engine status` / `engine probe` | direct | `agent.engineProbe()` (`AgentBridge.kt:40`) |
| `draw test` / `test draw` | direct | `overlay.drawTest()` (`AgentBridge.kt:83`) |
| `test touch` / `test 10-finger` / `multi-touch test` | direct | `agent.touchTest()` → `NativeDiagnostics.testTenFinger()` → `SkydiveGesture.testTenFinger()` (native coordinates, v0.3.3 spread queued) |
| `test 10-finger spread` / `test 10 finger spread` / `spread 10 fingers` / `spread fingers` | `tenFingerSpread()` | `JoyCursors.multiTouch` / `agent.multiTouch`: 2 rows x 5, `x=100/300/500/700/900`, `y=350/650`, distinct `strokeId`, `startTimeMs≈0`, `durationMs=300` |
| `pool demo` / `test pool` | guarded `PoolCoPilot.demo()` | `scripts/pool_aim.js:169`, `JSON.stringify` |
| `chess demo` / `test chess` / `chess` / `chess preview` / `demo chess` (punctuation-tolerant) | `JoyScriptRunner.run('chess_prediction', {}, {mode:'preview'})` → guarded `ChessCoPilot.demo()` — exact Tools Quick Test parity | `scripts/chess_prediction.js` offline minimax + `METADATA` gate, `<160 char` JSON with `offline:true`, `ms`, `drawn:0`, `draw_errors:3`, `hint:"ui_thread_blocked"`, `proof:"draw_test"`; zero blocking overlay calls (no ANR, no LLM fallthrough); Preview PASS → `verified` |
| `chess difficulty` / `chess levels` / `chess modes` | local difficulty help | easy (depth 2), normal (depth 4), pro (depth 6); `play easy|normal|pro` to set |
| `chess fen <FEN>` | `ChessCoPilot.solveFromFen` + `draw` | offline minimax → Green/Yellow/Red arrows from workspace layout |
| `chess layout <package>` | `ChessCoPilot.getBoardLayout` | `workspace/{package}/chess/board_layout.json` fact |
| `chess setup <package>` | one-time setup hint | `scripts/chess_setup.js` → `await ChessSetup.setupBoard("<package>")` (System 1, never during play) |
| `touch shield status` / `touchshield status` | `touchShieldStatus(false)` | `memory.getFact('touch_shield_state','unknown')` (`""` → `"unknown"`) |
| `touch shield` / `touchshield` | `touchShieldStatus(true)` | `overlay.setTouchLock(false)` + fact read |
| `fixer test` | `JoyScriptRunner.run('broken_test', {}, {mode:'preview', synthetic:true})` | synthetic throw → `Fixer.onFailure` → `{caught:true, action:"logged", trust_state, error}` |
| `fixer test 3x` / `fixer test x3` | 3× `broken_test` after `Fixer.reset` | 3-strike breaker → `{breaker_fired:true, session_stopped:true, log_entries:3}` + `fixer_escalation_queue` |
| `fixer log` / `fixer log clear` | `Fixer.recent(5)` / `Fixer.clearLog()` | `workspace/_global/fixer_log.json` (100-entry ring buffer) |
| `trust status <script>` / `trust reset <script>` / `trust list` | `Fixer.getTrust` / `reset` / `list` | `workspace/_global/trust.json`; reset → `draft` |
| `memory.recall("key")` / `memory.recall('key')` / `recall key` | `recallFact(raw)` | `memory.recall(key)` → raw value or `"null"` (`AgentBridge.kt:94`) |
| `custom move ...` / `try ...`, `start` / `switch to` / `launch` / `run` ... | `customMove`, `agent.launch` | `JoyCursors.parallelDrag`, native task launch |

**Native fast-path precedence**: with an active AI session, `SkydiveForeground.localCommand()` (`SkydiveForeground.kt:164-179`) intercepts any text containing `engine status`, `list tools`, `draw test`, `10-finger`, `test touch` or `multi-touch test` before QuickJS. Use the hyphen-free alias `spread 10 fingers` to reach the hot-side spread proof during an active session.

## 9. VERIFY / Decisions (confirmed by user 2026-12-24)

1. **Repo & push rights (DECIDED)**: fork `Manishkumarsingh41/joyride-multi` → `DOJGAMING7/joyride-multi` and push all future changes there.
2. **Working copy (DECIDED)**: `/data/user/0/ai.antigem/files/home/projects/joyride-multi`.
3. **First DO item (DECIDED)**: hot-reload scaffold (`hot_modules/` + in-app Hot-Reload Bar + `build.yml` `paths-ignore`).
4. **Mode**: Phase 0 REA complete; switch out of Plan mode before forking, writing `REPO_MAP.md`/`PROJECT_STATE.md`/`/backups/pre_patch/` into the working repo, or coding.
