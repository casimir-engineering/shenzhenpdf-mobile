# ShenzhenPDF for Android

ShenzhenPDF reads, marks up and reviews PDF and Markdown documents on Android phones and tablets. Comments, versions
and drawings stay in the same files as ShenzhenPDF on the Mac, so a document moved between the two keeps them.

<a href="https://github.com/casimir-engineering/shenzhenpdf-mobile/releases/latest/download/ShenzhenPDF.apk"><img src="https://img.shields.io/badge/Download%20for-Android-2ea44f?style=for-the-badge&logo=android&logoColor=white" alt="Download for Android" height="46"></a>

Android 10 or later, phones and tablets

<p>
  <img src="docs/screenshots/phone-home.png" alt="Home: recent documents and every PDF and Markdown file on the phone" width="220">
  <img src="docs/screenshots/phone-reading.png" alt="Reading a PDF with a comment and a drawing" width="220">
  <img src="docs/screenshots/phone-annotate.png" alt="Drawing on a PDF with the pen" width="220">
  <img src="docs/screenshots/phone-dark.png" alt="A Markdown document in dark mode" width="220">
</p>
<p>
  <img src="docs/screenshots/tablet-split.png" alt="Tablet: two documents side by side, with the comments list" width="452">
  <img src="docs/screenshots/tablet-markdown.png" alt="Tablet: Markdown with maths and a diagram" width="452">
</p>

## What it does

- **Open anything.** PDFs, Markdown, text and code files, and pictures, from any app's Open with or Share, from the
  file picker, or from the home screen, which lists every PDF and Markdown file on the device (Downloads and WeChat
  files first) with a search as you type.
- **Read.** Smooth scrolling and pinch zoom, outline, page thumbnails, links, search with every match listed, night
  mode, and page by page reading. Markdown shows tables, maths, diagrams and highlighted code.
- **Tabs and split.** Several documents open at once as tabs; on a tablet, two side by side. Tabs, pages and zoom
  come back where you left them.
- **Comments.** Select words and comment, reply, resolve. Comments on a PDF are saved inside it; comments on a
  Markdown file go in a `<name> - comments.md` file beside it, as on the Mac.
- **Versions.** Save a version before changing a document, see the list and compare two versions.
- **Annotate.** Pen, highlighter, eraser, shapes and text, made for a stylus (your palm is ignored), with a finger
  too if you turn it on. Boox tablets draw with their own fast pen.
- **Fill & Sign.** Fill in form fields, draw your signature once and place it, then save a final copy beside the
  original.
- **Shenzhen Friends.** Send a document to a friend or to your other devices, and open the ones you receive.
- **AI access.** Let an AI app (Claude, ChatGPT, or one on your computer) read your open documents, comment on them
  or fill them in. Each app has to be approved on the phone first, and you can take its access back at any time in
  Settings › AI access.

Nothing to save: every change is written to the document as you make it.

## Install

Open this page on your phone or tablet, tap the button above and open `ShenzhenPDF.apk`. The first time, Android asks
you to allow installs from your browser. After that the app keeps itself up to date (see [Updates](#updates)).

On first start ShenzhenPDF offers **All files access**. With it, documents open where they are and their comments
and versions sit beside them, as on the Mac. Without it, everything still works, and comments and versions are kept
inside the app.

## Building

With JDK 17 and the Android SDK (platform 36):

```bash
./gradlew :app:assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. `docs/ARCHITECTURE.md` explains the modules and how to install test
builds side by side.

## Updates

The app checks this repository's GitHub releases once a day and shows a notification when there is a newer version,
with what's new, **Update** and **Skip this version**. **Check for updates** in Settings checks now. Each download is
checked against the release's `SHA256SUMS.txt` and against the installed app's signature before Android's installer
asks to confirm.

To release: write `release-notes/<version>.md` (a few `- ` highlight bullets, a line with only `---`, then the
details), run `./release.sh <version>` to build and check, then `./release.sh <version> --publish`.

## License

GPL-3.0-or-later, see [LICENSE](LICENSE).

ShenzhenPDF uses [MuPDF](https://mupdf.com) by Artifex Software, which is licensed under the GNU AGPL 3.0, so the
app as distributed (the APK) is covered by the AGPL 3.0. It also includes markdown-it, highlight.js, KaTeX and
Mermaid (MIT / BSD licences); the full list is in the app under Settings › About.
