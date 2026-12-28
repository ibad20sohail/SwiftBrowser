'use strict';

// 3.4.0: "Save offline": writes the page as it is on screen into one HTML file, with its pictures, styles
// and fonts inside, and sends it to the app in pieces (content.js "save-page" sets __swiftSave up). The
// copy has no scripts, and its own security policy lets it load nothing from the network, so it opens
// the same with and without a connection and tells nobody it was read.
//
// The page is only read, never changed: no scrolling, no elements added. Pictures a page loads as
// you scroll are found by the addresses it keeps for them.
(function () {
  const job = window.__swiftSave;
  if (!job || job.started) { return; }
  job.started = true;

  const ONE_MAX = 6 * 1024 * 1024;     // one picture or font, in bytes
  const ALL_MAX = 32 * 1024 * 1024;    // all of them together
  const FETCH_MS = 12000;
  const AT_ONCE = 6;
  const PIECE = 256 * 1024;            // characters sent at a time
  const AHEAD = 3;                     // pieces on their way before waiting for the app
  const HTML = 'http://www.w3.org/1999/xhtml';
  const VOID = new Set(['area', 'base', 'br', 'col', 'embed', 'hr', 'img', 'input', 'link', 'meta', 'param', 'source', 'track', 'wbr']);
  const DROP = new Set(['script', 'noscript', 'template', 'object', 'embed', 'applet', 'base', 'audio', 'source', 'track', 'param', 'portal', 'link', 'meta']);
  // Can have a shadow root of the page's own (never the engine's own ones, as a video's controls).
  const HOSTS = new Set(['article', 'aside', 'blockquote', 'body', 'div', 'footer', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'header', 'main', 'nav', 'p', 'section', 'span']);

  const pageUrl = location.href.split('#')[0];
  const base = document.baseURI;
  /** What is written, in order: text, or { url } for something fetched and put there as a data: address. */
  const out = [];
  let covers = false; // something that covered the page was left out: it may scroll again

  function write(s) {
    const last = out.length - 1;
    if (last >= 0 && typeof out[last] === 'string' && out[last].length < 16384) { out[last] += s; } else { out.push(s); }
  }
  const text = s => s.replace(/[&<>\u00a0]/g, c => c === '&' ? '&amp;' : c === '<' ? '&lt;' : c === '>' ? '&gt;' : '&nbsp;');
  const attr = s => s.replace(/[&"<>\u00a0]/g, c => c === '&' ? '&amp;' : c === '"' ? '&quot;' : c === '<' ? '&lt;' : c === '>' ? '&gt;' : '&nbsp;');
  function abs(url, from) {
    try { return new URL(url, from || base).href; } catch (e) { return ''; }
  }
  const web = url => /^https?:/i.test(url);

  // ---------------------------------------------------------------- styles

  const URLS = /url\(\s*(?:"((?:[^"\\]|\\.)*)"|'((?:[^'\\]|\\.)*)'|([^)"'\s]+))\s*\)/g;
  const unescapeCss = s => s.replace(/\\([0-9a-f]{1,6})\s?|\\(.)/gi, (m, hex, c) => hex ? String.fromCodePoint(Math.min(parseInt(hex, 16), 0x10ffff)) : c);

  /** CSS text with its pictures inside ([fetching] false: without them); [put] writes in a <style> or an attribute. */
  function css(s, from, fetching, put) {
    let at = 0;
    URLS.lastIndex = 0;
    for (let m = URLS.exec(s); m; m = URLS.exec(s)) {
      const raw = unescapeCss(m[1] !== undefined ? m[1] : m[2] !== undefined ? m[2] : m[3]);
      if (raw.startsWith('#') || raw.startsWith('data:')) { continue; }
      put(s.substring(at, m.index));
      at = m.index + m[0].length;
      const url = abs(raw, from);
      const hash = url.indexOf('#');
      if (fetching && web(url)) {
        write('url(');
        out.push({ url: hash >= 0 ? url.substring(0, hash) : url });
        write((hash >= 0 ? url.substring(hash).replace(/[)"'\s<]/g, '') : '') + ')');
      } else {
        write('url(data:,)');
      }
    }
    put(s.substring(at));
  }
  // Nothing in a style may end its element early.
  const inStyle = s => write(s.replace(/<\/(?=style)/gi, '<\\/'));

  let loadedFonts = null;
  const family = s => String(s).replace(/["']/g, '').trim().toLowerCase();
  const same = (a, b, none) => (String(a || none).trim().toLowerCase()) === (String(b || none).trim().toLowerCase());

  /** Only the fonts the page has really used are kept (sites list dozens). */
  function fontUsed(rule) {
    if (!loadedFonts) {
      loadedFonts = [];
      try { document.fonts.forEach(f => { if (f.status === 'loaded') { loadedFonts.push(f); } }); } catch (e) { }
    }
    const get = n => rule.style.getPropertyValue(n);
    const weight = w => ({ normal: '400', bold: '700' })[String(w || '400').trim()] || String(w || '400').trim();
    return loadedFonts.some(f => family(f.family) === family(get('font-family')) && weight(f.weight) === weight(get('font-weight')) &&
      same(f.style, get('font-style'), 'normal') && same(f.unicodeRange, get('unicode-range') || 'U+0-10FFFF', 'U+0-10FFFF'));
  }

  function fontFace(rule, from) {
    if (!fontUsed(rule)) { return; }
    const src = rule.style.getPropertyValue('src');
    const parts = src.match(/url\([^)]*\)(?:\s*format\([^)]*\))?/g) || [];
    const best = parts.find(p => /woff2/i.test(p)) || parts[0];
    write('@font-face{');
    for (let i = 0; i < rule.style.length; i++) {
      const name = rule.style[i];
      if (name !== 'src') { inStyle(name + ':' + rule.style.getPropertyValue(name) + ';'); }
    }
    write('src:');
    if (best) { css(best, from, true, inStyle); } else { css(src, from, false, inStyle); }
    write('}\n');
  }

  function rules(list, from, fetching, depth) {
    for (const rule of list) {
      try {
        const kind = rule.constructor && rule.constructor.name;
        if (rule.type === 5) {
          if (fetching) { fontFace(rule, from); }
        } else if (rule.type === 3) {
          if (rule.styleSheet && depth < 5) {
            const media = rule.media && rule.media.mediaText;
            const layer = rule.layerName;
            if (media) { inStyle('@media ' + media + '{'); }
            if (layer !== null && layer !== undefined) { inStyle('@layer ' + layer + '{'); }
            sheet(rule.styleSheet, depth + 1);
            if (layer !== null && layer !== undefined) { write('}'); }
            if (media) { write('}\n'); }
          }
        } else if (rule.type === 10 || rule.type === 2 || kind === 'CSSNamespaceRule') {
          // @namespace and @charset mean nothing in the middle of a style.
        } else if (rule.cssRules && rule.type !== 1 && rule.type !== 7) {
          // @media, @supports, @layer, @container: the same around their rules.
          const whole = rule.cssText;
          const head = whole.substring(0, whole.indexOf('{'));
          const media = rule.type === 4 ? rule.media.mediaText : '';
          if (/^\s*print\s*$/i.test(media)) { continue; }
          inStyle(head + '{');
          rules(rule.cssRules, from, fetching && (!media || matchMedia(media).matches), depth);
          write('}\n');
        } else if (scope === document || rule.type !== 1 || (rule.cssRules && rule.cssRules.length) || applies(rule)) {
          // (Parts of a page often share one big sheet, written once for each of them: only what a part uses.)
          css(rule.cssText, from, fetching && (rule.type !== 1 || inUse(rule)), inStyle);
          write('\n');
        }
      } catch (e) { }
    }
  }

  /** Where the styles being written count: the page, or the part of it (a shadow root) that is being written. */
  let scope = document;

  /** A rule with pictures is only worth them when something on the page has it. */
  function inUse(rule) { return rule.cssText.includes('url(') && applies(rule); }

  function applies(rule) {
    if (scope !== document && /:host|::slotted/i.test(rule.selectorText)) { return true; }
    const selector = String(rule.selectorText || '').replace(/::?(before|after|marker|placeholder|selection|first-letter|first-line|hover|active|focus|focus-visible|focus-within|visited|backdrop|-moz-[a-z-]+)\b(\([^)]*\))?/gi, '');
    try { return !selector.trim() || scope.querySelector(selector.replace(/(^|,|[>+~\s])\s*(?=,|$)/g, '$1*')) !== null; } catch (e) { return true; }
  }

  const unread = new Map(); // a sheet from another site, whose rules a page can't read -> its text

  function sheet(s, depth) {
    if (!s || s.disabled) { return; }
    let list = null;
    try { list = s.cssRules; } catch (e) { }
    if (!list && s.href && unread.has(s.href)) {
      try {
        const copy = new CSSStyleSheet();
        copy.replaceSync(unread.get(s.href));
        list = copy.cssRules;
      } catch (e) { }
    }
    if (list) { rules(list, s.href || base, true, depth || 0); }
  }

  function style(s) {
    if (!s || s.disabled) { return; }
    const media = s.media && s.media.mediaText;
    if (/^\s*print\s*$/i.test(media || '')) { return; }
    write('<style' + (media ? ' media="' + attr(media) + '"' : '') + '>');
    sheet(s, 0);
    write('</style>');
  }

  /** Styles from other sites can't be read by their rules: their text is fetched first. */
  async function readSheets(root) {
    const wanted = [];
    const look = s => {
      try {
        for (const r of s.cssRules) { if (r.type === 3 && r.styleSheet) { look(r.styleSheet); } }
      } catch (e) {
        if (s.href && web(s.href) && !unread.has(s.href)) { unread.set(s.href, ''); wanted.push(s.href); }
      }
    };
    for (const s of root.styleSheets) { look(s); }
    await Promise.all(wanted.map(async u => {
      try { unread.set(u, await (await get(u)).text()); } catch (e) { }
    }));
  }

  // ---------------------------------------------------------------- the page

  /** What covers the page and can't be closed without its scripts (a cookie question, a sign-up box). */
  function covering(el, look) {
    if (look.position !== 'fixed' || el === document.body) { return false; }
    const words = (el.innerText || '').trim();
    const box = el.getBoundingClientRect();
    const seen = Math.max(0, Math.min(box.right, innerWidth) - Math.max(box.left, 0)) * Math.max(0, Math.min(box.bottom, innerHeight) - Math.max(box.top, 0));
    if (el.querySelector('main,article,[role="main"]') || el.closest('main,article,[role="main"]') === el) { return false; }
    if (words.length > (document.body.innerText || '').length / 2) { return false; }
    if (seen >= innerWidth * innerHeight * 0.3) { return true; }
    return seen > 0 && words.length < 4000 && /cookie|consent|gdpr|privacy/i.test(words) && el.querySelector('button,[role="button"],a,input') !== null;
  }

  const LAZY = ['data-src', 'data-lazy-src', 'data-original', 'data-lazy', 'data-image', 'data-url', 'data-hi-res-src', 'data-full-src'];
  const LAZY_SETS = ['data-srcset', 'data-lazy-srcset', 'data-original-set'];

  /** The best picture of a srcset for this screen, or ''. */
  function fromSet(set, width) {
    let best = '', size = 0;
    const want = Math.max(1, width || innerWidth) * devicePixelRatio;
    for (const part of String(set || '').split(/,\s+|,(?=https?:)/)) {
      const m = /^(\S+)(?:\s+([\d.]+)([wx]))?$/.exec(part.trim());
      if (!m) { continue; }
      const n = m[2] ? parseFloat(m[2]) * (m[3] === 'x' ? Math.max(1, width || innerWidth) : 1) : 1;
      if (!best || (size < want && n > size) || (n >= want && n < size)) { best = m[1]; size = n; }
    }
    return best;
  }

  function pictureOf(img) {
    const now = img.currentSrc || img.getAttribute('src') || '';
    if (loaded(img) && now) { return abs(now); }
    const width = img.getBoundingClientRect().width;
    for (const n of LAZY) { const v = img.getAttribute(n); if (v && !/^\s*[{[]/.test(v)) { return abs(v.trim()); } }
    for (const n of LAZY_SETS) { const u = fromSet(img.getAttribute(n), width); if (u) { return abs(u); } }
    const picture = img.parentElement && img.parentElement.localName === 'picture' ? img.parentElement : null;
    if (picture) {
      for (const s of picture.querySelectorAll('source')) {
        if (s.media && !matchMedia(s.media).matches) { continue; }
        const u = fromSet(s.getAttribute('srcset') || s.getAttribute('data-srcset'), width);
        if (u && !u.startsWith('data:')) { return abs(u); }
      }
    }
    const u = fromSet(img.getAttribute('srcset'), width);
    if (u && !u.startsWith('data:')) { return abs(u); }
    return now ? abs(now) : '';
  }

  function putPicture(name, url) {
    if (!url) { return; }
    if (url.startsWith('data:')) {
      if (url.length < ONE_MAX) { write(' ' + name + '="' + attr(url) + '"'); }
    } else if (web(url) || url.startsWith('blob:')) {
      write(' ' + name + '="');
      out.push({ url });
      write('"');
    }
  }

  const SKIP = /^(on|srcdoc$|srcset$|sizes$|loading$|integrity$|nonce$|crossorigin$|ping$|target$|action$|formaction$|autoplay$|autofocus$|contenteditable$|http-equiv$|is$)/i;

  function attributes(el, name, look) {
    if (look && !el.hasAttribute('style')) { write(' style="' + look + '"'); }
    for (const a of el.attributes) {
      const n = a.name, v = a.value;
      if (SKIP.test(n) || (look && n === 'hidden')) { continue; }
      if (/^data-/.test(n) && (v.length > 200 || /src/.test(n))) { continue; }
      if (n === 'style') {
        write(' style="');
        css(v, base, true, s => write(attr(s)));
        if (look) { write(';' + look); }
        write('"');
        continue;
      }
      if (n === 'src' || n === 'poster' || n === 'background') {
        if (n === 'background') { putPicture(n, abs(v)); }
        continue;
      }
      if (n === 'href' || n === 'xlink:href') {
        if (el.namespaceURI !== HTML && name !== 'a') {
          if (v.startsWith('#') || v.startsWith('data:')) { write(' ' + n + '="' + attr(v) + '"'); } else if (/image/i.test(name)) { putPicture(n, abs(v)); }
          continue;
        }
        const url = abs(v);
        if (url.split('#')[0] === pageUrl && url.includes('#')) { write(' href="' + attr(url.substring(url.indexOf('#'))) + '"'); } else if (/^(https?|mailto|tel):/i.test(url)) { write(' href="' + attr(url) + '"'); }
        continue;
      }
      // What was typed or kept in a form isn't for a copy.
      if (n === 'value' && name === 'input' && !/^(submit|button|reset|checkbox|radio)$/i.test(el.type)) { continue; }
      if (/^javascript:/i.test(v)) { continue; }
      write(' ' + n + '="' + attr(v) + '"');
    }
  }

  const empty = (el, name) => {
    write('<' + name);
    for (const n of ['class', 'id', 'hidden']) { if (el.hasAttribute(n)) { write(' ' + n + '="' + attr(el.getAttribute(n)) + '"'); } }
    write(' style="display:none!important">');
    if (!VOID.has(name)) { write('</' + name + '>'); }
  };

  const loaded = img => img.complete && img.naturalWidth > 2;

  /** What a site shows until its script has the real picture, which comes right after it (BBC). */
  function standIn(img) {
    const next = img.nextElementSibling;
    return /placeholder|hide-when-no-?script/i.test(img.className) && !!next && /^(img|picture)$/.test(next.localName);
  }

  /** Clear until scrolled to, by a script the copy doesn't have: what holds its own place on the page, and pictures still to load. */
  function waiting(n, name, look) {
    if (look.opacity !== '0' || name === 'input') { return false; }
    return /^(static|relative)$/.test(look.position) || (name === 'img' && !loaded(n));
  }

  const OPEN = 'display:block!important;height:auto!important;max-height:none!important;overflow:visible!important;visibility:visible!important;opacity:1!important';
  const HEADINGS = 'h1,h2,h3,h4,h5,h6';

  /** Parts of the text folded under their heading: nothing opens them in the copy, so they are saved open. Not menus. */
  const folded = new Set();
  for (const b of document.querySelectorAll('[aria-expanded="false"][aria-controls]')) {
    const part = document.getElementById(b.getAttribute('aria-controls'));
    const heading = b.closest(HEADINGS) || b.querySelector(HEADINGS) || [...b.parentElement.children].some(c => c.matches(HEADINGS));
    if (part && heading && !part.closest('nav,header,footer,dialog,[role=navigation],[role=menu],[role=dialog]')) { folded.add(part); }
  }
  for (const part of document.querySelectorAll('[hidden="until-found"]')) { folded.add(part); }

  function children(n) { for (let c = n.firstChild; c; c = c.nextSibling) { node(c); } }

  function node(n) {
    if (n.nodeType === 3 || n.nodeType === 4) { write(text(n.data)); return; }
    if (n.nodeType !== 1) { return; }
    const html = n.namespaceURI === HTML;
    const name = html ? n.localName : n.nodeName;
    if (html && (name === 'style' || (name === 'link' && /\bstylesheet\b/i.test(n.rel)))) { style(n.sheet); return; }
    if (!html && name.toLowerCase() === 'style') { style(n.sheet); return; }
    if (DROP.has(name.toLowerCase())) { return; }
    let look = null;
    try { look = getComputedStyle(n); } catch (e) { }
    if (look && html) {
      // Hidden things only show with scripts: their place is kept (styles count on it), not what is in them.
      if (look.display === 'none' && !folded.has(n) && !/^(option|optgroup|datalist|area|map|title|head)$/.test(name)) { empty(n, name); return; }
      if (covering(n, look)) { covers = true; empty(n, name); return; }
      if (name === 'img' && standIn(n)) { empty(n, name); return; }
    }
    if (html && name === 'iframe') {
      const box = n.getBoundingClientRect();
      const url = abs(n.getAttribute('src') || '');
      if (box.width < 60 || box.height < 40 || !web(url)) { empty(n, 'div'); return; }
      write('<a href="' + attr(url) + '" style="display:flex;align-items:center;justify-content:center;box-sizing:border-box;max-width:100%;width:' +
        Math.round(box.width) + 'px;height:' + Math.round(Math.min(box.height, 400)) + 'px;border:1px solid #8888;border-radius:12px;font:14px sans-serif;color:inherit;text-decoration:none">Not saved: ' +
        text(new URL(url).hostname) + '</a>');
      return;
    }
    if (html && name === 'canvas') {
      let data = '';
      try { data = n.toDataURL(); } catch (e) { }
      const box = n.getBoundingClientRect();
      write('<img alt="" width="' + Math.round(box.width) + '" height="' + Math.round(box.height) + '"');
      for (const a of ['class', 'id', 'style']) { if (n.hasAttribute(a)) { write(' ' + a + '="' + attr(n.getAttribute(a)) + '"'); } }
      putPicture('src', data);
      write('>');
      return;
    }
    if (html && name === 'input' && n.type === 'hidden') { return; }
    write('<' + name);
    attributes(n, name, folded.has(n) ? OPEN : look && html && waiting(n, name, look) ? 'opacity:1!important' : '');
    if (!html && name.toLowerCase() === 'svg' && !n.hasAttribute('xmlns')) { write(' xmlns="http://www.w3.org/2000/svg"'); }
    if (html && name === 'img') {
      const url = pictureOf(n);
      // A picture chosen for a sharp screen keeps the size it had (its pixels alone would make it bigger).
      if (!n.hasAttribute('width') && !n.hasAttribute('height') && n.hasAttribute('srcset') && n.naturalWidth > 2) { write(' width="' + n.naturalWidth + '"'); }
      if (!(n.complete && n.naturalWidth > 0 && n.naturalWidth <= 2 && url === abs(n.currentSrc || ''))) { putPicture('src', url); }
    }
    if (html && name === 'video') {
      let still = n.poster ? abs(n.poster) : '';
      if (!still && n.videoWidth) {
        try {
          const c = document.createElement('canvas');
          c.width = Math.min(n.videoWidth, 960);
          c.height = Math.round(c.width * n.videoHeight / n.videoWidth);
          c.getContext('2d').drawImage(n, 0, 0, c.width, c.height);
          still = c.toDataURL('image/jpeg', 0.8);
        } catch (e) { }
      }
      putPicture('poster', still);
    }
    write('>');
    if (html && VOID.has(name)) { return; }
    let root = null;
    if (html && (name.includes('-') || HOSTS.has(name))) {
      try { root = n.openOrClosedShadowRoot || n.shadowRoot; } catch (e) { }
    }
    if (root) {
      const around = scope;
      scope = root;
      write('<template shadowrootmode="open">');
      children(root);
      adopted(root);
      write('</template>');
      scope = around;
    }
    if (html && name === 'head') { head(); }
    if (html && name === 'textarea') { write('</textarea>'); return; }
    if (html && name === 'video') { write('</video>'); return; }
    children(n);
    if (html && name === 'head') { adopted(document); }
    write('</' + name + '>');
  }

  function adopted(root) {
    let list = [];
    try { list = Array.from(root.adoptedStyleSheets || []); } catch (e) { }
    for (const s of list) { style(s); }
  }

  /** The copy's own first lines: nothing may run in it or be loaded by it. */
  function head() {
    write('<meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="default-src \'none\'; img-src data:; media-src data:; font-src data:; style-src \'unsafe-inline\' data:; form-action \'none\'; base-uri \'none\'">');
    write('<meta name="referrer" content="no-referrer">');
    for (const n of ['viewport', 'color-scheme', 'theme-color']) {
      const m = document.querySelector('meta[name="' + n + '" i]');
      if (m && m.content) { write('<meta name="' + n + '" content="' + attr(m.content) + '">'); }
    }
  }

  // ---------------------------------------------------------------- fetching and sending

  /** With the page's own cookies and cache: what is on screen is mostly there already. */
  async function get(url) {
    const stop = new AbortController();
    const timer = setTimeout(() => stop.abort(), FETCH_MS);
    try {
      const r = await fetch(url, { credentials: 'include', cache: 'force-cache', signal: stop.signal });
      if (!r.ok) { throw new Error('status ' + r.status); }
      const blob = await r.blob();
      return blob;
    } finally {
      clearTimeout(timer);
    }
  }

  let room = ALL_MAX;
  let missing = 0;
  const TYPES = { svg: 'image/svg+xml', png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg', webp: 'image/webp', avif: 'image/avif', gif: 'image/gif', woff2: 'font/woff2', woff: 'font/woff', ttf: 'font/ttf' };

  async function inside(url) {
    try {
      let blob = await get(url);
      let type = (blob.type || '').split(';')[0].toLowerCase();
      if (type === 'text/html' || blob.size === 0) { throw new Error('not a picture'); }
      if (blob.size > ONE_MAX || blob.size > room) { throw new Error('too big'); }
      room -= blob.size;
      if (!/^(image|font|video)\//.test(type) && !/font/.test(type)) {
        const end = /\.([a-z0-9]+)$/i.exec(url.split(/[?#]/)[0]);
        type = (end && TYPES[end[1].toLowerCase()]) || type || 'application/octet-stream';
      }
      const data = await new Promise((done, fail) => {
        const r = new FileReader();
        r.onload = () => done(r.result);
        r.onerror = () => fail(r.error);
        r.readAsDataURL(blob);
      });
      return 'data:' + type + ';base64,' + data.substring(data.indexOf(',') + 1);
    } catch (e) {
      missing++;
      return 'data:,';
    }
  }

  let sent = 0, acked = 0, wake = null;
  job.onAck = n => { acked = Math.max(acked, n); if (wake) { const w = wake; wake = null; w(); } };

  async function piece(s) {
    while (sent - acked >= AHEAD) {
      if (job.gone) { throw new Error('stopped'); }
      await new Promise(done => { wake = done; });
    }
    sent++;
    job.send({ type: 'save-part', id: job.id, n: sent, text: s });
  }

  async function run() {
    await readSheets(document);
    const words = (document.body && document.body.innerText || '').trim().length;
    if (document.compatMode === 'CSS1Compat') { write('<!DOCTYPE html>'); }
    node(document.documentElement);
    const body = document.body && getComputedStyle(document.body);
    if (covers || (body && (body.overflowY === 'hidden' || body.position === 'fixed'))) {
      write('<style>html{overflow-y:auto!important}body{overflow:visible!important;position:static!important}</style>');
    }
    const wanted = out.filter(o => typeof o !== 'string');
    let next = 0;
    const start = () => { if (next < wanted.length) { const w = wanted[next++]; w.data = inside(w.url); } };
    for (let i = 0; i < AT_ONCE; i++) { start(); }
    let hold = '';
    let total = 0;
    for (let i = 0; i < out.length; i++) {
      const o = out[i];
      out[i] = null;
      let s = o;
      if (typeof o !== 'string') {
        s = await o.data;
        o.data = null;
        start();
      }
      hold += s;
      while (hold.length >= PIECE) {
        // A character written as two halves stays whole.
        const code = hold.charCodeAt(PIECE - 1);
        const cut = code >= 0xd800 && code <= 0xdbff ? PIECE - 1 : PIECE;
        total += cut;
        await piece(hold.substring(0, cut));
        hold = hold.substring(cut);
      }
    }
    total += hold.length;
    if (hold) { await piece(hold); }
    job.send({ type: 'save-end', id: job.id, parts: sent, length: total, pictures: wanted.length, missing, words, title: document.title, url: location.href });
  }

  run().catch(e => job.send({ type: 'save-failed', id: job.id, error: String(e && e.message || e).slice(0, 200) }));
})();
