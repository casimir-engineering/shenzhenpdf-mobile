"""Build the adaptive launcher icon (vector drawables + an SVG preview) from glyph outlines.

python3 docs/design/icon/make_icon.py   (needs fontTools; fonts are OFL: Source Han Sans Bold, Noto Sans Bold)
Font paths can be overridden with SZ_CJK_FONT / SZ_LATIN_FONT.
Writes ic_launcher_foreground.xml, ic_launcher_background.xml, ic_launcher_monochrome.xml, ic_launcher.xml,
preview.svg beside this file. 108 x 108 viewport; everything that matters sits inside the 66 dp safe circle.
"""
import os, pathlib
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen

HERE = pathlib.Path(__file__).resolve().parent
CJK = os.environ.get("SZ_CJK_FONT", "/Applications/BambuStudio.app/Contents/Resources/fonts/SourceHanSansJP-Bold.otf")
LAT = os.environ.get("SZ_LATIN_FONT", "/Applications/Stratos.app/Contents/Resources/share/cura/resources/themes/Stratos/fonts/noto-sans/NotoSans-Bold.ttf")

def text_path(font_file, text, cx, cy_mid, size, tracking=0.0, center_on="ink"):
    """SVG path for `text`, ink box centred on (cx, cy_mid), em = size dp."""
    f = TTFont(font_file, fontNumber=0)
    gs, cmap, hmtx = f.getGlyphSet(), f.getBestCmap(), f["hmtx"]
    upm = f["head"].unitsPerEm
    s = size / upm
    # measure ink bounds at origin
    def draw(pen_factory, ox, oy):
        x = 0.0
        for ch in text:
            g = cmap[ord(ch)]
            gs[g].draw(pen_factory(x))
            x += hmtx[g][0] + tracking * upm
    bp = BoundsPen(gs)
    draw(lambda x: TransformPen(bp, (1, 0, 0, 1, x, 0)), 0, 0)
    x0, y0, x1, y1 = bp.bounds
    ox = cx - (x0 + x1) / 2 * s
    oy = cy_mid + (y0 + y1) / 2 * s           # y flips
    sp = SVGPathPen(gs, ntos=lambda v: f"{v:.2f}".rstrip("0").rstrip("."))
    draw(lambda x: TransformPen(sp, (s, 0, 0, -s, ox + x * s, oy)), 0, 0)
    return sp.getCommands()

# Document: 39 x 52, folded corner 10, corner radius 4.7 (the desktop icon's proportions).
X, Y, W, H, R, F = 34.5, 27.5, 39.0, 52.0, 4.7, 10.0
def doc(dx=0.0, dy=0.0):
    x, y = X + dx, Y + dy
    k = R * 0.45
    return (f"M{x+R:.2f},{y+H:.2f} L{x+W-R:.2f},{y+H:.2f} C{x+W-k:.2f},{y+H:.2f} {x+W:.2f},{y+H-k:.2f} {x+W:.2f},{y+H-R:.2f} "
            f"L{x+W:.2f},{y+F:.2f} L{x+W-F:.2f},{y:.2f} L{x+R:.2f},{y:.2f} C{x+k:.2f},{y:.2f} {x:.2f},{y+k:.2f} {x:.2f},{y+R:.2f} "
            f"L{x:.2f},{y+H-R:.2f} C{x:.2f},{y+H-k:.2f} {x+k:.2f},{y+H:.2f} {x+R:.2f},{y+H:.2f} Z")
FOLD = f"M{X+W-F:.2f},{Y:.2f} L{X+W-F:.2f},{Y+F-1.2:.2f} Q{X+W-F:.2f},{Y+F:.2f} {X+W-F+1.2:.2f},{Y+F:.2f} L{X+W:.2f},{Y+F:.2f} Z"
CX = X + W / 2
HANZI = text_path(CJK, "深圳", CX, 49.0, 13.6, tracking=0.0)
LATIN = text_path(LAT, "PDF", CX, 64.2, 9.6, tracking=0.04)
RULE = f"M{CX-13:.2f},57.1 L{CX+13:.2f},57.1"

def grad(x1, y1, x2, y2, stops):
    s = "".join(f'\n                <item android:offset="{o}" android:color="{c}"/>' for o, c in stops)
    return (f'\n        <aapt:attr name="android:fillColor">\n            <gradient android:type="linear" android:startX="{x1}" '
            f'android:startY="{y1}" android:endX="{x2}" android:endY="{y2}">{s}\n            </gradient>\n        </aapt:attr>')

VD = ('<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"\n'
      '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n{}\n</vector>\n')
def p(d, fill=None, g=None, extra=""):
    if g: return f'    <path android:pathData="{d}"{extra}>{g}\n    </path>'
    return f'    <path android:pathData="{d}" android:fillColor="{fill}"{extra}/>'

fg = "\n".join([
    p(doc(1.2, 2.4), "#2E0C469B"),                       # soft cast shadow (18 % navy)
    p(doc(1.6, 1.2), "#FF004ABE"),                       # rear page
    p(doc(), g=grad(CX, Y, CX + 6, Y + H, [(0, "#FF1897FF"), (0.5, "#FF046FF4"), (1, "#FF004FD7")])),
    p(FOLD, g=grad(X + W - F, Y + F, X + W - F / 2, Y + F / 2, [(0, "#FF198EFC"), (1, "#FF6ACCFF")])),
    f'    <path android:pathData="{RULE}" android:strokeColor="#8CCBEBFF" android:strokeWidth="0.45" android:strokeLineCap="round"/>',
    p(HANZI, "#FFFFFFFF"),
    p(LATIN, "#FFFFFFFF"),
])
bg = p("M0,0 H108 V108 H0 Z", g=grad(0, 0, 108, 108, [(0, "#FFFFFDFA"), (0.46, "#FFFFEBD3"), (1, "#FFFFAE5E")]))
mono = (f'    <path android:pathData="{doc()} {HANZI} {LATIN}" android:fillColor="#FF000000" android:fillType="evenOdd"/>')
(HERE / "ic_launcher_foreground.xml").write_text(VD.format(fg))
(HERE / "ic_launcher_background.xml").write_text(VD.format(bg))
(HERE / "ic_launcher_monochrome.xml").write_text(VD.format(mono))
(HERE / "ic_launcher.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
    '    <background android:drawable="@drawable/ic_launcher_background"/>\n'
    '    <foreground android:drawable="@drawable/ic_launcher_foreground"/>\n'
    '    <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>\n</adaptive-icon>\n')

# SVG preview: full layer, circle mask, squircle mask, themed (monochrome), small size.
def svg_layers(mask_id):
    return f'''<g clip-path="url(#{mask_id})">
  <rect width="108" height="108" fill="url(#bg)"/>
  <path d="{doc(1.2, 2.4)}" fill="#0C469B" fill-opacity=".18"/>
  <path d="{doc(1.6, 1.2)}" fill="#004ABE"/>
  <path d="{doc()}" fill="url(#page)"/>
  <path d="{FOLD}" fill="url(#fold)"/>
  <path d="{RULE}" stroke="#CBEBFF" stroke-opacity=".55" stroke-width=".45" stroke-linecap="round"/>
  <path d="{HANZI}" fill="#fff"/><path d="{LATIN}" fill="#fff"/></g>'''
svg = f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 130" width="1200" height="260">
<defs>
 <linearGradient id="bg" x1="0" y1="0" x2="108" y2="108" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#FFFDFA"/><stop offset=".46" stop-color="#FFEBD3"/><stop offset="1" stop-color="#FFAE5E"/></linearGradient>
 <linearGradient id="page" x1="{CX}" y1="{Y}" x2="{CX+6}" y2="{Y+H}" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#1897FF"/><stop offset=".5" stop-color="#046FF4"/><stop offset="1" stop-color="#004FD7"/></linearGradient>
 <linearGradient id="fold" x1="{X+W-F}" y1="{Y+F}" x2="{X+W-F/2}" y2="{Y+F/2}" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#198EFC"/><stop offset="1" stop-color="#6ACCFF"/></linearGradient>
 <clipPath id="full"><rect width="108" height="108"/></clipPath>
 <clipPath id="circle"><circle cx="54" cy="54" r="36"/></clipPath>
 <clipPath id="squircle"><rect x="18" y="18" width="72" height="72" rx="20"/></clipPath>
 <clipPath id="mcircle"><circle cx="54" cy="54" r="36"/></clipPath>
</defs>
<g transform="translate(6,11)">{svg_layers("full")}<circle cx="54" cy="54" r="33" fill="none" stroke="#000" stroke-opacity=".35" stroke-dasharray="2 2" stroke-width=".5"/></g>
<g transform="translate(110,11)">{svg_layers("circle")}</g>
<g transform="translate(214,11)">{svg_layers("squircle")}</g>
<g transform="translate(318,11)"><g clip-path="url(#mcircle)"><rect width="108" height="108" fill="#D7E3F7"/>
  <path d="{doc()} {HANZI} {LATIN}" fill="#0B3E7A" fill-rule="evenodd"/></g></g>
<g transform="translate(440,40) scale(.45)">{svg_layers("circle")}</g>
<g transform="translate(500,52) scale(.25)">{svg_layers("circle")}</g>
</svg>'''
(HERE / "preview.svg").write_text(svg)
print("ok", len(HANZI), len(LATIN))
