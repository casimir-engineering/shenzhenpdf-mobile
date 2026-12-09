# ShenzhenPDF (mobile): design

The beautification pass applies this file to every screen. Mockups in `docs/design/` (sources are the `*.html`
beside them, `sz.css` mirrors the tokens, `python3 docs/design/render.py` re-renders them):

| Mockup | Shows |
|---|---|
| `phone-home.png` | Home in light, dark and e-ink |
| `phone-reading.png` | Reading with the chrome shown, with it hidden (page pill, fast-scroll bubble), and a text selection with its menu |
| `phone-annotate.png` | Annotate: the pen tool bar with its colour and width tray; the Fill & Sign tool bar |
| `tablet-split.png` | Tablet, left pane on Comments, two documents side by side, tab strips, active pane |
| `phone-comments.png` | Writing a comment (sheet over the keyboard), a comment thread, the Comments panel sheet |
| `phone-fill-sign.png` | A form being filled (field bar over the keyboard) and the signature pad |
| `launcher-icon.png` | The adaptive launcher icon in its masks, themed, and small |

Where a mockup and this text disagree, this text wins. The launcher icon is in `docs/design/icon/` (§ 27).

**Family.** ShenzhenPDF mobile is the sibling of SZ Files mobile (`sz-files-mobile/docs/DESIGN.md`) and the phone
version of the desktop ShenzhenPDF. It takes SZ Files' neutral greys, type scale, shapes, flat surfaces, bottom
search band, tab strip, left pane, split rules, e-ink rules and the AI approval sheet unchanged, so the two apps
feel like one product. What is its own: the accent is the **ShenzhenPDF blue** of the app icon (deeper than SZ
Files' libadwaita blue), the warm peach of the icon's backdrop appears only in the icon, and the desktop's
colourful palettes become the ink and highlighter colours. Friends is part of the app and looks it: its panel,
Settings › Friends and the Send sheet take this file's colours (the blue accent included), type, shapes and controls
(§ 4 Rules, § 19).

## 1. Principles

1. **The page is the app.** While reading, the document fills the screen and the chrome steps away; it comes back
   the moment it is wanted (a tap, scrolling back, reaching the end). Nothing ever covers text that is being read
   without being asked to (no floating tool palettes over the page, no hint bubbles, no rating prompts).
2. **Fast before pretty.** A low-resolution page shows at once, sharp tiles follow; nothing waits on an animation;
   no splash, no shimmer, no skeletons. A screen that has data shows it.
3. **Thumb-first on phones, pointer-first on tablets.** On a phone, everything done often (search, panels,
   Annotate, the selection menu's actions, tools) is in the bottom third. On a tablet, the left pane and a top bar
   carry the same things, as on the desktop.
4. **One place for each thing.** Search is the bottom pill on phones and the Search panel on tablets. Panels are
   one button. Annotate is one button and one mode. Selection always gets the same menu.
5. **Calm.** Flat tonal surfaces, one accent used sparingly. Colour belongs to the documents and to what the
   person draws, not to the chrome.
6. **E-ink is a first-class device**, not a degraded one: page-by-page, no motion, solid black and white, larger
   tap zones (§ 25).
7. **Words for the reader.** Every string answers the question the reader has at that spot; never about the
   mechanism; if nothing needs saying, nothing is shown. Strings in this file are the proposed final words.

## 2. What the research says

What makes the best readers and annotators feel good, and what we take; what to avoid. (Public pages and the
apps' own help; the floating-toolbar finding comes from GoodNotes' public feedback forum after its 2025 toolbar.)

| App | Worth taking | Avoid |
|---|---|---|
| **Apple Books** | Chrome hides as soon as you read; one tap brings it back; a page scrubber with the page number and chapter while dragging | Page-curl effects; settings buried under "Aa" |
| **Preview / Markup (iPad)** | Markup is one toggle; the tool bar docks to an edge and never covers the page; the selected tool's colour shows in the tool itself | Tiny width/colour popovers |
| **PDF Expert** | Left pane with Outline / Pages / Comments as tabs (tablet); thumbnails show annotations live; tool sets (Annotate, Fill & Sign) as one mode with a switch | Feature-heavy top bar with 12 icons; upsell banners |
| **Acrobat** | Comment threads with replies and resolve; tapping a comment in the list scrolls to the passage; Fill & Sign's "next field" bar above the keyboard | Banners, sign-in prompts, "Liquid mode" relayout that loses the page |
| **Xodo** | Annotation tool bar docked at the bottom on phones with one-tap colour; eraser that removes whole strokes | Ten tool sets; tool bar that scrolls sideways |
| **Drawboard PDF** | Pen-first: stylus draws, finger moves; pressure | A radial menu people can't find |
| **GoodNotes / Notability** | Very low pen latency; colour and width presets one tap away; lasso/undo always visible | GoodNotes' 2025 floating tool bar: users said it covers the page, sits in their peripheral view and takes more taps to change colour. **Dock the tool bar.** |
| **Moon+ Reader** | Tap zones for page turns (left/right third), volume keys turn pages, brightness by edge swipe | Dozens of themes and toggles on the reading screen |
| **Boox NeoReader** | Page-by-page with full-page refresh control; selection toolbar on long press; side tap zones | Small, grey, low-contrast icons; menus reached only through the centre tap |
| **Files by Google / Android 15 PDF viewer** | Find with next/previous and a count; markup tools (pen, highlighter, eraser, undo/redo) in a bottom bar; Material 3 feel | Few: it is plain; no outline or comments |

Conclusions that shape this design: auto-hiding chrome with a page pill that stays a moment; a fast-scroll thumb
whose bubble names the chapter; tool bar **docked** (bottom on phones, top strip on tablets), colour and width one
tap away; selection menu with words, not icons; comments as threads in a sheet on phones and in the left pane on
tablets; form fields navigable with a bar above the keyboard; e-ink as its own mode.

## 3. Theme setup (Compose)

- `MaterialTheme(colorScheme = SzPdfColors.light|dark|eink|contrastDark, typography = SzPdfType, shapes = SzShapes)`.
- **No dynamic colour.** The fixed palette keeps the family look and makes e-ink predictable.
- `tonalElevation = 0.dp`, `shadowElevation = 0.dp` on every `Surface`, `TopAppBar`, `BottomSheet`, `Card`.
- Theme choice: Settings › Appearance: **System** (default), Light, Dark, E-ink. E-ink is picked on first run when
  `Build.MANUFACTURER.equals("ONYX", ignoreCase = true)`.
- Edge-to-edge (`enableEdgeToEdge()`); while reading with chrome hidden, the status and navigation bars are hidden
  too (`WindowInsetsControllerCompat.hide(systemBars())`, `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`); they come back
  with the chrome.
- Extra tokens not in `ColorScheme` live in `SzPdfExtras`, provided by `LocalSzPdf`.

## 4. Colour tokens

Neutral roles are SZ Files' values; the accent is the icon's blue, deepened for AA text (`#0B66D9` on white 5.4:1).

```kotlin
object SzPdfColors {
    val light = lightColorScheme(
        primary = Color(0xFF0B66D9), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDBE8FC), onPrimaryContainer = Color(0xFF0A3E80),
        secondary = Color(0xFF0B66D9), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDBE8FC), onSecondaryContainer = Color(0xFF0A3E80),
        tertiary = Color(0xFF0B66D9), onTertiary = Color(0xFFFFFFFF),              // no use of its own: = primary
        tertiaryContainer = Color(0xFFDBE8FC), onTertiaryContainer = Color(0xFF0A3E80),
        error = Color(0xFFC01C28), onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFBE0E0), onErrorContainer = Color(0xFF7A0F16),
        background = Color(0xFFFAFAFB), onBackground = Color(0xFF1E1E22),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1E1E22),
        surfaceVariant = Color(0xFFE4E4E8), onSurfaceVariant = Color(0xFF5E5E66),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F4F6),
        surfaceContainer = Color(0xFFEBEBED), surfaceContainerHigh = Color(0xFFE4E4E8),
        surfaceContainerHighest = Color(0xFFDADADF),
        surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFDADADF),
        outline = Color(0xFF8E8E96), outlineVariant = Color(0xFFE2E2E6),
        inverseSurface = Color(0xFF2E2E32), inverseOnSurface = Color(0xFFF4F4F6),
        inversePrimary = Color(0xFF99C1F1), scrim = Color(0x52000000),
    )
    val dark = darkColorScheme(
        primary = Color(0xFF66A8FF), onPrimary = Color(0xFF0A2A55),
        primaryContainer = Color(0xFF1C3A63), onPrimaryContainer = Color(0xFFD4E5FF),
        secondary = Color(0xFF66A8FF), onSecondary = Color(0xFF0A2A55),
        secondaryContainer = Color(0xFF1C3A63), onSecondaryContainer = Color(0xFFD4E5FF),
        tertiary = Color(0xFF66A8FF), onTertiary = Color(0xFF0A2A55),
        tertiaryContainer = Color(0xFF1C3A63), onTertiaryContainer = Color(0xFFD4E5FF),
        error = Color(0xFFFF8A80), onError = Color(0xFF3B0A0A),
        errorContainer = Color(0xFF5C1A1D), onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF222226), onBackground = Color(0xFFF4F4F6),
        surface = Color(0xFF1D1D20), onSurface = Color(0xFFF4F4F6),
        surfaceVariant = Color(0xFF36363A), onSurfaceVariant = Color(0xFFA6A6AF),
        surfaceContainerLowest = Color(0xFF18181B), surfaceContainerLow = Color(0xFF26262A),
        surfaceContainer = Color(0xFF2E2E32), surfaceContainerHigh = Color(0xFF36363A),
        surfaceContainerHighest = Color(0xFF404045),
        surfaceBright = Color(0xFF404045), surfaceDim = Color(0xFF18181B),
        outline = Color(0xFF7A7A82), outlineVariant = Color(0xFF38383D),
        inverseSurface = Color(0xFFEDEDF0), inverseOnSurface = Color(0xFF1D1D20),
        inversePrimary = Color(0xFF0B66D9), scrim = Color(0x8F000000),
    )
    private val K = Color(0xFF000000); private val W = Color(0xFFFFFFFF)
    val eink = lightColorScheme(
        primary = K, onPrimary = W, primaryContainer = K, onPrimaryContainer = W,
        secondary = K, onSecondary = W, secondaryContainer = K, onSecondaryContainer = W,
        tertiary = K, onTertiary = W, tertiaryContainer = K, onTertiaryContainer = W,
        error = K, onError = W, errorContainer = W, onErrorContainer = K,
        background = W, onBackground = K, surface = W, onSurface = K,
        surfaceVariant = W, onSurfaceVariant = K,
        surfaceContainerLowest = W, surfaceContainerLow = W, surfaceContainer = W,
        surfaceContainerHigh = W, surfaceContainerHighest = W, surfaceBright = W, surfaceDim = W,
        outline = K, outlineVariant = K, inverseSurface = K, inverseOnSurface = W,
        inversePrimary = W, scrim = Color(0x00000000),
    )
    // Dark + Android "High contrast text": dark with these overrides.
    val contrastDark = dark.copy(
        background = Color(0xFF000000), surface = Color(0xFF000000), onSurface = W,
        onSurfaceVariant = Color(0xFFD4D4DA), outline = Color(0x99FFFFFF), outlineVariant = Color(0x99FFFFFF),
        primary = Color(0xFF9AC6FF),
    )
}
```

E-ink surfaces that are tonal in light/dark get borders instead: `surfaceContainerLow` 1 dp black,
`surfaceContainer` (left pane, tab strip) 2 dp, `surfaceContainerHigh` (pills, chips) 1.5 dp.

**Extras (`LocalSzPdf`)**:

```kotlin
@Immutable data class SzPdfExtras(
    val dialog: Color,          // dialogs, sheets, menus, the selection menu
    val desk: Color,            // behind and between pages
    val pageEdge: Color,        // 1 dp line around each page (no shadow)
    val caution: Color,         // "can change your documents", warnings
    val success: Color,
    val activePane: Color,      // 2 dp marker on the active split pane
    val commentPin: Color,      // comment pins, commented-words tint (at commentTintAlpha)
    val onCommentPin: Color,
    val commentTintAlpha: Float,
    val searchMatch: Color,     // every match
    val searchCurrent: Color,   // the current match (fill) …
    val searchCurrentEdge: Color, // … and its 2 dp outline
    val textSelection: Color,   // selected text on pages
    val formField: Color,       // fillable fields' tint
    val added: Color, val addedText: Color, val removed: Color, val removedText: Color, // Compare
)
val SzPdfExtrasLight = SzPdfExtras(
    dialog = Color(0xFFFFFFFF), desk = Color(0xFFE6E6EA), pageEdge = Color(0x14000000),
    caution = Color(0xFF9A5B00), success = Color(0xFF1F8B57), activePane = Color(0xFF0B66D9),
    commentPin = Color(0xFFF5B83D), onCommentPin = Color(0xFF3D2800), commentTintAlpha = 0.38f,
    searchMatch = Color(0x99FFE066), searchCurrent = Color(0xB3FF9F1C), searchCurrentEdge = Color(0xFFC46A00),
    textSelection = Color(0x4D0B66D9), formField = Color(0x140B66D9),
    added = Color(0xFFDDF4E6), addedText = Color(0xFF0F5C33), removed = Color(0xFFFBE0E0), removedText = Color(0xFF7A0F16),
)
val SzPdfExtrasDark = SzPdfExtras(
    dialog = Color(0xFF36363A), desk = Color(0xFF111113), pageEdge = Color(0x00000000),
    caution = Color(0xFFF5B83D), success = Color(0xFF5FD49A), activePane = Color(0xFF66A8FF),
    commentPin = Color(0xFFF5B83D), onCommentPin = Color(0xFF3D2800), commentTintAlpha = 0.45f,
    searchMatch = Color(0x99FFE066), searchCurrent = Color(0xCCFF9F1C), searchCurrentEdge = Color(0xFFFFC266),
    textSelection = Color(0x6666A8FF), formField = Color(0x2966A8FF),
    added = Color(0xFF173D2A), addedText = Color(0xFFBDEFD2), removed = Color(0xFF5C1A1D), removedText = Color(0xFFFFDAD6),
)
val SzPdfExtrasEink = SzPdfExtras(
    dialog = Color.White, desk = Color.White, pageEdge = Color.Black,
    caution = Color.Black, success = Color.Black, activePane = Color.Black,
    commentPin = Color.Black, onCommentPin = Color.White, commentTintAlpha = 0f, // commented words: 2 dp underline
    searchMatch = Color(0x40000000), searchCurrent = Color(0x00000000), searchCurrentEdge = Color.Black, // match: grey; current: 3 dp box
    textSelection = Color(0x59000000), formField = Color(0x00000000),             // fields: 1 dp dashed black box
    added = Color.White, addedText = Color.Black, removed = Color.White, removedText = Color.Black, // + / − gutter marks and strike-through
)
```

Rules:

- **Accent** (`primary`) appears in: the current place (selected pane tab, chip, row), the active tab and active
  pane markers, links, text selection, the fast-scroll thumb while dragged, one filled button per screen, and what
  goes to a person (Send to a friend, the Friends unread count and avatar rings). Nowhere else: no tinted bars, no
  coloured headers.
- **Friends** has no colour of its own (`SzPdfExtras.friends` is the accent, `tertiary` equals `primary`). The
  Friends library draws the panel, Settings › Friends and the Send sheet from this theme: `pdfFriendsTheme()`
  (friends/Screens.kt) is `FriendsTheme.fromMaterial()` (the Material theme above: blue accent, greys, type scale,
  corners, outlined fields, segmented buttons, `full` buttons, switches, flat surfaces) with this app's own
  differences: the 56 dp title (48 dp and `titleMedium` under the panel's tabs), menus, dialogs and sheets on
  `dialog` with a 12 dp menu corner, the panel on what it sits on (`dialog` in the phone's panel sheet,
  `surfaceContainer` in the tablet's pane, `surface` full screen), and 1 dp `outline` borders on e-ink.
- **Amber** (`commentPin`) only for comments: pins, commented words, the quote bar in comment sheets.
- **Red** (`error`) only for destructive confirms and failures. Deleting a stroke or comment is undoable, so its
  button is not red.
- **Pages keep their own colours.** The theme never tints a page; dark theme shows white pages on a dark desk.
  **Night mode** (overflow › Night mode, remembered for all documents) inverts pages with a hue-preserving
  matrix (invert, then rotate hue 180°) so photos and coloured diagrams stay recognisable; the desk stays `desk`.
- **Desk**: phones at fit-width show 8 dp of desk between pages; pages have the 1 dp `pageEdge` line in light,
  nothing in dark (the desk is dark enough), 1 dp black on e-ink.

### Document colours (ink, highlights)

From the desktop's tab group palettes (`docs/tab-group-palettes.md`): pens use the "Codex" colours, highlighters
"Pastel but vibrant", so a phone annotation and a desktop tab group look like the same family.

| Pen (opaque) | Hex | Highlighter (drawn at 45 % alpha, multiply on light pages) | Hex |
|---|---|---|---|
| Black | `#1E1E22` | Yellow | `#FFD43B` |
| Blue | `#1A6AE6` | Green | `#69DB7C` |
| Red | `#E1292F` | Blue | `#4DABF7` |
| Green | `#2FB26A` | Pink | `#F783AC` |
| Orange | `#F76B15` | | |
| Purple | `#A03AE0` | | |

Widths (in page points, so they print the same at any zoom): pen and shapes **Fine 0.75 · Medium 1.5 · Bold 3**;
highlighter **8 · 12 · 18**; pressure varies a pen stroke between 60 % and 140 % of its width. Text boxes 12 pt in
the pen colour. Default pen: Blue Medium. Default highlighter: Yellow 12. Remembered per tool.

On e-ink colour screens (Kaleido) colours stay, but the swatches get a 1.5 dp black ring and the selected one is
marked with a check, not by colour.

## 5. Typography

System font (`FontFamily.Default`: Roboto, MiSans on HyperOS; CJK fallback automatic). Numbers in page counts and
times use `fontFeatureSettings = "tnum"`. Same scale as SZ Files:

```kotlin
private val tnum = "tnum"
val SzPdfType = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Normal),
    titleLarge  = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall  = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge   = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium  = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall   = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge  = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall  = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)
object SzPdfTextStyles {
    val meta = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = tnum)       // row second lines
    val tileName = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val pagePill = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = tnum)
    val quote = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)                                    // commented words
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp) // paths, compare
}
```

| Use | Style |
|---|---|
| "ShenzhenPDF" on home, dialog and sheet titles | `titleLarge` |
| Section headers (home, panels), comment author | `titleMedium` / `titleSmall` |
| Document name in the top bar | `titleSmall` (phone), `titleMedium` (tablet); one line, middle ellipsis keeping `.pdf` |
| Rows: document name | `bodyLarge`; second line `meta` |
| Outline entries | `bodyMedium`, level 1 weight 500; page numbers `meta` right-aligned |
| Comment text | `bodyMedium`; quote `quote` in `onSurfaceVariant` with the commented words weight 600 |
| Selection menu, buttons, chips | `labelLarge` |
| Tab labels | `labelMedium` (phone), `titleSmall` (tablet) |

E-ink: every style +1 sp and weight +100; `onSurfaceVariant` is black there, so hierarchy is weight and size.

**Markdown and text pages** (WebView CSS, `:markdown`): column max 680 px centred, side padding 20 px (phone) /
40 px (tablet); body system sans 17 px / 1.6 (setting: 14–24 px); headings 1.75 / 1.4 / 1.2 / 1.05 em, weight 600,
margin-top 1.6 em; code `ui-monospace` 0.88 em on `surfaceContainerLow` with 8 px radius; tables full-width with
1 px `outlineVariant` rules and `surfaceContainerLow` header; links `primary`; text colours from the theme
(`onSurface`, `onSurfaceVariant`); page background `surface` (Markdown follows the theme; PDFs do not). Commented
words: `commentPin` at `commentTintAlpha` with a 2 px amber underline. Plain text and code: monospace 14 px,
line numbers in `onSurfaceVariant`.

## 6. Spacing, sizes, shapes, elevation

Spacing scale (dp) `4, 8, 12, 16, 24, 32`; screen padding 16; dialog padding 24.

| Element | Size (dp) |
|---|---|
| Touch target | ≥ 48 × 48 everywhere (icons 24 in a 48 target) |
| Top bar | 56 (phone and tablet) |
| Tab strip | 36 (phone), 40 (tablet), 32 per pane in a split |
| Bottom reading bar (phone) | 64 + navigation-bar inset (search pill 48 tall inside) |
| Annotate tool bar | phone 64 + inset (tray above it 112); tablet strip 56 |
| Selection menu | 48 tall, items 48 min wide |
| Page pill | 28 tall, `full` corner |
| Fast-scroll thumb | visual 6 × 48 (`full`), touch strip 32 wide at the right edge |
| Gap between pages | 8 (phone), 12 (tablet); first page 8 below the top bar when chrome shows |
| Rows: document | 72 (thumbnail 40 × 52); outline 48; comment row grows (min 72) |
| Left pane | 312 (≥ 840 wide), 288 (600–839); icon row 56 |
| Bottom sheet | top corners 28, max width 640, drag handle 32 × 4 |

Shapes (`SzShapes`, as SZ Files): `extraSmall` 4 (page pill on e-ink, progress), `small` 8 (thumbnails, chips,
swatches' ring), `medium` 12 (cards, selection menu, menus, snackbars, tool tray), `large` 16 (grouped settings,
comment cards on tablet), `extraLarge` 28 (dialogs, sheet tops), `full` (pills, buttons, swatches, avatars,
selected pane icon).

Elevation: **flat**. Shadows only on things that float over the page and must not be mistaken for it: the
selection menu, the tool tray, dropdown menus (3 dp, 18 % black) and a dragged signature/tab (8 dp). E-ink: no
shadows; those get a 2 dp black border.

## 7. Icons

Material Symbols Rounded via `material-icons-extended` (`Icons.Rounded.*`), 24 dp in bars, 20 in panes, menus and
chips. Names used:

| Action | Icon | Action | Icon |
|---|---|---|---|
| Home / back to documents | `ArrowBack` | Panels (phone) | `MenuBook` |
| Outline | `Toc` | Pages | `GridView` |
| Search | `Search` | Comments | `ChatBubbleOutline` (count badge) |
| Versions | `History` | Friends / Send | `People` / `Send` (accent) |
| Annotate | `Draw` | Fill & Sign | `Signature` (fallback `HistoryEdu`) |
| Pen | `Edit` | Highlighter | `BorderColor` |
| Eraser | `InkEraser` | Shapes | `Category` (line `HorizontalRule`, arrow `ArrowRightAlt`, rect `CropSquare`, ellipse `Circle`) |
| Text box | `TextFields` | Undo / Redo | `Undo` / `Redo` |
| Night mode | `DarkMode` | Split | `VerticalSplit` / `HorizontalSplit` |
| Left pane toggle | `ViewSidebar` | Open file | `FolderOpen` |
| Done (leave a mode) | `Check` | Overflow | `MoreVert` |

## 8. Layouts

Window classes follow M3: compact < 600 dp wide, medium 600–839, expanded ≥ 840. Direction of a split follows the
window's aspect, re-evaluated live on rotation, resize and fold.

**Phone portrait (compact).** One document at a time; top bar + (tab strip when ≥ 2 tabs) + page + bottom
reading bar. Panels open as a bottom sheet. Mockup `phone-reading.png`.

**Phone landscape.** Same chrome, but the top bar is 48 and the bottom reading bar moves into the top bar's
trailing side (search pill 240 wide, Panels, Comments, Annotate), so the page gets the full height. Fit width
still; page pill and thumb as in portrait. Split: side by side.

**Tablet (≥ 600 wide).** `Row`: left pane (§ 14) | content. Content = top bar (56) + per-pane tab strip + one or
two panes. No bottom bar: search lives in the left pane's Search tab, Ctrl+F focuses it. Mockup
`tablet-split.png`.

- Top bar: `[ViewSidebar] [name, titleMedium, weight 1] [page field "12 / 240"] [− zoom +] [Night mode]
  [Annotate] [Send, accent] [MoreVert]`. The page field is tappable (type a page number, Return goes).
- At 600–839 the left pane overlays the page when opened from the toggle (scrim-less, closes after a choice) and
  is closed by default in portrait; at ≥ 840 it pushes the page and is open by default.

**Split side by side** (wider than tall): two panes with their own tab strips and page pills; one shared top bar
acts on the active pane; one left pane shows the active pane's Outline/Pages/Comments. Divider 1 dp
`outlineVariant` with a centred handle 4 × 32 (`outline`) in a 24 dp touch strip; min pane 280 wide; snaps to 50 %
within ±5 %; past the minimum the pane closes (snackbar "Closed Datasheet.pdf" + Undo). Double-tap the handle:
50 %.

**Split top/bottom** (taller than wide, phones in portrait and tablets in portrait): the same, stacked; each pane
min 200 tall; the bottom reading bar acts on the active pane; tab strips stay at each pane's top.

**Active pane**: the last one touched; a 2 dp `activePane` line across the top edge of its tab strip (3 dp black on
e-ink). The inactive pane is not dimmed. On a foldable with a separating hinge, the divider sits on the hinge.

## 9. Reading chrome (phone; mockup `phone-reading.png`)

**Top bar** (56, `surface`): `[ArrowBack → Home] [document name, titleSmall, weight 1] [Send (accent)]
[MoreVert]`. Overflow, in this order: Open in other pane · New version · Night mode ✓ · Page by page ✓ · Keep
screen on ✓ · Save a copy · Save final copy (only when something was filled or signed) · Share · Settings.

**Bottom reading bar** (64 + nav inset, `surface`, 1 dp top divider only when the page is under it):
`[search pill "Search in document", weight 1, 48 tall, surfaceContainerHigh] [MenuBook: Panels]
[ChatBubbleOutline: Comments, count badge] [Draw: Annotate]`. A PDF with a form shows `Signature` (Fill & Sign) in
place of `Draw` (Annotate's mode switch reaches drawing; § 16).

**Auto-hide**:

- On open, the chrome shows. Scrolling forward by more than 24 dp hides it; scrolling back by 64 dp, reaching the
  first or last page, or a single tap on the page shows it. A single tap while shown hides it. Taps on links and
  comment pins never toggle the chrome.
- Hiding: top bar slides up, bottom bar slides down, system bars hide, 150 ms `EmphasizedAccelerate`; showing
  200 ms `EmphasizedDecelerate`. The page does not move (bars overlay the page; the page has a top inset only
  above page 1).
- The chrome never hides while a sheet, menu, selection, search or mode is open.

**Page pill** (28 tall, `inverseSurface` @ 88 %, `inverseOnSurface`, `pagePill`, 12 horizontal padding): "12 / 240",
centred, 16 above the bottom edge (above the bottom bar when it shows). Shows while scrolling and for 1.5 s after,
then fades (200 ms). Tap: a small field to type a page number. Markdown: shows the current heading instead,
ellipsized to 200 dp.

**Fast-scroll thumb** (documents of 6+ pages): right edge, appears with scrolling, fades with the pill. Drag it:
the thumb turns `primary`, and a **bubble** sits 16 left of the thumb: page thumbnail 56 wide, "Page 37"
(`titleSmall`, tnum), the chapter name under it (`bodySmall`, 1 line, 160 max). Haptic tick at every chapter start.
Releasing lands on that page.

**Zoom**: fit width on open; pinch 25 %–800 %; double-tap toggles fit width ⇄ 200 % centred on the tap; a zoomed
page pans freely; the zoom level shows in the pill for 1 s ("150 %") while pinching. Remembered per document.

**Page by page** (setting; default on e-ink): horizontal swipe or tap zones: left 30 % previous, right 30% next,
centre toggles the chrome; volume keys turn pages. No page-curl animations.

**Links**: tapping an internal link jumps and shows a snackbar "Back to page 12" (8 s) so the reader can return;
web links open in the browser.

**Password**: the page area shows, centred (max 360): `Lock` 48, "This document is locked" (`bodyLarge`), a
password field (placeholder "Password"), filled "Open". Wrong: under the field in `error`, "That password didn't
work".

## 10. Tabs

As SZ Files § 15, with documents: the strip shows when there are ≥ 2 tabs; tab = page-type glyph 16 (`PictureAsPdf`
in `#E01B24` / `Article` in `#1C71D8` / `Code`) + name ellipsized (max 160 phone / 220 tablet). Active tab:
`surface` with top corners 10, joining the content below; inactive transparent. ✕ only on the active tab (phone),
on active/hover (tablet). Swipe the bottom search pill or the strip sideways to switch tabs. Long-press a tab:
drag to reorder or to the other pane's strip; release without moving → menu: Close · Close other tabs · Open in
other pane · Send to a friend. No "+" (opening is the home's job; on tablets `FolderOpen` in the Documents tab).

## 11. Home (mockup `phone-home.png`)

`LazyColumn` on `background`:

1. Top bar (56, `background`): title "ShenzhenPDF" (`titleLarge`), trailing `FolderOpen` (the system file picker)
   and `MoreVert` (Settings).
2. Tab strip when documents are open (≥ 1 here, so the open ones are one tap away).
3. **Recent**: `SectionHeader("Recent")` (+ "See all" when > 8), `LazyRow` of **cards 112 wide**: first page
   112 × 150 (`small` corner, `pageEdge` line, crop top), a 3 dp reading-progress bar along its bottom edge
   (`primary` on `surfaceContainerHigh`; hidden at 0 %), name `tileName` 2 lines, meta `bodySmall` "Yesterday".
   Markdown: the first screen of its rendered page. Friends-received documents carry the sender's 18 dp avatar
   (`primary` ring) on the thumbnail's bottom-left. Long-press: menu Open in other pane · Send to a friend · Remove from
   Recent.
4. **On this device**: header "On this device" + count (`meta`, "312"), a chip row (32 tall, 8 gaps): **All** ·
   PDF · Markdown · Downloads · WeChat · Friends (only chips that have documents), then rows (72): thumbnail
   40 × 52 (`small`, `pageEdge`), name `bodyLarge` 1 line middle ellipsis, meta "WeChat · 2.4 MB · Tue". Order:
   Downloads and WeChat first (newest first), then the rest by date.
5. **Search band** pinned at the bottom (SZ Files' band): pill "Search documents". Typing filters names at once,
   then adds "In the text" results (open and recent documents) under a header, with the matched words in bold and
   a page number.

Empty (fresh phone, no access yet): under "On this device": "PDFs and Markdown files on this phone show up here."
and an outlined "Show my documents" (opens the all-files request, § 23). With access and none found: "No PDF or
Markdown files on this phone yet." and nothing else.

Tablet: home is the Documents tab of the left pane (Recent as a 2-column card grid, then On this device); the
content area shows the last document, or, when none is open, the Recent cards at 160 wide.

## 12. Search in a document

**Phone**: tap the pill → it focuses and rides on the keyboard; leading becomes `ArrowBack`, trailing shows the
count "3 / 41" (`meta`) and `KeyboardArrowUp` / `KeyboardArrowDown` (previous/next). Typing searches at once.

- **Results sheet**: above the pill, a panel from the pill up to 50 % of the screen (`surface`, top corners 16,
  drag handle): results grouped by chapter, header row per chapter (`labelMedium` `onSurfaceVariant`, 36), result
  rows 56: snippet `bodyMedium` 2 lines with the match weight 700 + page number `meta` trailing. The page above
  scrolls to the current match. Drag the panel down to keep only the pill and arrows; up to fill the screen.
- Pressing Return (or the IME search action) closes the keyboard and keeps the arrows; the panel collapses.
- On the page: every match `searchMatch`, the current one `searchCurrent` with a 2 dp `searchCurrentEdge` outline;
  match ticks along the fast-scroll strip (2 × 2 dp, `searchCurrentEdge`), as on the desktop's scroll bar.
- Large documents: first matches show at once; while it is still looking, the count reads "12 / 40+" and a 2 dp
  indeterminate line runs along the pill's bottom edge (e-ink: the count only).
- None: in the panel, "No matches for “hinge”" and, when the document has no text layer, "This document is
  scanned pictures with no text to search." (honest, answers "why nothing?").

**Tablet**: the left pane's Search tab: field at the top (autofocus on Ctrl+F), count + arrows beside it, results
grouped by chapter below. F3 / Shift+F3 and Ctrl+G go next/previous.

**Search everywhere** is the home band (§ 11).

## 13. Selection menu (mockup `phone-reading.png`)

- Long-press selects the word under the finger with handles (teardrop, 20 dp, `primary`); drag handles to extend;
  selected text `textSelection`. Haptic `TextHandleMove` per word.
- The **menu** floats 8 dp above the selection (below it when there is no room, never over the handles):
  `dialog` colour, `medium` corner, 3 dp shadow, 48 tall, words not icons, `labelLarge` `onSurface`:
  **Copy · Highlight · Comment · Search · ⋮**. "Highlight" has a 10 dp dot in the last-used highlighter colour
  before it; tapping it highlights at once; long-press opens the 4 colours in place of the menu. ⋮ opens: Share ·
  Copy with page number · Select all on page.
- After Copy: menu closes, selection clears, snackbar "Copied". After Highlight: the highlight is drawn, selection
  clears, no snackbar (it is visible). Comment opens the comment sheet (§ 15).
- Tapping an existing highlight selects it as an object: menu **Comment · Colour · Delete** (Delete undoable,
  snackbar "Highlight removed" + Undo).
- Markdown uses the same menu over its WebView (actions mode replaced, `ActionMode.Callback2` with our own popup).

## 14. Panels

**Phone**: Panels (`MenuBook`) opens a `ModalBottomSheet` at 60 % (drag to full): a `PrimaryTabRow` with
**Outline · Pages · Comments · Versions · Friends** (labels; scrollable if the font is large), last-used tab
remembered. Comments in the bottom bar opens this sheet on the Comments tab.

**Tablet left pane** (`surfaceContainer`, 312 / 288; collapsible from `ViewSidebar` or F9): an icon row (56 tall)
with six 48 × 48 targets: `Description` **Documents**, `Toc` **Outline**, `GridView` **Pages**, `Search`
**Search**, `ChatBubbleOutline` **Comments**, `History` **Versions**. Selected: `primaryContainer` pill 48 × 32
behind an `onPrimaryContainer` icon (M3 navigation-rail indicator); tooltips with the names. Under it the panel
content. A pinned footer row (48, 1 dp top divider): `People` in the accent + "Friends" + unread count in a `primary` pill;
it opens the Friends panel in the pane (header with `ArrowBack`).

- **Outline**: a filter field at the top ("Filter chapters", as on the desktop), then rows 48: title (`bodyMedium`,
  level 1 weight 500, levels indented 16 each, expand chevrons for nested levels), page number `meta` trailing.
  The current chapter: `primaryContainer` pill row. Tap goes there (phone: the sheet closes). Markdown: its
  headings. No outline: "This document has no chapters." and nothing else.
- **Pages**: grid of page thumbnails (phone 3 columns, tablet pane 2), 8 gaps, page number under each (`meta`),
  current page with a 3 dp `primary` ring; annotated pages show their annotations (thumbnails are live renders).
  Pages with comments carry a 16 dp amber pin at the top-right.
- **Comments**, **Versions**, **Friends**: § 15, § 17, § 18.

## 15. Comments (mockup `phone-comments.png`)

**On the page**: commented words tinted `commentPin` at `commentTintAlpha`; a **pin** (24 dp rounded speech
bubble, `commentPin` fill, `onCommentPin` `ChatBubble` glyph 14, 1.5 dp white ring) at the page margin beside
the first line, on the side nearest the words; several comments on one line stack as one pin with a count.
Resolved comments are hidden on the page unless the Comments panel's filter is "All", then the pin is grey
(`outline`). Tap a pin: the thread sheet.

**Writing** (from the selection menu's Comment): `ModalBottomSheet` that sits on the keyboard (not full screen; the
page with the selection stays visible above):

- First time only, before the sheet: a dialog "What name should your comments show?" with a field prefilled with
  the device's name and "Save". (Answers what readers on the other side will see.)
- Sheet: the quote (`quote`, `onSurfaceVariant`, max 3 lines, 3 dp amber bar on its left, 12 padding): the
  passage around the selection with the selected words in bold, as the desktop's comments file quotes it; under it a multi-line field (autofocus, placeholder "Add a comment", no box: `surface` with a
  1 dp `outlineVariant` bottom rule); bottom row: `TextButton("Cancel")` and filled `Button("Comment")`, disabled
  while empty. Back with text typed keeps the draft for that selection until the document closes.

**Thread sheet** (tap a pin or a row): header row: author avatar 32 (initial on a colour from the author's name),
name `titleSmall`, time `meta` ("Today 14:02"), trailing `MoreVert` (Edit, Delete); the quote as above; the text
`bodyMedium`; replies indented 16 with a 2 dp `outlineVariant` line on their left, each with author and time; at
the bottom a "Reply" field with a `Send` icon button; above it a row with `OutlinedButton("Resolve")` (or
"Reopen"). Resolving closes the sheet with snackbar "Resolved" + Undo.

**Comments panel** (sheet tab on phone, left pane on tablet): filter chips **Open** (default) · **All**, then rows
in document order: avatar 32, name · time (`meta`), page "p. 4" trailing; the quote 2 lines with the amber bar; the
text 3 lines; "2 replies" (`labelMedium` `primary`). Resolved rows (in All): text in `onSurfaceVariant` and a
`CheckCircle` 16 before the name. Tap: go to the passage (phone: sheet goes to 30 % so the page shows the
highlighted words), the pin pulses once (scale 1 → 1.2 → 1, 300 ms; e-ink: none). Long-press: Reply · Resolve ·
Delete. Empty: "No comments yet. Select words to add one."

## 16. Annotate (mockup `phone-annotate.png`)

One mode with two tool sets, as on the desktop: **Draw** and **Fill & Sign**. Entering it: `Draw` / `Signature` in
the bottom bar (phone) or top bar (tablet).

**Phone top bar in the mode** (56): `[Check: Done] [segmented "Draw | Fill & Sign", centred] [Undo] [Redo]`. The
tab strip and page pill stay; the chrome no longer auto-hides.

**Phone tool bar** (docked at the bottom, 64 + inset, `surface`, 1 dp top divider), seven 48 slots evenly spread:
**Pen · Highlighter · Eraser · Shapes · Text · | · colour**. The selected tool: icon in its current colour on a
`primaryContainer` pill 48 × 32 (pen and highlighter glyphs take the ink colour; others `onPrimaryContainer`).
The last slot is a 28 dp swatch of the current tool's colour with a ring showing its width.

- Tap the selected tool again, or the swatch: the **tray** opens above the bar (`dialog`, `medium` corner, 8 side
  margins, 3 dp shadow, 112 tall): row 1 the tool's colours (32 dp swatches in 48 targets; selected has a 2 dp
  `onSurface` ring with 2 dp gap), row 2 three widths (dots of the actual widths at 100 % zoom in 48 targets, a
  `primaryContainer` pill behind the selected one) and, for Shapes, the four shapes before the widths. The tray
  closes on the first stroke or a tap outside.
- **Eraser** removes whole strokes it touches (the tray offers only "Clear page", with a confirm "Clear all
  drawings on page 4?" / Cancel / filled-error "Clear"; undoable).
- **Text**: tap the page to place a box; the keyboard opens; the box is a 1 dp dashed `primary` outline while
  editing; drag its handle to move.
- **Finger or pen**: until a stylus has been used on this device, a finger draws and two fingers scroll. The first
  time a stylus touches the page, the finger switches to scrolling and a snackbar says "Your finger now scrolls.
  Draw with the pen." with action "Keep finger drawing" (sets Settings › Annotate › Draw with finger). The stylus
  button or eraser end erases while held. Palm rejection while the stylus hovers.
- Strokes appear under the pen with no smoothing delay (predicted points, `MotionEvent.getHistorical*` +
  `androidx.input` motion prediction); the final stroke replaces the wet one without moving.
- Leaving with Done: no question, everything is already saved; snackbar nothing.

**Tablet**: the tool bar is a 56-tall strip docked under the top bar, centred, max 720 wide: tools, a 1 dp divider,
**the colours inline** (6 swatches), the 3 widths inline, divider, `TouchApp` toggle "Draw with finger"
(tooltip), Undo, Redo, and `Check` Done at its right end. No tray on tablets (everything is one tap). In a split
the strip belongs to the active pane.

**Selected objects** (tap a drawn stroke/shape/text with the Pen tool's lasso-free select: long-press it): 1 dp
`primary` box with 4 corner handles (12 dp visual, 48 targets), floating menu **Colour · Width · Delete**.

## 17. Fill & Sign (mockup `phone-fill-sign.png`)

**Forms** (PDFs with fields): fields are live in reading mode, no mode needed: each fillable field has a
`formField` tint and a 1 dp `primary` @ 40 % edge; required ones show a 6 dp `error` dot at their top-right. Tap a
field: it gets a 2 dp `primary` edge and the keyboard opens (checkboxes and radios toggle; choice fields open a
menu anchored to the field).

- **Field bar** rides on the keyboard (48, `surfaceContainer`): `[KeyboardArrowUp] [KeyboardArrowDown] [field
  label "Company name · 3 of 12", labelLarge, 1 line] [TextButton "Done"]`. The label is the field's tooltip
  name, or "Field 3 of 12" when it has none. Next skips read-only fields; on the last field Next becomes "Done".
  The page scrolls so the field sits 24 above the bar.
- While a field has focus, the top and bottom bars step away so the form gets the room above the keyboard.
- Values save as they are typed; nothing asks to save.

**Fill & Sign tool set** (Annotate › Fill & Sign) for any PDF, bottom bar (phone) / strip (tablet):
**Text · Check · Date · Signature · Initials**. Tap a tool, tap the page: Text snaps to the line under the tap
(baseline of the nearest text line or form line, 12 pt, black); Check places a ✓ 12 pt; Date places today in the
device's short format; Signature/Initials place the saved one at 40 % page width (initials 15 %), then they can be
moved by dragging and resized by the corner handle (aspect kept). A placed item, when tapped, shows a box with a
delete ✕ handle at its top-right.

**Signature pad** (first use of Signature/Initials, or "Change" in its menu): full-screen dialog, works in both
orientations (landscape recommended, no prompt about it):

- Top bar: `Close`, title "Your signature" / "Your initials", trailing `TextButton("Clear")` and
  `TextButton("Done")` (enabled after a stroke).
- Canvas `surface` (white even in dark theme, so ink colour is true), a 1 dp `outline` baseline at 70 % height with
  a `×` at its left; strokes in black (choice of Black / Blue under the canvas as two 32 swatches).
- Segmented under the canvas: **Draw | Photo** (Photo: camera or picture, then a crop box; the background turns
  transparent with a threshold slider).
- Under it, `bodySmall` `onSurfaceVariant`: "Kept on this phone only." (answers "where does my signature go?").

**Save final copy** (overflow and Android share sheet): writes "<name> (signed).pdf" with fields and signatures
made part of the page, then a snackbar "Saved Contract (signed).pdf" + `Share`.

## 18. Versions and Compare

**Versions panel**: at the top an `OutlinedButton` with `Add` "New version" (full width, 40). Then rows (64):
"Current" (`bodyLarge` weight 500) with "Edited 14:02 · 3 open comments"; then each version "Version 3" with
"2 Dec, 14:02 · 4 comments" (`meta`), newest first. Tap: opens it in a new tab (read-only: a 32 info strip under
the tab strip, `surfaceContainerLow`: "Version 3 of Contract.pdf, from 2 Dec" + `TextButton("Compare with
current")`). Long-press: Compare with current · Compare with… · Open in other pane.

- New version: dialog "Save this as version 4?" body "Contract.pdf stays as it is and you keep working on it.
  Version 4 keeps today's text and comments." buttons Cancel / filled "Save version". Snackbar "Saved version 4".

**Compare** (its own screen, a tab): top bar `ArrowBack`, title "Version 3 → Current" (`titleSmall`), trailing
change navigation "4 of 12" + up/down arrows. Body: wide windows show two columns (left older, right newer) with
aligned lines; narrow ones one column. Removed lines `removed` background with `removedText`, added lines `added`
with `addedText`; changed words inside a line weight 700 and underlined; unchanged runs longer than 6 lines fold to
a row "38 unchanged lines" (`meta`, tap to expand). Text `SzPdfTextStyles.mono` for code/Markdown,
`bodyMedium` for PDF text. No changes: "These two are the same."

## 19. Friends

As SZ Files (§ 20–21 there), in this app's words:

- **Send to a friend** (top bar `Send` in the accent; recent card menu; Android share sheet "Send to a friend"): sheet
  titled "Send “Contract.pdf”", row "Friends and your devices": 64 avatars (`primary` ring if online) with names; own
  devices first ("Your MacBook"). Tap sends at once; a progress capsule above the bottom bar shows "Sending to
  Mei · 42 %" with the Friends multi-colour bar; done → snackbar "Sent to Mei". Row 2 "Other apps" → Android
  share sheet. Comments go with the document; nothing to choose.
- **Friends panel**: friends list (avatar 40, name, last message 1 line `meta`, time, `primary` unread dot), tap →
  conversation: messages as in SZ Friends; a received PDF or Markdown is a card (first page 56 × 74, name, size)
  with `TextButton("Open")` (opens in a tab; once opened: "Opened" in `meta`).
- Notifications "Mei sent you Contract.pdf" open the document directly; message notifications open the
  conversation.

## 20. AI access approval sheet

SZ Files § 19 unchanged in form (same sheet, not dismissable by drag, Allow disabled for 1 s, equal-width Deny /
Allow, screen lock for change scope, 2-minute timeout, e-ink rules). Words for this app:

- Title: "**Claude Code** wants to use your documents". Connection line as SZ Files ("From a computer connected by
  USB", "From a device on this Wi-Fi (MacBook-Pro, 192.168.1.20)", "From the internet, through claude.ai", "From
  an app on this phone: Tasker").
- Permission rows (only those asked): `Visibility` "Read documents" + where: "Documents open in ShenzhenPDF" or
  "Documents you choose"; `Edit` in `caution` "Change documents" + "Add comments, drawings and form entries, save
  versions"; `Send` in the accent "Send documents to friends".
- Scope: `Read only | Read and change`; "Choose documents" opens the picker. How long: `This time | Until I remove
  it`, with "You can remove it any time in Settings › AI access."
- After Allow: snackbar "Claude Code can now read your documents" + `Show`. While connected: notification "Claude
  Code is using your documents" with Disconnect. When an agent opens a document in the background, its tab shows a
  16 dp `SmartToy` mark before the name until the person looks at it.

## 21. Settings

One list (`surface`), grouped with `titleSmall` `primary` headers (as Android settings), rows 56–72 with a title
`bodyLarge` and the current value `meta` under it:

- **You**: Your name — "Shown on your comments and signatures" (value: the name).
- **Appearance**: Theme (System / Light / Dark / E-ink), Night mode for pages (switch).
- **Reading**: Scrolling (Continuous / Page by page), Direction (Vertical / Horizontal), Keep screen on (switch),
  Markdown text size (slider 14–24 with a live sample line).
- **Annotate**: Draw with finger (switch, value "Your finger scrolls when you use a pen" when off), Stylus button
  (Erase / Nothing).
- **Documents**: All files access — value "On" or "Off: comments made here don't travel with the file" and a
  `TextButton("Turn on")`.
- **AI access** (row per agent; § 20), **Friends** (as SZ Files), **Check for updates** (value "ShenzhenPDF 0.1 is
  up to date" / "0.2 is ready to install"), **About** (version, licences incl. MuPDF and the AGPL note "The source
  of this app is at github.com/casimir-engineering/shenzhenpdf-mobile").

## 22. Dialogs, snackbars, empty states

Buttons, dialogs, sheets and snackbars as SZ Files § 8 (`full` buttons 40 tall, one filled per screen, dialogs
`extraLarge` 28, sheets 28 top corners, snackbar `inverseSurface` 4 s / 8 s with Undo). Strings:

| Where | Text |
|---|---|
| Write-back not possible (read-only source) | Snackbar on the first change: "Changes can't be saved to this file" + `Save a copy` |
| Document changed on disk while open (PDF) | Info strip: "Contract.pdf changed on disk" + `Reload` |
| File gone | Centred: "Contract.pdf isn't there any more" + `Remove from Recent` |
| Opening a link download | Page area: circular progress + "Downloading Contract.pdf · 42 %" |
| Can't open | "ShenzhenPDF can't open this file" + the reason in one line when known ("It isn't a PDF") |
| No Outline / Comments / Versions | "This document has no chapters." / "No comments yet. Select words to add one." / "No versions yet. New version saves today's text to come back to." |

## 23. First run

As SZ Files § 23, one screen: app icon 64; title "Open your documents where they are"; body "To show the PDFs and
Markdown files on this phone and keep their comments beside them, Android needs your permission. On the next
screen, turn on **Allow access to manage all files**."; three rows `Bolt` "Opens in a blink, even 2,000 pages",
`ChatBubbleOutline` "Comments and versions that open on your computer too", `Lock` "Nothing leaves this phone unless you
send it"; filled "Continue" and `TextButton("Not now")` side by side at the bottom. Not now → Home (documents still
open through Open… and Share).

## 24. Motion

Durations × the system animator scale; **all 0 on e-ink** and with "Remove animations".

| What | Spec |
|---|---|
| Chrome hide / show | slide + fade, 150 ms out (`EmphasizedAccelerate`) / 200 ms in (`EmphasizedDecelerate`) |
| Page pill, thumb | fade in 100 ms; fade out 200 ms after 1.5 s idle |
| Low-res → sharp tiles | no crossfade (swap in place; a fade would read as blur) |
| Zoom | follows fingers 1:1; double-tap zoom 220 ms `EmphasizedDecelerate` around the tap |
| Fling | platform `SplineBasedDecay`; page-by-page snaps 180 ms |
| Selection menu, tool tray | fade + 4 dp rise, 120 ms |
| Sheets / dialogs | M3 defaults |
| Jump to comment / search result | scroll animates ≤ 300 ms when within 3 pages, else jumps; pin pulse 300 ms |
| Tabs / split divider | as SZ Files (spring for snaps) |

Never: page curl, bounce, parallax, staggered entrances, loading shimmer, spinning logos.

## 25. E-ink (Boox and similar)

All the E-ink tokens above, plus:

- **Page by page** horizontal by default; tap zones (left 30 % back, right 30 % forward, centre chrome); volume
  keys turn pages. The chrome never auto-hides on scroll (no scroll); it shows and hides only on the centre tap.
- No animations, ripples (`indication = null`; pressed = 2 dp black border), overscroll stretch, translucency or
  fades: the page pill and thumb appear and disappear in one step.
- Selected items are **inverted** (black fill, white content). Swatches ringed, selected one checked.
- After every 10 page turns, and when leaving Annotate, request a full refresh (Onyx SDK `EpdController` when
  present) to clear ghosting.
- Annotate uses Onyx raw drawing (`TouchHelper`); the tool bar and tray are outside the raw-drawing region (the
  region is the page area only), so the bar never smears.
- Thumbnails grey-scaled with contrast 1.2 on monochrome panels; colour panels keep colour.
- Search matches: grey 25 % fill; the current match a 3 dp black box. Commented words: 2 dp black underline.
- Progress as text ("42 %"), updated ≤ 1 Hz.

## 26. Accessibility

- Contrast: text ≥ 4.5:1 on its background (checked: `primary` `#0B66D9` on `surface` 5.4:1, on
  `surfaceContainer` 4.5:1; `onPrimaryContainer` on `primaryContainer` 8.4:1; dark `primary` on `surface` 6.9:1, on
  `dialog` 4.9:1; `onSurfaceVariant` on `surfaceContainer` 5.4 / 5.6:1; `caution` on white 5.4:1); icons and
  borders that carry meaning ≥ 3:1. Comment pins carry a glyph and are never colour-only.
- Targets ≥ 48 dp; centres ≥ 48 apart (phone tool bar slots ≥ 52 wide at 360 dp width).
- Font scale to 200 %: no fixed heights on text containers; the bottom bar keeps icons and the pill (its
  placeholder ellipsizes); the selection menu wraps into a second row; tool tray rows scroll.
- TalkBack: the page is a node per page ("Page 12 of 240") with the page text available via the Accessibility
  text (MuPDF text per page, exposed as `text` semantics so TalkBack can read it); pins "Comment by Mei, 2
  replies"; tools "Pen, blue, medium, selected"; the page pill is a polite live region (on page change only); the
  chrome toggle is a custom action "Show controls". Text selection works with TalkBack's text navigation.
- Keyboard (tablets): every action reachable; focus ring 2 dp `primary` inset 2; shortcuts per the spec, plus Space
  / Shift+Space page down/up, Home/End.
- Respect "Remove animations", bold text, high contrast text (→ `contrastDark`), and "Color correction" (ink
  colours have names in TalkBack and in the tray's tooltips).

## 27. Launcher icon

The desktop icon's design on Android's adaptive grid: the saturated blue page with a folded corner and a second
page behind it, white **深圳** over a thin rule and **PDF**, on the warm peach backdrop. Preview
`docs/design/launcher-icon.png` (full layer with the 66 dp safe circle, circle mask, squircle mask, themed
monochrome, 48 and 27 px).

Files, ready to copy into `app/src/main/res/` (generated by `docs/design/icon/make_icon.py` from the OFL fonts
Source Han Sans Bold and Noto Sans Bold, glyphs converted to paths, so no font ships):

| File | Goes to |
|---|---|
| `icon/ic_launcher_foreground.xml` | `drawable/ic_launcher_foreground.xml` |
| `icon/ic_launcher_background.xml` | `drawable/ic_launcher_background.xml` |
| `icon/ic_launcher_monochrome.xml` | `drawable/ic_launcher_monochrome.xml` (Android 13 themed icons) |
| `icon/ic_launcher.xml` | `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml` |

Geometry (108 × 108 viewport): page 39 × 52 at (34.5, 27.5), corner radius 4.7, fold 10; rear page offset
(+1.6, +1.2) `#004ABE`; soft shadow offset (+1.2, +2.4) `#0C469B` @ 18 %; page gradient top → bottom `#1897FF` →
`#046FF4` → `#004FD7`; fold `#198EFC` → `#6ACCFF`; 深圳 em 13.6 centred at y 49; rule y 57.1, 26 wide, `#CBEBFF`
@ 55 %; PDF em 9.6 centred at y 64.2; backdrop gradient (0,0) → (108,108) `#FFFDFA` → `#FFEBD3` (46 %) →
`#FFAE5E`. Everything sits in the 66 dp safe circle. The monochrome layer is the page silhouette with the letters
cut out. Test builds (`-PidSuffix`) keep the same icon (the label tells them apart).

Notification small icon (`ic_stat_szpdf`, 24 dp, white): the page silhouette with the fold, no letters.
