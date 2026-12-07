# ShenzhenPDF (mobile) architecture

Kotlin, Jetpack Compose, Material 3, coroutines + Flow, no DI framework. Gradle with Kotlin DSL and a version catalog
(`gradle/libs.versions.toml`); configuration cache and build cache are on. ABI arm64-v8a only.

## Modules

| Module | Package | Workstream | What lives there |
|---|---|---|---|
| `:core` | `…shenzhenpdf.core` | lead | The contracts below. Exposes Compose, Material 3 (extended icons), coroutines, DataStore and core-ktx to every module (`api`). |
| `:app` | `…shenzhenpdf` | shell | `ShenzhenPdfApp`, `MainActivity`, theme, intents (open with, share to, links), `DocFiles` and `Workspace` implementations, home (recents, on this device), tabs, split, left pane / panel sheet, toolbar, search bar UI, selection menu host, Documents panel, settings, first run, updater UI. Renders what features register; never names a feature in code. |
| `:pdf` | `…shenzhenpdf.pdf` | pdf | MuPDF (`fitz`) viewer for PDF and images: rendering, zoom, tiles, links, selection, search, Outline and Pages panels, night mode. Public API in `PdfApi.kt`: `PdfSession` (the MuPDF document, on its own thread), `PdfSessions`, page overlays. |
| `:markdown` | `…shenzhenpdf.markdown` | markdown | WebView viewer for Markdown, text and code: rendering (bundled markdown-it, highlight.js, KaTeX, Mermaid), outline, search, selection with anchors, comment highlights, reload on change. |
| `:annotate` | `…shenzhenpdf.annotate` | annotate | Annotate mode (pen, highlighter, eraser, shapes, text; stylus, palm rejection, Boox raw drawing) and Fill & Sign mode (form fields, typed text, signatures, final copy), saved as PDF annotations/fields through `PdfSession`. |
| `:review` | `…shenzhenpdf.review` | review | `ReviewService`: comments (PDF annotations; Markdown `<name> - comments.md`, desktop formats), comment sheet, Comments panel, PDF comment pins (page overlay), versions (new, list, compare), Versions panel. |
| `:friends` | `…shenzhenpdf.friends` | friends | Embedded Shenzhen Friends (vendored core + Kotlin half), Friends panel, Send to a friend, received documents. |
| `:agents` | `…shenzhenpdf.agents` | agents | MCP server, approvals, grants, relay client, on-device service, AI access settings (from SZ Files' `:agents`). |
| `:updates` | `com.intuition.updates` | — | The SZ updater, byte-identical to SZ Cast's. Never edit: `release.sh` checks its fingerprint against `updater-tested.sha256`. |

`:annotate`, `:review` and `:agents` depend on `:pdf` (for `PdfSession` and page overlays); every feature module
depends on `:core`; `:app` depends on all. A library only one module needs goes in that module's `build.gradle.kts`
with full coordinates.

## Contracts (`core/src/main/java/com/intuition/shenzhenpdf/core/`)

- `doc/Docs.kt`: `DocKind`, `DocRef` (uri, name, kind, real path when reachable), `OpenDoc` (one per tab: id, ref,
  the local `file` viewers read, `mode`, `revision`, `dirty`), `RecentDoc`, and `DocFiles` (resolve a URI, local
  file or working copy, write back with `commit`, `besideDir` for comments files and versions).
- `doc/Workspace.kt`: tabs, active/secondary pane, recents, `open(uri, target, newTab, inOtherPane, background)`,
  `focus`, `close`, `viewer(doc)`, `split`. Everything that opens documents (UI, Friends, agents) goes through it.
- `viewer/DocViewer.kt`: `DocViewerFactory` (by kind) and `DocViewer`: `Content`, `state`, `position`, `outline`,
  `goTo(DocTarget)`, `search` (a Flow of growing results), `showSearchResult`, `selection`, `pageCount`, `text`,
  `renderPage`, `close`. `DocTarget`: Page, Heading, Line, Quote, Resume.
- `review/Review.kt`: `ReviewService` (comments, compose sheet, versions) and its models. `AppGraph.review` is null
  until `:review` sets it.
- `feature/Feature.kt`: `Feature` and what it can contribute: `viewers`, `homeSections`, `sidePanels`,
  `docActions`, `docModes` (Annotate, Fill & Sign: toggle + tool bar), `selectionActions`, `settingsPages`,
  `services`, `screens`, `overlays`; `Navigator` (via `LocalNavigator`).
- `settings/SettingsStore.kt`: typed `Setting<T>` over one DataStore; module settings prefixed (`"annotate.color"`);
  `CoreSettings` (authorName, theme, einkMode, drawWithFinger). Secrets never go here.
- `AppGraph.kt`: `context`, `scope`, `features`, `settings`, `docFiles`, `workspace`, `review`.

`:pdf`'s `PdfApi.kt` is shared the same way: `PdfSession.use { document -> }` (every MuPDF call, on the document's
own thread), `usePdf`, `pageSize`, `invalidate(page)` (viewer redraws), `save()` (incremental save + write back),
`reload()`; `PdfSessions.of(doc)`; `PageOverlay` / `PageOverlayScope` / `PdfOverlays.register` for drawing over
pages. An overlay consumes the pointer changes it handles; the viewer's gestures ignore consumed changes.

## How a feature registers

1. An `object XFeature : Feature` in the module, with `id` = the module name.
2. In the module's `src/main/AndroidManifest.xml`:
   `<application><meta-data android:name="com.intuition.shenzhenpdf.x.XFeature" android:value="shenzhenpdf.feature"/></application>`
3. At start-up `ShenzhenPdfApp` sets `AppGraph.docFiles`/`workspace`, then `AppGraph.loadFeatures()` creates every
   feature in the merged manifest and runs its `onStart(app)` on the main thread (keep it short). Contributions are
   read when the shell draws; `services()` start after the first frame.

R8 keeps every `Feature` implementation (`core/consumer-rules.pro`) and MuPDF's classes (`app/proguard-rules.pro`).

## Build and install

`./gradlew` finds the JDK (`/opt/homebrew/opt/openjdk@17`) and the SDK (`~/Library/Android/sdk`) on its own on this
Mac; elsewhere set `JAVA_HOME` and `ANDROID_HOME`.

```sh
./gradlew :app:assembleDebug -PidSuffix=<name>     # com.intuition.shenzhenpdf.<name>, label "ShenzhenPDF <name>"
adb=~/Library/Android/sdk/platform-tools/adb
$adb -s emulator-5620 install -r app/build/outputs/apk/debug/app-debug.apk
$adb -s emulator-5620 shell am start -n com.intuition.shenzhenpdf.<name>/com.intuition.shenzhenpdf.MainActivity
# open a document in it:
$adb -s emulator-5620 push sample.pdf /sdcard/Download/
$adb -s emulator-5620 shell appops set --uid com.intuition.shenzhenpdf.<name> MANAGE_EXTERNAL_STORAGE allow
$adb -s emulator-5620 shell am start -a android.intent.action.VIEW -d file:///sdcard/Download/sample.pdf \
    -t application/pdf -n com.intuition.shenzhenpdf.<name>/com.intuition.shenzhenpdf.MainActivity
```

Without `-PidSuffix` the package is `com.intuition.shenzhenpdf`, label "ShenzhenPDF". Debug and release are both
signed with `~/.android/debug.keystore`. Suffixed builds skip the daily update check.

Release: `./release.sh <version>` (dry run) builds `dist/<version>/ShenzhenPDF.apk` + `SHA256SUMS.txt` from the
release variant after checking `release-notes/<version>.md`, the updater fingerprint and the signing certificate;
`--publish` also commits, pushes and creates GitHub release `v<version>` on `casimir-engineering/shenzhenpdf-mobile`.
The version lives in `gradle.properties` (`szpdfVersionName`, `szpdfVersionCode`).
