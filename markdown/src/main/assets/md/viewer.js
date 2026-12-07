/* ShenzhenPDF Markdown and text viewer page. Kotlin drives it through window.Viewer; it reports back through
 * the SZNative bridge. Every block carries data-line (1-based source line) so places can be named and found. */
'use strict';
(function () {
  const N = window.SZNative || {
    ready() {}, outline() {}, position() {}, selection() {}, link() {}, commentTap() {}, log() {},
    scrolled() {}, tapped() {},
  };
  const content = document.getElementById('content');
  const state = {
    kind: 'markdown', lang: '', dark: false, headings: [], comments: [], search: [], current: -1,
    mermaidLoaded: false, rendered: false, padTop: 16,
  };

  // ---------- Markdown ----------
  const md = window.markdownit({ html: true, linkify: true, typographer: false, highlight: null });
  md.use(window.markdownitFootnote);
  md.use(window.markdownitTaskLists, { enabled: false, label: true });
  md.use(window.markdownItAnchor, { slugify: slugify, tabIndex: false });
  md.use(window.texmath, { engine: window.katex, delimiters: ['dollars', 'brackets'], katexOptions: { throwOnError: false } });

  function slugify(s) {
    return String(s).trim().toLowerCase().replace(/[^\p{L}\p{N}\s-]/gu, '').replace(/\s+/g, '-');
  }

  // Source line on every block that has one.
  md.core.ruler.push('sz_lines', function (st) {
    for (const t of st.tokens) {
      if (t.map && t.block && t.nesting >= 0 && t.type !== 'inline') t.attrSet('data-line', String(t.map[0] + 1));
    }
  });
  const esc = md.utils.escapeHtml;
  md.renderer.rules.fence = function (tokens, idx) {
    const t = tokens[idx];
    const info = (t.info || '').trim().split(/\s+/)[0].toLowerCase();
    const line = t.map ? t.map[0] + 1 : '';
    if (info === 'mermaid') return '<div class="mermaid pending" data-line="' + line + '">' + esc(t.content) + '</div>\n';
    let body;
    try {
      body = info && hljs.getLanguage(info) ? hljs.highlight(t.content, { language: info, ignoreIllegals: true }).value
        : esc(t.content);
    } catch (e) { body = esc(t.content); }
    return '<pre class="code" data-line="' + line + '"><code class="hljs' + (info ? ' language-' + esc(info) : '') +
      '">' + body + '</code></pre>\n';
  };
  for (const name of ['math_block', 'math_block_eqno']) {
    const orig = md.renderer.rules[name];
    if (!orig) continue;
    md.renderer.rules[name] = function (tokens, idx, o, env, slf) {
      const t = tokens[idx];
      return '<div class="math" data-line="' + (t.map ? t.map[0] + 1 : '') + '">' + orig(tokens, idx, o, env, slf) + '</div>';
    };
  }

  // Front matter is not shown; blank lines keep the line numbers right.
  function stripFrontMatter(src) {
    const m = /^---[ \t]*\r?\n[\s\S]*?\r?\n(---|\.\.\.)[ \t]*(\r?\n|$)/.exec(src);
    if (!m) return src;
    return m[0].replace(/[^\n]/g, '') + src.slice(m[0].length);
  }

  const purifyConfig = {
    ADD_ATTR: ['data-line', 'target'], ADD_TAGS: ['eq', 'eqn', 'section'],
    FORBID_TAGS: ['style', 'form', 'iframe', 'object', 'embed'], ALLOW_DATA_ATTR: true,
  };

  function renderMarkdown(src) {
    const html = md.render(stripFrontMatter(src));
    content.innerHTML = DOMPurify.sanitize(html, purifyConfig);
    // Tables fill the column and scroll sideways on their own when wider.
    for (const t of content.querySelectorAll('table')) {
      const box = document.createElement('div');
      box.className = 'table';
      t.parentNode.insertBefore(box, t);
      box.appendChild(t);
    }
    for (const cb of content.querySelectorAll('input')) {
      if (cb.type !== 'checkbox') cb.remove(); else { cb.disabled = false; cb.tabIndex = -1; cb.addEventListener('click', e => e.preventDefault()); }
    }
    const mer = content.querySelectorAll('.mermaid');
    if (mer.length) runMermaid(mer);
  }

  // ---------- Plain text and code ----------
  function renderText(src, lang) {
    let html;
    const big = src.length > 400000;
    try {
      if (!big && lang && hljs.getLanguage(lang)) html = hljs.highlight(src, { language: lang, ignoreIllegals: true }).value;
    } catch (e) { html = null; }
    if (html == null) html = md.utils.escapeHtml(src);
    const lines = splitHighlighted(html);
    if (lines.length > 1 && lines[lines.length - 1] === '') lines.pop();
    const out = new Array(lines.length);
    for (let i = 0; i < lines.length; i++) out[i] = '<span class="ln" data-line="' + (i + 1) + '">' + lines[i] + '\n</span>';
    content.innerHTML = '<pre class="source"><code class="hljs">' + out.join('') + '</code></pre>';
  }

  // Splits highlight.js HTML into lines, closing and reopening spans that cross a line end.
  function splitHighlighted(html) {
    const lines = [];
    const stack = [];
    let cur = '';
    const re = /<span[^>]*>|<\/span>|\n|[^<\n]+/g;
    let m;
    while ((m = re.exec(html))) {
      const s = m[0];
      if (s === '\n') {
        lines.push(cur + '</span>'.repeat(stack.length));
        cur = stack.join('');
      } else if (s.startsWith('<span')) { stack.push(s); cur += s; }
      else if (s === '</span>') { stack.pop(); cur += s; }
      else cur += s;
    }
    lines.push(cur);
    return lines;
  }

  // ---------- Mermaid (loaded only when needed) ----------
  function runMermaid(nodes) {
    const go = () => {
      try {
        mermaid.initialize({ startOnLoad: false, securityLevel: 'strict', theme: state.dark ? 'dark' : 'default',
          fontFamily: 'Roboto, sans-serif' });
        for (const n of nodes) { n.removeAttribute('data-processed'); }
        mermaid.run({ nodes: Array.from(nodes), suppressErrors: true }).then(() => {
          for (const n of nodes) n.classList.remove('pending');
          afterLayout();
        }).catch(() => {});
      } catch (e) { N.log('mermaid ' + e); }
    };
    if (state.mermaidLoaded) return go();
    const s = document.createElement('script');
    s.src = '/assets/md/vendor/mermaid.min.js';
    s.onload = () => { state.mermaidLoaded = true; go(); };
    document.head.appendChild(s);
  }

  // ---------- Rendering and reloads ----------
  function render(src, kind, lang, keepPlace) {
    const place = keepPlace && state.rendered ? currentPlace() : null;
    state.kind = kind; state.lang = lang; state.source = src;
    document.body.classList.toggle('text', kind === 'text');
    clearSearchMarks(); state.search = []; state.current = -1;
    if (kind === 'text') renderText(src, lang); else renderMarkdown(src);
    state.rendered = true;
    collectHeadings();
    applyComments();
    if (place) restorePlace(place);
    afterLayout();
    N.ready();
  }

  function afterLayout() { reportPosition(); }

  function collectHeadings() {
    state.headings = [];
    if (state.kind !== 'markdown') { N.outline('[]'); return; }
    for (const h of content.querySelectorAll('h1,h2,h3,h4,h5,h6')) {
      if (h.closest('.footnotes')) continue;
      state.headings.push({ el: h, level: +h.tagName[1], title: h.textContent.trim(), line: +(h.dataset.line || 0) });
    }
    N.outline(JSON.stringify(state.headings.map(h => ({ title: h.title, level: h.level, line: h.line }))));
  }

  // Headings above a node, outermost first.
  function headingPathAt(node) {
    const path = [];
    for (const h of state.headings) {
      const pos = h.el.compareDocumentPosition(node);
      if (h.el === node || h.el.contains(node) || (pos & Node.DOCUMENT_POSITION_FOLLOWING)) {
        while (path.length && path[path.length - 1].level >= h.level) path.pop();
        path.push(h);
      } else break;
    }
    return path.map(h => h.title);
  }

  function blockOf(node) {
    let el = node && node.nodeType === 1 ? node : node && node.parentElement;
    while (el && el !== content && !(el.dataset && el.dataset.line)) el = el.parentElement;
    return el && el !== content ? el : null;
  }
  function lineOf(node) { const b = blockOf(node); return b ? +b.dataset.line : null; }

  function blocks() { return content.querySelectorAll('[data-line]'); }

  // The block at the top of the screen and how far into it the screen starts.
  function topBlock() {
    let best = null;
    for (const b of blocks()) {
      const r = b.getBoundingClientRect();
      if (r.height === 0) continue;
      if (r.bottom > 1) { best = { el: b, top: r.top }; break; }
    }
    return best;
  }

  function currentPlace() {
    const t = topBlock();
    return t ? { line: +t.el.dataset.line, off: -t.top, y: window.scrollY } : { line: 1, off: 0, y: window.scrollY };
  }

  function blockForLine(line) {
    let best = null;
    for (const b of blocks()) {
      const l = +b.dataset.line;
      if (l <= line && (!best || l >= +best.dataset.line)) {
        // prefer the innermost block starting at that line
        if (!best || l > +best.dataset.line || best.contains(b)) best = b;
      }
    }
    return best;
  }

  function restorePlace(p) {
    quiet();
    const b = blockForLine(p.line);
    if (!b) { window.scrollTo(0, p.y || 0); return; }
    window.scrollTo(0, b.getBoundingClientRect().top + window.scrollY + (p.off || 0));
  }

  // ---------- Scrolling, for the app's bars ----------
  // Moves the app makes (jumps, reloads, text size) are not the person scrolling: they never hide the bars.
  let quietUntil = 0;
  function quiet() { quietUntil = performance.now() + 250; lastY = window.scrollY; }
  let lastY = 0, scrollFrame = 0;
  window.addEventListener('scroll', () => {
    if (scrollFrame) return;
    scrollFrame = requestAnimationFrame(() => {
      scrollFrame = 0;
      const y = window.scrollY;
      const dy = y - lastY;
      lastY = y;
      if (dy === 0 || performance.now() < quietUntil) return;
      const max = document.documentElement.scrollHeight - window.innerHeight;
      N.scrolled(dy, y <= 0, y >= max - 2);
    });
  }, { passive: true });

  // ---------- Position ----------
  let posTimer = 0;
  function reportPosition() {
    posTimer = 0;
    const t = topBlock();
    const max = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
    const fraction = Math.min(1, Math.max(0, window.scrollY / max));
    const line = t ? +t.el.dataset.line : 1;
    const off = t ? Math.round(-t.top) : 0;
    N.position(JSON.stringify({
      page: Math.floor(window.scrollY / Math.max(1, window.innerHeight)),
      fraction: fraction,
      headingPath: t ? headingPathAt(t.el) : [],
      line: line,
      resume: 'md:' + line + ':' + off + ':' + fraction.toFixed(4),
    }));
  }
  window.addEventListener('scroll', () => { if (!posTimer) posTimer = setTimeout(reportPosition, 150); }, { passive: true });
  window.addEventListener('resize', () => { if (!posTimer) posTimer = setTimeout(reportPosition, 150); });

  // ---------- Text index (for search, quotes and comment marks) ----------
  function textIndex() {
    const nodes = [];
    let text = '';
    const walker = document.createTreeWalker(content, NodeFilter.SHOW_TEXT, {
      acceptNode(n) {
        const p = n.parentElement;
        if (!p || p.closest('.katex-mathml, svg, script, style, .mermaid')) return NodeFilter.FILTER_REJECT;
        return NodeFilter.FILTER_ACCEPT;
      },
    });
    let n, last = null;
    while ((n = walker.nextNode())) {
      const blk = n.parentElement.closest(BLOCKS);
      if (blk !== last && text.length) text += SEP;
      last = blk;
      nodes.push({ node: n, start: text.length });
      text += n.data;
    }
    return { nodes, text };
  }
  const SEP = '\u2029';
  const BLOCKS = 'p,li,td,th,h1,h2,h3,h4,h5,h6,pre,blockquote,dt,dd,figcaption,.ln,.math,div';
  // Text before / after an offset, within its own block, whitespace collapsed.
  function ctxBefore(text, pos, n) {
    let s = text.slice(Math.max(0, pos - n), pos);
    const i = s.lastIndexOf(SEP);
    if (i >= 0) s = s.slice(i + 1);
    return s.replace(/\s+/g, ' ').trimStart();
  }
  function ctxAfter(text, pos, n) {
    let s = text.slice(pos, pos + n);
    const i = s.indexOf(SEP);
    if (i >= 0) s = s.slice(0, i);
    return s.replace(/\s+/g, ' ').trimEnd();
  }

  function escapeRe(s) { return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'); }
  function phraseRe(q, flags) {
    const words = q.trim().split(/\s+/).filter(Boolean).map(escapeRe);
    return words.length ? new RegExp(words.join('\\s+'), flags) : null;
  }

  function findAll(idx, re, limit) {
    const out = [];
    let m;
    re.lastIndex = 0;
    while ((m = re.exec(idx.text)) && out.length < limit) {
      if (m[0].length === 0) { re.lastIndex++; continue; }
      out.push({ start: m.index, end: m.index + m[0].length });
    }
    return out;
  }

  function nodeAt(idx, pos) {
    let lo = 0, hi = idx.nodes.length - 1;
    while (lo < hi) {
      const mid = (lo + hi + 1) >> 1;
      if (idx.nodes[mid].start <= pos) lo = mid; else hi = mid - 1;
    }
    return idx.nodes[lo];
  }

  // Wraps text [start, end) in <mark> elements; returns them.
  function wrap(idx, start, end, cls, attrs) {
    const marks = [];
    const pieces = [];
    for (let i = idx.nodes.indexOf(nodeAt(idx, start)); i < idx.nodes.length; i++) {
      const e = idx.nodes[i];
      const s = e.start, eEnd = e.start + e.node.data.length;
      if (s >= end) break;
      const a = Math.max(start, s) - s, b = Math.min(end, eEnd) - s;
      if (b > a) pieces.push({ node: e.node, a, b });
    }
    for (const p of pieces) {
      let node = p.node;
      if (p.b < node.data.length) node.splitText(p.b);
      if (p.a > 0) node = node.splitText(p.a);
      const mark = document.createElement('mark');
      mark.className = cls;
      if (attrs) for (const k in attrs) mark.setAttribute(k, attrs[k]);
      node.parentNode.insertBefore(mark, node);
      mark.appendChild(node);
      marks.push(mark);
    }
    return marks;
  }

  function unwrap(selector) {
    const parents = new Set();
    for (const m of content.querySelectorAll(selector)) {
      const p = m.parentNode;
      while (m.firstChild) p.insertBefore(m.firstChild, m);
      p.removeChild(m);
      parents.add(p);
    }
    for (const p of parents) p.normalize();
  }

  function nearestToLine(idx, matches, line) {
    if (!matches.length) return null;
    if (!line) return matches[0];
    let best = matches[0], bestD = Infinity;
    for (const m of matches) {
      const l = lineOf(nodeAt(idx, m.start).node) || 0;
      const d = Math.abs(l - line);
      if (d < bestD) { best = m; bestD = d; }
    }
    return best;
  }

  // ---------- Search ----------
  function clearSearchMarks() { unwrap('mark.sz-search'); }

  function search(query, matchCase) {
    clearSearchMarks();
    state.search = []; state.current = -1;
    const re = phraseRe(query, matchCase ? 'g' : 'gi');
    if (!re) return '[]';
    const idx = textIndex();
    const found = findAll(idx, re, 2000);
    const results = [];
    // Wrap from the end so earlier offsets stay valid.
    const marks = new Array(found.length);
    for (let i = found.length - 1; i >= 0; i--) {
      const f = found[i];
      const node = nodeAt(idx, f.start).node;
      const before = ctxBefore(idx.text, f.start, 50);
      const match = idx.text.slice(f.start, f.end).replace(/\s+/g, ' ');
      const after = ctxAfter(idx.text, f.end, 70);
      const path = headingPathAt(node);
      results[i] = {
        context: before + match + after, matchStart: before.length, matchEnd: before.length + match.length,
        heading: path.length ? path[path.length - 1] : null, line: lineOf(node),
      };
      marks[i] = wrap(idx, f.start, f.end, 'sz-search');
    }
    state.search = marks;
    return JSON.stringify(results);
  }

  function showSearchResult(i) {
    for (const m of content.querySelectorAll('mark.sz-search.current')) m.classList.remove('current');
    const marks = state.search[i];
    if (!marks || !marks.length) return;
    state.current = i;
    for (const m of marks) m.classList.add('current');
    scrollToEl(marks[0], true);
  }

  function clearSearch() { clearSearchMarks(); state.search = []; state.current = -1; }

  // ---------- Going places ----------
  function scrollToEl(el, center) {
    const r = el.getBoundingClientRect();
    // Headings land just under the app's top bars, never behind them.
    const y = r.top + window.scrollY - (center ? window.innerHeight / 3 : state.padTop - 4);
    quiet();
    window.scrollTo({ top: Math.max(0, y), behavior: 'auto' });
    setTimeout(reportPosition, 60);
  }

  function flashBlock(el) {
    el.classList.add('sz-flash-block');
    setTimeout(() => el.classList.add('sz-fade'), 900);
    setTimeout(() => el.classList.remove('sz-flash-block', 'sz-fade'), 1700);
  }

  function goToLine(line, highlight) {
    const b = blockForLine(line);
    if (!b) return false;
    scrollToEl(b, false);
    if (highlight) flashBlock(b);
    return true;
  }

  function words(s) { return s.toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(Boolean); }
  function goToHeading(text, highlight) {
    const q = words(text);
    if (!q.length) return false;
    for (const h of state.headings) {
      const w = words(h.title);
      let j = 0;
      for (const x of w) if (j < q.length && x === q[j]) j++;
      if (j === q.length) { scrollToEl(h.el, false); if (highlight) flashBlock(h.el); return true; }
    }
    const slug = slugify(text);
    const el = document.getElementById(slug) || document.getElementById(decodeURIComponent(text));
    if (el) { scrollToEl(el, false); if (highlight) flashBlock(el); return true; }
    return false;
  }

  function goToQuote(text, occurrence, highlight, line) {
    const re = phraseRe(text, 'gi');
    if (!re) return false;
    const idx = textIndex();
    const found = findAll(idx, re, 500);
    const f = line ? nearestToLine(idx, found, line) : found[Math.min(occurrence || 0, found.length - 1)];
    if (!f) return false;
    if (!highlight) { scrollToEl(nodeAt(idx, f.start).node.parentElement, true); return true; }
    unwrap('mark.sz-flash');
    const marks = wrap(textIndex(), f.start, f.end, 'sz-flash');
    if (marks.length) scrollToEl(marks[0], true);
    setTimeout(() => marks.forEach(m => m.classList.add('sz-fade')), 1300);
    setTimeout(() => unwrap('mark.sz-flash'), 2100);
    return true;
  }

  function resume(token) {
    const p = String(token).split(':');
    if (p[0] !== 'md') return false;
    const line = +p[1] || 1, off = +p[2] || 0;
    quiet();
    const b = blockForLine(line);
    if (b) window.scrollTo(0, b.getBoundingClientRect().top + window.scrollY + off);
    else window.scrollTo(0, (+p[3] || 0) * (document.documentElement.scrollHeight - window.innerHeight));
    setTimeout(reportPosition, 60);
    return true;
  }

  // ---------- Links ----------
  document.addEventListener('click', (e) => {
    const cm = e.target.closest && e.target.closest('mark.sz-comment');
    const a = e.target.closest && e.target.closest('a[href]');
    if (a) {
      e.preventDefault();
      const href = a.getAttribute('href');
      if (href.startsWith('#')) {
        const id = decodeURIComponent(href.slice(1));
        const el = document.getElementById(id) || document.getElementsByName(id)[0];
        if (el) scrollToEl(el, false);
        return;
      }
      N.link(a.href);
      return;
    }
    if (cm) { if (!hasSelection() && !selAtTouch) N.commentTap(cm.getAttribute('data-cid')); return; }
    // A plain tap on the page: the app shows or hides its bars. Not the tap that ends a selection.
    if (selAtTouch || hasSelection() || performance.now() - selClearedAt < 600) return;
    if (e.target.closest && e.target.closest('input, summary, .katex, .mermaid svg a')) return;
    N.tapped();
  });
  let selAtTouch = false, selClearedAt = 0, hadSel = false;
  document.addEventListener('touchstart', () => { selAtTouch = hasSelection(); }, { passive: true, capture: true });

  // ---------- Selection ----------
  function hasSelection() { const s = getSelection(); return s && !s.isCollapsed && s.toString().trim() !== ''; }
  let selTimer = 0;
  document.addEventListener('selectionchange', () => {
    const now = hasSelection();
    if (hadSel && !now) selClearedAt = performance.now();
    hadSel = now;
    clearTimeout(selTimer);
    selTimer = setTimeout(reportSelection, 180);
  });
  window.addEventListener('scroll', () => { if (hasSelection()) { clearTimeout(selTimer); selTimer = setTimeout(reportSelection, 120); } }, { passive: true });

  function reportSelection() {
    const s = getSelection();
    if (!hasSelection() || !content.contains(s.anchorNode)) { N.selection(''); return; }
    const range = s.getRangeAt(0);
    const text = s.toString().replace(/ /g, ' ').trim();
    const idx = textIndex();
    let start = -1, end = -1;
    for (const e of idx.nodes) {
      if (e.node === range.startContainer) start = e.start + range.startOffset;
      if (e.node === range.endContainer) end = e.start + range.endOffset;
    }
    const before = start >= 0 ? ctxBefore(idx.text, start, 60) : '';
    const after = end >= 0 ? ctxAfter(idx.text, end, 60) : '';
    const rects = range.getClientRects();
    const first = rects.length ? rects[0] : range.getBoundingClientRect();
    const last = rects.length ? rects[rects.length - 1] : first;
    const all = range.getBoundingClientRect();
    N.selection(JSON.stringify({
      text: text, line: lineOf(range.startContainer), headingPath: headingPathAt(range.startContainer),
      before: before, after: after,
      rect: { left: all.left, top: first.top, right: all.right, bottom: last.bottom },
      vw: window.innerWidth, vh: window.innerHeight,
    }));
  }

  function clearSelection() { const s = getSelection(); if (s) s.removeAllRanges(); }

  // Selects the section around the selection (from its heading to the next heading of the same or a higher
  // level), or the whole document when it has no headings.
  function selectSection() {
    const s = getSelection();
    const at = s && s.rangeCount ? s.getRangeAt(0).startContainer : content.firstChild;
    const range = document.createRange();
    let start = null, end = null;
    if (state.headings.length) {
      let i = -1;
      for (let k = 0; k < state.headings.length; k++) {
        const h = state.headings[k].el;
        if (h === at || h.contains(at) || (h.compareDocumentPosition(at) & Node.DOCUMENT_POSITION_FOLLOWING)) i = k; else break;
      }
      if (i >= 0) {
        start = state.headings[i].el;
        for (let k = i + 1; k < state.headings.length; k++) {
          if (state.headings[k].level <= state.headings[i].level) { end = state.headings[k].el; break; }
        }
      } else end = state.headings[0].el;
    }
    if (start) range.setStartBefore(start); else range.setStart(content, 0);
    if (end) range.setEndBefore(end); else range.setEnd(content, content.childNodes.length);
    s.removeAllRanges();
    s.addRange(range);
  }

  // ---------- Comments ----------
  function applyComments() {
    unwrap('mark.sz-comment');
    const list = state.comments || [];
    for (const c of list) {
      if (!c.quote) continue;
      const re = phraseRe(c.quote, 'gi');
      if (!re) continue;
      const idx = textIndex();
      const f = nearestToLine(idx, findAll(idx, re, 300), c.line);
      if (f) wrap(idx, f.start, f.end, 'sz-comment', { 'data-cid': c.id });
    }
  }

  // ---------- Text of a screenful ----------
  function screenText(i) {
    const top = i * window.innerHeight, bottom = top + window.innerHeight;
    const out = [];
    for (const b of blocks()) {
      if (b.parentElement && blockOf(b.parentElement)) continue; // outermost blocks only
      const r = b.getBoundingClientRect();
      const y = r.top + window.scrollY;
      if (y + r.height > top && y < bottom) out.push(b.innerText);
    }
    return out.join('\n\n');
  }

  // The app's theme: colours (CSS colours by variable name), dark, eink, text size and the room its bars take.
  function setTheme(t) {
    const dark = !!t.dark;
    const changed = dark !== state.dark;
    state.dark = dark;
    const root = document.documentElement;
    root.classList.toggle('dark', dark);
    root.classList.toggle('eink', !!t.eink);
    document.getElementById('hljs-light').disabled = dark || !!t.eink;
    document.getElementById('hljs-dark').disabled = !dark || !!t.eink;
    const place = state.rendered ? currentPlace() : null;
    for (const k in t.colors) root.style.setProperty('--' + k, t.colors[k]);
    root.style.setProperty('--fs', t.fontPx + 'px');
    root.style.setProperty('--mono-fs', (t.fontPx * 14 / 17).toFixed(2) + 'px');
    root.style.setProperty('--pad-x', t.padX + 'px');
    root.style.setProperty('--pad-top', t.padTop + 'px');
    state.padTop = t.padTop;
    root.style.setProperty('--pad-bottom', t.padBottom + 'px');
    if (place) restorePlace(place);
    if (changed && state.rendered && state.kind === 'markdown' && content.querySelector('.mermaid')) {
      const place = currentPlace();
      renderMarkdown(state.source); collectHeadings(); applyComments(); restorePlace(place);
    }
  }

  window.Viewer = {
    render: (src, kind, lang, keep) => render(src, kind, lang, keep),
    setTheme: (json) => setTheme(JSON.parse(json)),
    selectSection: selectSection,
    search: search,
    showSearchResult: showSearchResult,
    clearSearch: clearSearch,
    goToLine: goToLine,
    goToHeading: goToHeading,
    goToQuote: goToQuote,
    resume: resume,
    clearSelection: clearSelection,
    setComments: (json) => { state.comments = JSON.parse(json); if (state.rendered) applyComments(); },
    screenText: screenText,
    scrollY: () => window.scrollY,
    scrollTo: (y) => window.scrollTo(0, y),
  };
  N.log('page loaded');
})();
