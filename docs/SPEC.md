# ShenzhenPDF (mobile): specification

Owner's request (2026-12-08, Raph): ShenzhenPDF for Android phones and tablets, built the same way as SZ Files
mobile (spec first, parallel agents on one module each, UX research early and a design pass at the end, reuse of the
SZ apps' pieces), published in public under casimir-engineering, sent to Raph through SZ Friends.

The desktop app (`/Users/raph/Projects/shenzhen-apps/apps/pdf`, README there) is the reference for what ShenzhenPDF
is: a fast reader for PDF and Markdown with comments, versions, Annotate (Paint tools, Fill & Sign), search, tabs,
an assistant, the `szpdf` agent interface and Shenzhen Friends. The mobile app keeps the desktop's file formats so a
document moved between Mac and phone keeps its comments, versions and annotations.

## Identity

| | |
|---|---|
| App name | **ShenzhenPDF** |
| Package | `com.intuition.shenzhenpdf` (test builds add a suffix, see § Build). No clash: Shenzhen 3D's Android ids are `com.shenzhen3d.*`; the Mac app's bundle id lives in another namespace |
| Repo | `casimir-engineering/shenzhenpdf-mobile`, **public**, GPL-3.0-or-later; it links MuPDF (AGPL-3.0), so the APK as a whole is conveyed under the AGPL's terms (README says so) |
| Local checkout | `/Users/raph/Projects/shenzhenpdf-mobile` |
| Min / target SDK | minSdk 29 (Android 10), targetSdk 35; ABI arm64-v8a only |
| Signing | `~/.android/debug.keystore` (pass `android`), the key SZ Cast, SZ Tunnel and SZ Files use, so the updater installs over |
| Release asset | `ShenzhenPDF.apk` + `SHA256SUMS.txt` on GitHub release `v<version>`; first release `0.1` |
| Devices | Phones and tablets, incl. Raph's POCO F7 (Android 15) and a Boox Note Air 4C (e-ink, Android 13, stylus) |

No company names anywhere in this repo or its history. User-facing text: written for the reader and their
question at that spot, never about the mechanism; if nothing needs saying, say nothing.

## Tech

- Kotlin, Jetpack Compose, Material 3, Gradle (Kotlin DSL), version catalog, coroutines + Flow, no DI framework
  (`AppGraph` holds the singletons). One Gradle module per workstream (§ Modules).
- **PDF engine: MuPDF** (`com.artifex.mupdf:fitz`, Artifex's Android AAR, the engine the desktop uses): rendering,
  text extraction and search, links, outline, annotations (ink, highlight, text notes, replies, review state),
  form fields (widgets) and signatures, incremental save. Images (PNG, JPEG, WebP…) open through MuPDF too.
- **Markdown**: rendered in a WebView with bundled assets (markdown-it + plugins for tables, task lists, footnotes;
  highlight.js; KaTeX; Mermaid), as on the desktop: diagrams, maths, tables, highlighted code. Plain text and code
  files open in the same viewer (monospace, adjustable size).
- Reuse mature libraries; write our own only where none fits. Read MuPDF's own Android viewer
  (`mupdf-android-viewer`, AGPL) for how to use the API.

## Opening documents

- **Open with / Share to** from any app (VIEW and SEND intents for PDF, Markdown, text; `content:` and `file:`), the
  system file picker (Open…), recent documents, links `szpdf://open?url=<address>` (downloads, then opens) with
  `page=`, `heading=`.
- **All files access** is offered on first run, with "Not now": with it, documents open in place by their real
  path, and comments files and versions sit beside them exactly as on the desktop; without it, a `content:`
  document is read from a working copy, changes are written back through the URI when it allows writing (else
  **Save a copy**), and its comments file and versions live in the app's storage.
- **Home** (no document open): Recent documents (big first-page thumbnails, name, folder, when, progress), then
  **On this device**: every PDF and Markdown file found through MediaStore (fast), with Downloads and WeChat files
  first, filter chips (PDF, Markdown, Downloads, WeChat…) and a search field that filters by name as you type.
- Picks up where you left off: tabs, split, pages and zoom come back when the app reopens. Never asks to save:
  changes are written as they are made.

## Reading

- **PDF**: continuous vertical scroll by default (setting: page by page, horizontal swipe — the default on e-ink),
  smooth pinch zoom (25 %–800 %) and double-tap zoom, fit width on open, fling. A low-resolution page picture shows
  at once, sharp tiles at the current zoom follow; never a blank page while scrolling. Night mode (inverted pages).
  Links work (internal and web). Page number pill and a fast-scroll thumb with the page number.
- **Text selection** by long press, with handles; the menu by the selection has Copy, Share, Search, plus what
  features add (Comment, Highlight).
- **Outline** (chapters / headings) and **Pages** (thumbnail grid) panels.
- **Markdown**: one flowing page per document, width-limited for reading, light and dark, follows the file when it
  changes on disk; Outline from its headings; font size setting. Paper-size pages are a later step.
- **Search in document**: typing in the search bar searches as you type; results grouped by chapter, every match
  highlighted on the page, the current one stronger, next/previous, a count; 2,000-page documents show first
  matches at once. **Search everywhere** (the home search field): document names, then the text of open and recent
  documents.
- **Password-protected PDFs** ask for the password in the page.

## Tabs and split

- Tabs on phones and tablets: a strip (swipe between, long-press to close, move to the other pane), each tab with
  the document's name; opening an already-open document focuses its tab.
- **Split**: two documents (or two places in one document) at once. Side by side when the window is wider than tall
  (tablets, phones in landscape, foldables), one above the other when taller than wide; the direction follows
  rotation live; a draggable divider. "Open in other pane" from a tab, the recents list or a link.

## Tablet layout

At ≥ 600 dp wide a **left pane** is always shown (collapsible): its tabs are the side panels features contribute
(Documents/Recent, Outline, Pages, Comments, Versions, Friends), the document fills the rest. On phones the same
panels open as a bottom sheet from the toolbar. Keyboard shortcuts with a keyboard: Ctrl+F search, Ctrl+T open,
Ctrl+W close tab, Ctrl+Tab next tab, Ctrl+= / Ctrl+- zoom, PgUp/PgDn, arrows, Esc.

## Annotate (pen and stylus)

- **Annotate** mode (toolbar toggle) shows a tool bar: pen, highlighter, eraser (whole stroke), shapes (line, arrow,
  rectangle, ellipse), text box, colours and widths, undo/redo. Stylus draws; a finger scrolls and zooms (setting:
  draw with finger too). Palm rejection while the stylus is near. Pressure changes width. The stylus button / eraser
  end erases.
- What is drawn is saved into the PDF as standard annotations (ink, square, circle, line, free text), so every PDF
  reader, the desktop included, shows it. Saved as you go (incremental save), undo works across the session.
- **Boox e-ink**: on Onyx devices use the Onyx pen SDK (`com.onyx.android.sdk:onyxsdk-pen`, raw drawing) for
  low-latency ink, falling back to the normal path elsewhere; e-ink mode (detected on first run, a setting) turns
  off animations and uses solid, high-contrast colours.
- A Markdown document is annotated by first saving it as a PDF beside it (as on the desktop): later step.

## Fill & Sign

- A PDF with a form opens with **Fill & Sign** ready: tap a field to type, tick boxes, pick choices, Next/Previous
  field above the keyboard. Values are saved into the form.
- On any PDF: tap to place typed text (snaps to the line it is on), a check mark, the date.
- **Signature and initials**: draw them (stylus or finger) or take them from a photo; kept on the device only;
  placed by tapping, resized and moved by dragging.
- **Save final copy**: a flattened copy to send ("<name> (signed).pdf"), offered in the share sheet.

## Comments and versions (same formats as the desktop)

- **Comments**: select words → Comment; a sheet to type it. PDF comments are annotations in the PDF (highlight with a
  note, replies as /IRT, resolved as the Acrobat review state), so desktop and phone see the same comments.
  Markdown comments live in `<name> - comments.md` beside the document, in the desktop's exact format (comment
  blocks between `---`, `**Line N** · heading path`, quote with the commented words in bold, byline with the exact
  time in an HTML comment, replies as list items, `· Resolved`, `## Unplaced`). Read the desktop's
  `apps/pdf/portable/mac/SPDFMacMarkdownComments.mm` and `SPDFMacAgentComments.*` for the format and the ids.
- The **Comments** panel lists them in document order with author, time, quote and replies; tap goes to the passage
  and highlights it; Reply, Resolve/Reopen, Delete; a filter for open/all. Comments are marked on the page (pins on
  PDFs, highlighted words on Markdown).
- Comments are signed with the name in Settings (asked once, the first time the person comments; default: the
  device's name).
- **Versions** (desktop's scheme): **New version** freezes the current file as `<name> v1.<ext>` beside it, with its
  comments (`<name> v1 - comments.md`), and carries the open comments to the current file. The **Versions** panel
  lists them (number, date, comment count); tap opens one; **Compare** shows the two texts' differences (changed
  lines highlighted, side by side on wide windows, one under the other otherwise).

## Shenzhen Friends

- Friends runs inside the app (embedded Rust core, `app.shenzhen.friends.embed.SZFriends`, the way SZ Files does it:
  `apps/pdf/portable/friends/docs/android-embedding.md` in the monorepo, branch `friends/szfiles-android`).
- **Send to a friend** (or to one's own devices) from the toolbar of the open document, from a recent document's
  menu, and from Android's share sheet ("Send to a friend").
- **Friends panel**: friends and conversations, messages, files received; a received PDF or Markdown opens in a tab
  with one tap. How this app's Friends identity relates to the other SZ apps on the same phone: do what SZ Files does.
- Notification taps (`shenzhenpdf://friends/…`) open the conversation.

## AI agents (MCP), approved by the person

- The app is an MCP server so AI agents can work with the documents the person has open or chooses, the way
  `szpdf` does on the Mac. Tools: `state` (open tabs, pages, split), `open` (path or URL, page/heading/quote,
  in background or front), `close`, `goto`, `text` (page or whole document, size-capped), `search`, `screenshot`
  (a page as PNG), `headings`, `comments` / `comment_add` / `comment_reply` / `comment_resolve`, `version_new` /
  `version_list` / `version_compare`, `annotate` (ink, shapes, text boxes, highlights as page-coordinate operations),
  `fill` (list and set form fields), `recent`, `send_to_friend`.
- **Every agent must be approved on the device**, exactly as SZ Files does it: same approval sheet, grants, scopes
  (read only / read and change), activity log and revoke under Settings › AI access, same four ways in (USB
  debugging with `tools/szpdf-mcp`, same Wi-Fi with a pairing code, remote connectors for Claude/ChatGPT through the
  relay at `https://files-ai.meerkat.orgabots.com`, apps on the same device). Copy SZ Files' `:agents` module
  (branch `agents` of `/Users/raph/Projects/sz-files-mobile`, and its `docs/AI-ACCESS.md`) and change only the tools
  and the words. The relay is shared: connectors of different apps must not mix (check how the relay keys devices;
  extend it only if needed, and then on SZ Files' `relay` branch's terms).

## Updates and release

`com.intuition.updates` byte-identical to SZ Cast's (`:updates`), checked by `release.sh` against
`updater-tested.sha256`; notification when a release is out, Settings › Check for updates. `release.sh <version>
[--publish]` as SZ Files': release notes in `release-notes/<version>.md` (highlights, `---`, details), APK
`ShenzhenPDF.apk`. README with the big green "Download for Android" button
(`releases/latest/download/ShenzhenPDF.apk`) and phone + tablet screenshots from the emulators.

## Settings

Your name (comments, signatures), Appearance (system/light/dark, e-ink mode), Reading (scroll direction, page by
page, keep screen on), Annotate (draw with finger, stylus button), Documents (All files access), AI access, Friends,
Check for updates, About (version, licences incl. MuPDF).

## Design

Speed first, then a design pass: a UX agent researches the best mobile PDF, reading and annotation apps (e.g.
Acrobat, Xodo, PDF Expert, Drawboard, GoodNotes, Notability, Apple Books/Preview, Moon+ Reader, Boox NeoReader) and
writes `docs/DESIGN.md` (tokens, phone/tablet/split layouts, toolbar and tool bar, panels, selection menu, comment
sheet, motion, e-ink) with rendered mockups in `docs/design/`; the final pass applies it. Same family as SZ Files
(`/Users/raph/Projects/sz-files-mobile/docs/DESIGN.md`) and the desktop ShenzhenPDF. Light and dark.

## Performance targets

Cold start to the home screen < 400 ms; a 500-page PDF shows its first page < 300 ms; scrolling 60/120 fps without
blank pages; search shows first matches < 200 ms; pen latency as low as the platform allows (Boox raw drawing).

## Build and test rules (all agents)

- `./gradlew :app:assembleDebug -PidSuffix=<name>` builds package `com.intuition.shenzhenpdf.<name>`, label
  "ShenzhenPDF <name>", so agents install side by side.
- Our emulators, started by the lead, never killed by agents: phone `emulator-5620` (AVD `szpdf_phone`, 1080×2400),
  tablet `emulator-5622` (AVD `szpdf_tablet`, 2560×1600, keyboard). Never use any other adb device: `emulator-5600`,
  `5602`, `5610` belong to SZ Files' agents; Raph's phone is off limits. The Boox `3c497e37` may be used for e-ink and
  stylus checks under the device lock (see `AGENTS.md`).
- Never `gradlew installDebug` (it installs on every device); install with `adb -s emulator-56xx install -r`.
- No unit tests, suites or rigs: check each feature once by driving the real app (adb input, uiautomator dump,
  screenshots you look at), short checks (10–15 s), no sound.
- Sample documents for checks: made-up ones only (generate them; never Raph's real documents).
