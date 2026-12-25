# AGENTS.md — working on Notesis

Notesis is a handwriting note app for Android tablets (first target: Galaxy Tab
S6 Lite, SM-P61x/P62x). Kotlin, Jetpack Compose for the chrome, a custom
`InkCanvasView` (androidx.ink) for the page. One Gradle module: `app`.

## Build and check

- JDK 17, Android SDK platform 36. `./gradlew assembleRelease` builds the APK;
  `./gradlew testDebugUnitTest` runs the JVM unit tests (`app/src/test`).
- There is no emulator or device in CI. Say plainly in notes and replies what
  was checked by a build or test and what was not tried on a device. Never
  quote performance numbers that were not measured.
- With the tablet on USB, measure rather than guess: `./gradlew assembleBench`
  builds `com.notesis.bench`, optimised like a release, debug-signed and
  installed beside the owner's app (their notes are never touched), profileable
  for `simpleperf`. Compile it (`adb shell cmd package compile -m speed-profile
  -f com.notesis.bench`) before timing, and replay the same pen, scroll and
  pinch with `tools/performance-lab/device_replay.py` before and after a change.
- Keep pure logic (layout maths, parsers, policies) in plain functions so it
  can be unit tested; add a test in `app/src/test/java/com/notesis/` for new
  logic of that kind.

## Releasing (every change that ships)

1. Bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`.
2. Write the release notes in Korean in `docs/releases/<versionName>.md`.
   A manual release starts like this:

   ```
   # Notesis 0.88.0 (187)

   <!-- update: manual -->

   > 수동 업데이트입니다. 앱이 먼저 알리지 않으며, **About · Help → Check for updates**에서 설치할 수 있습니다.
   ```

   Then: what changed and why, how it was checked, what was not done, and a
   short list of what to try on the tablet.
3. CI is `.github/workflows/apk.yml`. It runs by hand only
   (workflow_dispatch, input `update`:
   `automatic`/`manual`/`check`). **Every successful `automatic` or `manual`
   run publishes a release** named after `versionName`, so do not run one
   twice for the same version, and bump the version before a build meant to
   ship. `check` builds, runs the unit tests (failing on one) and the
   screenshot tests, and publishes nothing: use it to try a change. An agent working on another
   branch prefix (for example `codex/**`) either adds that prefix to the
   workflow or asks for a manual run.
4. Push to `main` only after the build on the work branch passed.
   When to release (the owner's rule, changed 2026-11-13): every change is
   released as soon as it passes, new features included, without asking;
   a change is held back only when the owner says not to release it.
5. Who gets a release: a `manual` release (or a GitHub pre-release) reaches
   only copies with the developer code entered in About · Help (beta
   testers); everyone else is offered `automatic` releases only. The code
   itself is never written in the repository - only its SHA-256, in
   `AppUpdate.kt`.
6. Version numbers (the owner's plan): **0.100.0 is kept for the release the
   owner calls complete ("완벽하다")**, and nothing reaches it before. Until
   then a release with new features raises the minor while it is below 0.99
   (0.95.0, 0.96.0 …), a release of fixes only raises the patch (0.95.1); from
   0.99 on, every release raises the patch (0.99.1, 0.99.2 …). `versionCode`
   is always +1.
7. The account's Actions artifact storage has filled before. Artifacts are
   kept 3 days and a failed upload does not stop the release; the release
   carries the APK.

## Secrets and signing

- The release key and its password are **never** in this repository. The
  workflow signs with GitHub secrets (`NOTESIS_KEYSTORE_BASE64` and its
  `_2`..`_5` parts, the passwords, `RELEASES_TOKEN`). See `docs/signing.md`
  and `docs/private-repo-releases.md`. Do not print, log or copy them.
- Do not add API keys, tokens or personal data to code, notes or tests.

## Text and translation

- Every string the app shows is written in English in the code and shown
  through the `Text` wrapper in `Korean.kt` (L10n). Korean comes from
  `app/src/main/assets/i18n/ko.tsv`: one line per string,
  `English<TAB>Korean`. `{0}`, `{1}` stand for numbers or names filled in
  at run time (`Page {0}` → `{0}쪽`). Add a line for every new string; an
  English key must appear only once.
- Release notes and replies to the owner are in Korean; code, comments and
  commit messages are in English.

## Code conventions

- Comments say why, in plain sentences; keep the existing tone.
- The pen path is latency-critical: no allocation, Compose state writes or
  file work per pen event. Background work gives way while the pen is down
  (`InteractionGovernor`, `penWorking`).
- Chrome's looks are chosen in Appearance (`AppSkin`, `LocalSkin`): Material,
  Glassmorphism, iOS and the flat ones (Paper, Folio, Slate, Linen, Noir). iOS is
  `Skin.LIQUID_GLASS` in code and in saved settings. The two other glass recipes,
  Mornye's and Notesis's own Liquid glass, were removed at the owner's request:
  do not bring them back. All
  chrome goes through `SkinSurface` / `skinMaterial`, so a look lands everywhere;
  the glass looks through what the note and library screens record
  (`recordBackdrop`, `captureLiquidGlassBackdrop`), never through the chrome. The
  iOS lens needs the Backdrop library, whose classes are Java 21: JVM
  tests that load it run on Java 21 (CI's screenshot step). The pouring popup
  animation stays in `archive/popup-pour`.
  New things that appear grow out of what made them (`PopupGrowth`,
  `revealOutOf`).
- Every control answers the pen and the finger the same way: `contactMotion`
  (`ContactMotion.kt`) lifts it a few dp under a hovering pen and gives under a
  press. It draws only, so hit areas stay put, and is off with animations off or
  high contrast. There is no grey wash on hover or press; use this instead.
- Parts drawn anew (the library, the functions menu) are `DesignVariant.FRESH` and
  the default; the older layouts stay choosable in Appearance → Layouts.
- Before changing the note screen's toolbar, glass or spacing, read
  `docs/design-writing-screen.md`. `docs/design-layout-map.md` names every part
  of the interface by where it is on screen.
- Pages, layers, the agent, the web and settings are tabs of one side panel
  (`SidePanel.kt`): one width, one row of tabs, changed in place. Something new
  for the side is a tab there, not a panel of its own.
- Icons are static Material Symbols by default, with Reicons
  available as a saved choice. Keep the animated glyph player removed; motion
  belongs to controls, selection and navigation instead.
- Removed features stay removed: no ruler/set square/protractor, laser
  pointer or Claude handwriting reading. Do not bring their code or strings
  back. The old agent runtime stays out as well; at the owner's request its
  place is taken by the note commands (`NoteCommands.kt`, Todo.md section 5):
  an agent or terminal changes notes only through them, deletes only to the
  trash, and every change can be undone. A note open on screen is changed
  only through its screen (`LiveNotes` in `OpenNotes.kt`, at the owner's
  request 2026-11-14): the screen writes what it shows and holds still, the
  change is made, and it reads the note again in place; the note's own
  screen, each part of a split and the pop-up panel all do this, and a read
  of a note on screen first has its screen write what is new. A note on
  screen is never put in the trash.
- The agent connection (Todo.md C3) is off until the owner turns it on, listens on
  127.0.0.1 (private networks only when the owner switches that on too), and
  answers nothing without its token: the token is made on the device, shown only
  on the owner's screen, kept out of backups, and never logged, printed or
  written in the repository. An agent's changes go through `AgentGateway`: asked
  about first or made at once as the owner chose, on a note on screen only
  through `LiveNotes`, always undoable. A command added to `NoteCommands` must also be
  described in `describeCommand` (a test fails otherwise), or it would run
  without asking; only reading goes in `READ_COMMANDS`, and anything that
  puts a note's content outside the app (`export --to shared`) is a change.
  The sidebar's requests show their progress through `/events` on the same server, with the same token: it only shows text in the sidebar and changes nothing. Answers stay small: a read that can be long takes `--max-chars` and says
  `truncated` with the `next` command, and the guide (`AGENT_GUIDE`) names
  only commands that exist (a test checks). Do not add a way around any of this.
- Large files: `MainActivity.kt` (screens) and `InkCanvasView.kt` (canvas).
  Search before adding; most features already have a home.
- Commit messages: a short summary line, then what and why. No model names
  or identifiers in code, commits or notes.

## Layout of the code (main pieces)

| Area | Files |
|---|---|
| Library (home) | `HomeScreen.kt` (`HomeScreen`, `NoteCard`), `HomeBoard.kt` (continue writing), `HomeLibrary.kt` |
| Note screen, toolbar | `MainActivity.kt` (`NoteScreen`, `Toolbar`), `FloatingToolbar.kt`, `ToolbarCustomize.kt` |
| Canvas and ink | `InkCanvasView.kt`, `CompatWetInkView.kt` (S6 Lite wet ink), `PencilBrushes.kt` |
| Storage | `Document.kt` (`NoteStore`, pages, save/load, whiteboard `board.bin`) |
| Text boxes, tables | `TextBox.kt`, `MarkdownSpans.kt`, `TableBox.kt`, `InlineText.kt` |
| Markdown notes, vault | `MarkdownNoteScreen.kt`, `MarkdownBlockEditor.kt` (Live blocks), `MarkdownLive.kt` (pure: blocks, inline rules, tables, slash menu, undo), `MarkdownReadView.kt` + `assets/viewer/md-read.*` (reading), `MarkdownText.kt`, `MarkdownVault*.kt` |
| Settings | `SettingsSidebar.kt`, `ToolSettingsDialog.kt`, `PenPreset.kt` (`PenStore`) |
| Diagnostics | `Diagnostics.kt`, `LatencyStats.kt`, `JankWatch.kt` (dropped frames → light mode), `MemoryTrim.kt` |
| Side panel and its tabs | `SidePanel.kt` (tabs, one at a time, width), `SettingsSidebar.kt` (`SettingsSidebarFrame`), `PageSidebar.kt`, `WebPanel.kt` |
| Folders, smart folders, templates | `FolderPaths.kt` (paths `School/Maths`), `SmartFolders.kt`, `PaperPicker.kt` |
| Note commands (`notesis ...`), terminal | `NoteCommands.kt` (pure: words, paths, undo), `NoteCommandStore.kt` (on disk), `Terminal.kt` (pure: completion, history, printing), `TerminalPanel.kt` (`TerminalHost`, `TerminalSession`) |
| Agent sidebar | `AgentChat.kt` (requests to Termux by its RUN_COMMAND, the `ask` helper, answers), `AgentSidebar.kt` (the side sheet, opening Termux beside or in a window) |
| Agent connection (MCP) | `AgentGuide.kt` (the guide and MCP prompts every agent gets), `McpProtocol.kt` (pure JSON-RPC, pictures, prompts), `AgentServer.kt` (HTTP and its checks), `AgentGateway.kt` (ask or make at once), `ChangeCards.kt` (what a command says it does, the log, the questions waiting), `AgentConnection.kt` (settings, `AgentRuntime`, `AgentService`), `AgentPanel.kt` (setup panel, approval card), `OpenNotes.kt` (notes on screen, `SharedNotes`) |
| Backup, widget, updates | `AutoBackup.kt` (off by default), `NotesWidget.kt`, `AppUpdate.kt` (beta code) |
| Look, popups | `Skin.kt`, `SkinKind.kt` (`Skin`, `AppSkin`), `SkinSettings.kt` (the corner's saved key still says `spotiglass…`), `LiquidGlass*.kt`, `LiquidStyles.kt`, `IosPalette.kt`, `Frost.kt`, `PopupGrowth.kt`, `PopupReveal.kt`, `AppDialog.kt`, `AppMenu.kt` |
| Roadmap, archive | `Todo.md` (work in order), `archive/` (glass looks, not built) |

## Stable release and native checks

This branch builds the original **Notesis** (`com.notesis`), promoted from the
validated Lab work at the owner's request. Keep its existing data directory,
widget actions, signing lineage and ordinary update channel. Lab stays in the
separate `com.notesis.lab` installation and its preview tags must remain excluded
from the normal feed. The source repository was made public by the owner on
2026-11-14 (Actions minutes for a private one ran out); releases still go to
`Notesis-releases` as well. Nothing secret goes in it: the signing key and its
password, tokens and the developer code live only in GitHub secrets or on the
device. The key in old history (before 0.83.0) was retired then.

Run `bash tools/performance-lab/check-native.sh` before
`./gradlew testDebugUnitTest -Pnotesis.hostNativeDir="$PWD/build/host-native"`.
The script checks the same C++ kernel with address/undefined sanitizers and
compiles a JNI bridge for tests. Host benchmark results are not device results.
The own-buffer display remains experimental and disabled by default.

Dispatch `apk.yml` with `update=automatic` once per new stable version to build,
test, sign and publish a non-prerelease to the ordinary update feed. There is no
push trigger: fast-forwarding the tested release commit to main does not produce
a second release. Lab source branches keep their own Lab workflow.
