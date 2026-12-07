// Shared pieces for the mockups (made-up sample content).
const STATUS = `<div class="statusbar" style="background:var(--surface)"><span>9:41</span><span><span class="ms fill">wifi</span><span class="ms fill">battery_full</span></span></div>`;
const LAMP = `<svg width="300" height="110" viewBox="0 0 360 120"><ellipse cx="90" cy="108" rx="44" ry="8" fill="#e6ebf2" stroke="#222"/><line x1="90" y1="106" x2="130" y2="40" stroke="#222" stroke-width="2"/><line x1="130" y1="40" x2="200" y2="18" stroke="#222" stroke-width="2"/><circle cx="130" cy="40" r="5" fill="#2F7FE6"/><circle cx="200" cy="18" r="5" fill="#2F7FE6"/><polygon points="200,18 240,30 214,52" fill="#2F7FE6"/></svg>`;
function guidePage(w, h, opts = {}) {
  return `<div class="pg" style="width:${w}px;height:${h}px">
    <div class="band"><h1>Desk Lamp Assembly Guide</h1><div class="sub">Model DL-2 · Sample kit instructions</div></div>
    <div class="body">
      <h2>3. Join the arms</h2>
      <p>Slide a friction washer onto each hinge pin before you push it through the arm joint. <span class="${opts.cmt ? 'hl c' : ''}">Tighten each hinge pin until the arm holds its position</span>, then back it off a quarter turn so it still moves by hand.</p>
      <p><span class="${opts.hl ? 'hl y' : ''}">The cable runs inside the lower arm.</span> Feed it through before fitting the base, or you will have to take the arm apart again.</p>
      <h2>4. Attach the shade</h2>
      <p>Hold the shade with its opening facing down and screw it onto the upper arm until it stops. <span class="${opts.ink ? 'hl y INKHL' : ''}">Do not force it past the stop.</span></p>
      <span class="LAMP" style="display:inline-block">${LAMP}</span>
      <p>Check that the lamp holds its position at full reach before using it.</p>
    </div>
    <div class="foot"><span>Sample document. All names and figures are made up.</span><span>Page 4 of 48</span></div>
  </div>`;
}
function formPage(w, h, v = ['', '', ''], focus = -1) {
  return `<div class="pg" style="width:${w}px;height:${h}px;font-size:9px">
    <div class="band" style="background:#26A269"><h1>Supplier agreement</h1><div class="sub">Sample form · Made-up company</div></div>
    <div class="body" style="line-height:14px">
      <h2>1. Your company</h2>
      ${[['Company name', v[0]], ['Contact person', v[1]], ['Email', v[2]]].map(([l, val], i) => `<div style="margin-top:6px">${l}</div>
      <div class="FLD${i}" style="height:22px;margin-top:2px;position:relative;background:var(--field);box-shadow:inset 0 0 0 1px rgba(11,102,217,.4);border-radius:2px;font:13px/22px 'Helvetica Neue',Arial;color:#111;padding:0 6px;${i == focus ? 'background:#fff;box-shadow:inset 0 0 0 2px var(--primary)' : ''}">${val}${i == focus ? '<span style="display:inline-block;width:1.5px;height:15px;background:var(--primary);vertical-align:middle;margin-left:1px"></span>' : ''}${i == 0 && !val ? '<span class="req"></span>' : ''}</div>`).join('')}
      <h2>2. Terms</h2>
      <p>Payment is due 30 days after delivery. Prices are fixed for twelve months from the date below.</p>
      <div style="display:flex;gap:16px;margin:6px 0"><span>${v[3] ? '☑' : '☐'} Monthly invoice</span><span>☐ Per delivery</span></div>
      <h2>3. Signature</h2>
      <div style="display:flex;gap:20px;margin-top:58px"><div style="flex:1;border-top:1px solid #333;padding-top:2px">Signature</div><div style="width:110px;border-top:1px solid #333;padding-top:2px">Date</div></div>
    </div>
    <div class="foot"><span>Sample document. All names and figures are made up.</span><span>Page 1 of 2</span></div>
  </div>`;
}
const KEYBOARD = `<div class="kbd">${["qwertyuiop", "asdfghjkl", "zxcvbnm"].map(r => `<div class="krow">${[...r].map(c => `<div class="k">${c}</div>`).join("")}</div>`).join("")}
  <div class="krow"><div class="k" style="width:60px;font-size:14px">?123</div><div class="k" style="width:200px"></div><div class="k" style="width:60px">⏎</div></div></div>`;
document.querySelectorAll('[data-fill]').forEach(el => { const t = document.getElementById(el.dataset.fill); if (t) el.appendChild(t.content.cloneNode(true)); });
