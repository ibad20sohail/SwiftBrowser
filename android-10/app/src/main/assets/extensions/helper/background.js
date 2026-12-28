'use strict';

// Detects video streams/files that pages load and reports them to the app.
//
// Kept deliberately cheap: only request types that can carry video (no images,
// scripts, styles or fonts), script requests only when their address looks like a
// video (see XHR_URLS), and no request-header capture.
// The page or player frame that loaded the video is used as the Referer when
// downloading, which is what most video hosts check.

const NATIVE_APP = 'swift';
const FILE_EXT = /\.(mp4|m4v|webm|mkv|mov|avi|flv|3gp)(?:[?#]|$)/i;
const SEGMENT_EXT = /\.(ts|m4s|m4a|aac|mp3|vtt|webvtt|srt|key|jpg|jpeg|png|gif|webp)(?:[?#]|$)/i;
const HLS_EXT = /\.m3u8(?:[?#]|$)/i;
// 3.0.2: DASH manifests (played and saved by Swift too).
const DASH_EXT = /\.mpd(?:[?#]|$)/i;
const MIN_FILE_SIZE = 1024 * 1024;

// Script requests (XHR / fetch) are most of what pages load, and each one woke this script with
// its headers only to be ignored. From 2.6 only those whose address names a stream playlist or a
// video file come here: the only script requests ever reported (pieces of streams, YouTube's
// videoplayback, APIs and analytics never were). Addresses are matched as written, so upper case
// is listed too. Movie sites often hand out playlists from addresses like /playlist.php or
// /hls/master: those words count as well.
const XHR_URLS = [];
for (const s of ['m3u8', 'M3U8', 'mpegurl', 'mpegURL', 'playlist', 'Playlist', 'manifest', 'master', 'hls', 'HLS', '.mpd', '.MPD', 'dash', 'DASH']) {
  XHR_URLS.push('*://*/*' + s + '*');
}
for (const ext of ['mp4', 'm4v', 'webm', 'mkv', 'mov', 'avi', 'flv', '3gp']) {
  XHR_URLS.push('*://*/*.' + ext + '*', '*://*/*.' + ext.toUpperCase() + '*');
}

let port = null;
const seen = new Map();   // tabId -> Set(url)
const referers = new Map(); // media url -> referer (small LRU, for download resumes)

function connect() {
  try {
    port = browser.runtime.connectNative(NATIVE_APP);
  } catch (e) {
    port = null;
    return;
  }
  port.onMessage.addListener(onNative);
  port.onDisconnect.addListener(() => { port = null; });
}

function post(msg) {
  if (port === null) { connect(); }
  try {
    if (port) { port.postMessage(msg); }
  } catch (e) {
    port = null;
  }
}

function onNative(msg) {
  if (!msg || typeof msg !== 'object') { return; }
  if (msg.type === 'headers') {
    const referer = referers.get(msg.url);
    post({ type: 'headers', id: msg.id, headers: referer ? { referer } : null });
  } else if (msg.type === 'look') {
    lookFromApp = true;
    setLook({
      // 3.0.7: where each of Lite mode's styles goes, by level and site (the app works it out).
      layers: layersOf(msg.layers),
      darkSites: sites(msg.darkSites),
      // 3.0.11: Dark page on every site, but the sites kept light.
      darkAll: msg.darkAll === true,
      lightSites: sites(msg.lightSites),
      keepPlaying: msg.keepPlaying === true,
      readerFont: msg.readerFont === 'sans' ? 'sans' : 'serif',
      readerSpacing: Number.isInteger(msg.readerSpacing) ? msg.readerSpacing : 1,
      readerTheme: READER_THEMES.includes(msg.readerTheme) ? msg.readerTheme : 'auto',
      accentLight: /^#[0-9a-f]{6}$/i.test(msg.accentLight || '') ? msg.accentLight : '#1b66e4',
      accentDark: /^#[0-9a-f]{6}$/i.test(msg.accentDark || '') ? msg.accentDark : '#8ab4ff',
      pageLight: colours(msg.pageLight),
      pageDark: colours(msg.pageDark),
      // 3.0.5: reader view takes Swift's font or the phone's as the app does.
      swiftFont: msg.swiftFont !== false,
    }, {
      // 3.0.1: the same lists without what incognito tabs chose: only these are written down.
      layers: msg.layersKeep ? layersOf(msg.layersKeep) : null,
      darkSites: Array.isArray(msg.darkSitesKeep) ? sites(msg.darkSitesKeep) : null,
      lightSites: Array.isArray(msg.lightSitesKeep) ? sites(msg.lightSitesKeep) : null,
    });
  } else if (msg.type === 'clear-cookies') {
    // 3.3.0: Delete browsing data for a time: the cookies made since then, as Firefox and Chrome
    // do. Every site's cookies went that the time's pages had visited, so a sign-in two weeks old
    // (Google's) went with a page of Google's seen in the last hour.
    const since = typeof msg.since === 'number' ? msg.since : null;
    if (since === null) { return; }
    try {
      browser.browsingData.removeCookies({ since })
        .then(() => post({ type: 'cookies-cleared', id: msg.id, ok: true }))
        .catch(e => post({ type: 'cookies-cleared', id: msg.id, ok: false, error: String(e) }));
    } catch (e) {
      post({ type: 'cookies-cleared', id: msg.id, ok: false, error: String(e) });
    }
  } else if (msg.type === 'clear-articles') {
    // Clear browsing data (2.6): the articles kept for reader view go too. 2.8: for a time (from
    // and/or to given), only those made then; an article's id is the time it was made (base 36).
    const from = typeof msg.from === 'number' ? msg.from : null;
    const to = typeof msg.to === 'number' ? msg.to : null;
    // 3.0: where articles were left goes too (kept with when it was read), and, when everything is
    // cleared, what e-books' pages were worked out to be. Places kept the old way, in the pages' own
    // storage, have no time: any clearing takes them.
    const inTime = t => typeof t !== 'number' || ((from === null || t >= from) && (to === null || t <= to));
    try {
      for (const k of Object.keys(localStorage)) { if (k.startsWith('place:')) { localStorage.removeItem(k); } }
    } catch (e) { }
    if (from === null && to === null) {
      articles.clear();
      browser.storage.local.get(null).then(all => {
        const keys = Object.keys(all || {}).filter(k => k === 'articleIds' || k.startsWith('article:') || k.startsWith('place:') ||
          k === 'epub-locs' || k.startsWith('epub-loc:'));
        return keys.length ? browser.storage.local.remove(keys) : null;
      }).catch(() => { });
      return;
    }
    const goes = id => {
      const made = parseInt(id, 36);
      return isNaN(made) || ((from === null || made >= from) && (to === null || made <= to));
    };
    for (const id of Array.from(articles.keys())) {
      if (goes(id)) { articles.delete(id); }
    }
    browser.storage.local.get(null).then(all => {
      const ids = ((all && all.articleIds) || []);
      const gone = Object.keys(all || {}).filter(k => (k.startsWith('article:') && goes(k.substring(8))) ||
        (k.startsWith('place:') && inTime(all[k] && all[k].at)));
      const left = ids.filter(id => !goes(id));
      return browser.storage.local.set({ articleIds: left }).then(() => gone.length ? browser.storage.local.remove(gone) : null);
    }).catch(() => { });
  }
}

/** 3.0.4: reader view's page colours: Swift's light or dark (auto), or always light, sepia or dark. */
const READER_THEMES = ['auto', 'light', 'sepia', 'dark'];

/** The app's page colours for reader view (2.6): only well-formed colours are kept. */
function colours(c) {
  if (!c || typeof c !== 'object') { return null; }
  const out = {};
  for (const k of ['bg', 'surface', 'text', 'muted', 'line', 'accent', 'onAccent']) {
    if (/^#[0-9a-f]{6}$/i.test(c[k] || '')) { out[k] = c[k]; }
  }
  return out;
}

// ---------------------------------------------------------------- how sites look

// Styles pages get from their first byte on (3.0.7: Lite mode's by level, all sites or one):
//  - youtube, theflixer: lighter versions of these two sites (no big blurs), from Low;
//  - lite: no animations, shadows, blur or filters, from Medium;
//  - litehigh: no graphics layers asked for ahead of time, and silent "GIF" videos play once, from High;
//  - liteextreme: those videos stay still until tapped, and moving drawings stop, at Extreme (3.0.9);
//  - dark: the sites the user turned dark (Site settings, 2.6); 3.0.11: or every site but the ones kept light.
// The last choice is kept, so pages loading before the app has said it again look the same.
// It also holds keepPlaying, which content scripts read (see content.js).
const STYLES = {
  lite: { matches: ['http://*/*', 'https://*/*'], css: [{ file: '/perf/lite.css' }], allFrames: true },
  litehigh: { matches: ['http://*/*', 'https://*/*'], css: [{ file: '/perf/lite-high.css' }], js: [{ file: '/perf/lite-high.js' }], allFrames: true },
  liteextreme: { matches: ['http://*/*', 'https://*/*'], js: [{ file: '/perf/lite-extreme.js' }], allFrames: true },
  youtube: { matches: ['*://*.youtube.com/*'], css: [{ file: '/perf/youtube.css' }] },
  theflixer: {
    matches: ['http://*/*', 'https://*/*'],
    includeGlobs: ['*://theflixer.*', '*://*.theflixer.*'],
    css: [{ file: '/perf/theflixer.css' }],
  },
  // Its matches are only used for every site (3.0.11); for chosen sites they are the sites' own.
  dark: { matches: ['http://*/*', 'https://*/*'], css: [{ file: '/perf/dark.css' }] },
};

/** Site names as the app sends them (example.com), nothing else. */
// 3.0.11: also one-word names (localhost, a router's or a computer's name), whose settings were left out.
function sites(list) {
  return Array.isArray(list) ? list.filter(s => typeof s === 'string' && /^[a-z0-9-]+(\.[a-z0-9-]+)*$/i.test(s)) : [];
}
const registrations = new Map();
let lookQueue = Promise.resolve();
let lookFromApp = false;

const registered = new Map(); // name -> what it was registered with

// [only]: just these sites (and their subdomains); [exclude]: all sites but these.
function setStyle(name, on, exclude, only) {
  const key = on ? JSON.stringify([exclude || [], only || []]) : null;
  lookQueue = lookQueue.then(async () => {
    if ((registered.get(name) || null) === key) { return; }
    const old = registrations.get(name);
    if (old) {
      registrations.delete(name);
      registered.delete(name);
      try { await old.unregister(); } catch (e) { }
    }
    if (!on) { return; }
    const options = Object.assign({ runAt: 'document_start' }, STYLES[name]);
    if (only) {
      options.matches = [];
      for (const site of only) { options.matches.push('*://' + site + '/*', '*://*.' + site + '/*'); }
    }
    if (exclude && exclude.length > 0) {
      options.excludeMatches = [];
      for (const site of exclude) { options.excludeMatches.push('*://' + site + '/*', '*://*.' + site + '/*'); }
    }
    try {
      registrations.set(name, await browser.contentScripts.register(options));
      registered.set(name, key);
    } catch (e) { }
  });
}

// 3.0.7: one style's reach as the app sends it ({on, exclude, only}), anything odd left out.
function reachOf(r, onByDefault) {
  if (!r || typeof r !== 'object') { return { on: onByDefault, exclude: [], only: null }; }
  return { on: r.on === true, exclude: sites(r.exclude), only: Array.isArray(r.only) ? sites(r.only) : null };
}

function layersOf(l) {
  const x = (l && typeof l === 'object') ? l : {};
  return {
    fixes: reachOf(x.fixes, true), lite: reachOf(x.lite, false), litehigh: reachOf(x.litehigh, false),
    liteextreme: reachOf(x.liteextreme, false),
  };
}

// What a look kept by a version before 3.0.7 meant: Lite mode on (but its excepted sites) and the
// lighter YouTube and TheFlixer unless sites were shown as designed.
function oldLayers(look) {
  return {
    fixes: { on: look.fixes !== false, exclude: [], only: null },
    lite: { on: look.lite === true, exclude: sites(look.liteExcept), only: null },
    litehigh: { on: false, exclude: [], only: null },
    liteextreme: { on: false, exclude: [], only: null },
  };
}

// The lighter YouTube or TheFlixer: with only some sites at Low or above, on when one of them is
// [isSite]; their own addresses stay theirs.
function setFix(name, reach, isSite) {
  if (reach.only) { setStyle(name, reach.only.some(isSite)); } else { setStyle(name, reach.on, reach.exclude); }
}

// [kept]: the site lists to write down instead of the ones in use (3.0.1: what incognito tabs chose
// is used, never kept).
function setLook(look, kept) {
  const layers = look.layers || layersOf(null);
  setFix('youtube', layers.fixes, s => s === 'youtube.com');
  setFix('theflixer', layers.fixes, s => s.startsWith('theflixer.'));
  setStyle('lite', layers.lite.on, layers.lite.exclude, layers.lite.only);
  setStyle('litehigh', layers.litehigh.on, layers.litehigh.exclude, layers.litehigh.only);
  setStyle('liteextreme', layers.liteextreme.on, layers.liteextreme.exclude, layers.liteextreme.only);
  const dark = look.darkSites || [];
  // 3.0.11: every site but the ones kept light, or only the sites turned dark.
  if (look.darkAll === true) { setStyle('dark', true, look.lightSites || []); } else { setStyle('dark', dark.length > 0, null, dark); }
  const stored = Object.assign({}, look);
  if (kept && kept.layers) { stored.layers = kept.layers; }
  if (kept && kept.darkSites) { stored.darkSites = kept.darkSites; }
  if (kept && kept.lightSites) { stored.lightSites = kept.lightSites; }
  browser.storage.local.set({ look: stored }).catch(() => { });
}

browser.storage.local.get('look').then(r => {
  const look = (r && r.look) || {};
  if (!lookFromApp) {
    setLook({
      layers: look.layers ? layersOf(look.layers) : oldLayers(look),
      darkSites: sites(look.darkSites),
      darkAll: look.darkAll === true,
      lightSites: sites(look.lightSites),
      keepPlaying: look.keepPlaying === true,
      readerFont: look.readerFont === 'sans' ? 'sans' : 'serif',
      readerSpacing: Number.isInteger(look.readerSpacing) ? look.readerSpacing : 1,
      readerTheme: READER_THEMES.includes(look.readerTheme) ? look.readerTheme : 'auto',
      accentLight: /^#[0-9a-f]{6}$/i.test(look.accentLight || '') ? look.accentLight : '#1b66e4',
      accentDark: /^#[0-9a-f]{6}$/i.test(look.accentDark || '') ? look.accentDark : '#8ab4ff',
      swiftFont: look.swiftFont !== false,
    });
  }
}, () => {
  if (!lookFromApp) { setLook({ layers: layersOf(null), keepPlaying: false }); }
});

// ---------------------------------------------------------------- reader view

// Articles parsed for reader view, by id, until the reader page has fetched them (a few kept).
// They are also kept in storage (the last few), so a reader page still works after Swift restarts.
const articles = new Map();
const KEPT_ARTICLES = 8;

function keepArticle(id, article) {
  browser.storage.local.get('articleIds').then(r => {
    const ids = ((r && r.articleIds) || []).filter(x => x !== id);
    ids.push(id);
    const gone = ids.splice(0, Math.max(0, ids.length - KEPT_ARTICLES));
    const add = { articleIds: ids };
    add['article:' + id] = article;
    return browser.storage.local.set(add).then(() => gone.length ? browser.storage.local.remove(gone.map(x => 'article:' + x)) : null);
  }).catch(() => { });
}

// 3.2.5: [page] is the tab's address as the engine reports it: the reader page's own address carries
// it ("?from="), so Swift's address bar names the article's site, not the title the page chose.
async function startReader(tabId, incognito, page) {
  try {
    await browser.tabs.executeScript(tabId, { file: '/reader/Readability.js' });
    const results = await browser.tabs.executeScript(tabId, { file: '/reader/parse.js' });
    const article = results && results[0];
    if (!article) {
      post({ type: 'reader-failed', tabId });
      return;
    }
    const id = Date.now().toString(36);
    articles.set(id, article);
    while (articles.size > 6) { articles.delete(articles.keys().next().value); }
    // An incognito tab's article is never written down (2.6): it lives only in memory.
    if (!incognito) { keepArticle(id, article); }
    const from = page ? '?from=' + encodeURIComponent(String(page).split('#')[0]) : '';
    post({ type: 'reader-ready', tabId, url: browser.runtime.getURL('reader/view.html') + from + '#' + id });
  } catch (e) {
    post({ type: 'reader-failed', tabId });
  }
}

function contentType(list) {
  if (!list) { return ''; }
  for (let i = 0; i < list.length; i++) {
    const h = list[i];
    if (h.name.length === 12 && h.name.toLowerCase() === 'content-type') { return (h.value || '').toLowerCase(); }
  }
  return '';
}

function headerValue(list, name) {
  for (let i = 0; i < list.length; i++) {
    if (list[i].name.toLowerCase() === name) { return list[i].value || ''; }
  }
  return '';
}

function onMediaHeaders(details) {
  if (details.tabId < 0 || details.statusCode >= 400) { return; }
  const url = details.url;
  const ct = contentType(details.responseHeaders);
  let kind = null;
  if (ct.includes('mpegurl') || HLS_EXT.test(url)) {
    kind = 'hls';
  } else if (ct.includes('dash+xml') || DASH_EXT.test(url)) {
    kind = 'dash';
  } else if (details.type === 'media' || ct.startsWith('video/') || FILE_EXT.test(url)) {
    // Pieces of adaptive streams (YouTube etc.) are fetched by script and can't be saved as files;
    // reporting each of them only costs work while the video plays.
    if (details.type === 'xmlhttprequest' && !FILE_EXT.test(url)) { return; }
    if (SEGMENT_EXT.test(url) || /mp2t|iso\.segment|mpeg2/.test(ct)) { return; }
    if (ct.startsWith('text/') || ct.includes('json') || ct.includes('html') || ct.startsWith('audio/')) { return; }
    if (!ct.startsWith('video/') && !FILE_EXT.test(url)) { return; }
    kind = 'file';
  }
  if (kind === null) { return; }

  let size = parseInt(headerValue(details.responseHeaders, 'content-length'), 10);
  const range = /\/(\d+)\s*$/.exec(headerValue(details.responseHeaders, 'content-range'));
  if (range) { size = parseInt(range[1], 10); }
  if (!Number.isFinite(size)) { size = -1; }
  // Tiny files are usually ad clips or previews.
  if (kind === 'file' && size > 0 && size < MIN_FILE_SIZE) { return; }

  let set = seen.get(details.tabId);
  if (!set) {
    set = new Set();
    seen.set(details.tabId, set);
  }
  const key = url.split('#')[0];
  if (set.has(key)) { return; }
  set.add(key);

  const referer = details.documentUrl || details.originUrl || '';
  referers.delete(url);
  referers.set(url, referer);
  if (referers.size > 200) { referers.delete(referers.keys().next().value); }

  post({
    type: 'media',
    tabId: details.tabId,
    url,
    kind,
    mime: ct,
    size,
    headers: referer ? { referer } : {},
    frameUrl: details.documentUrl || '',
    originUrl: details.originUrl || '',
  });
}

// Two functions: the same one can't be added twice with different filters.
browser.webRequest.onHeadersReceived.addListener(
  d => onMediaHeaders(d), { urls: ['<all_urls>'], types: ['media', 'other'] }, ['responseHeaders']);
browser.webRequest.onHeadersReceived.addListener(
  d => onMediaHeaders(d), { urls: XHR_URLS, types: ['xmlhttprequest'] }, ['responseHeaders']);

// A new page in the tab starts a new list of videos.
browser.webNavigation.onCommitted.addListener(details => {
  if (details.frameId === 0) { seen.delete(details.tabId); }
});

browser.tabs.onRemoved.addListener(tabId => { seen.delete(tabId); });

// Content scripts ask which tab they are in, so the app can match media reports to tabs.
// 3.0: each question only from those that ask it, by the sender's address (the engine fills it in,
// a page can't): a web page's content script starts reader view; only Swift's reader page gets the
// articles kept, not a content script in some site.
const READER_PAGE = browser.runtime.getURL('reader/view.html');
browser.runtime.onMessage.addListener((msg, sender) => {
  const from = (sender && sender.url) || '';
  if (msg && msg.type === 'whoami') {
    return Promise.resolve({ tabId: sender.tab ? sender.tab.id : -1 });
  }
  if (msg && msg.type === 'reader-start' && sender.tab && /^https?:/i.test(from)) {
    startReader(sender.tab.id, sender.tab.incognito === true, sender.tab.url || from);
    return undefined;
  }
  // 3.4.0: "Save offline": the page's own top frame gets the script that writes it down.
  if (msg && msg.type === 'save-start' && sender.tab && sender.frameId === 0 && /^https?:/i.test(from)) {
    return browser.tabs.executeScript(sender.tab.id, { file: '/save/capture.js', frameId: 0 }).then(() => true, () => false);
  }
  if (msg && msg.type === 'reader-get') {
    if (!from.startsWith(READER_PAGE)) { return Promise.resolve(null); }
    const id = String(msg.id);
    if (articles.has(id)) { return Promise.resolve(articles.get(id)); }
    return browser.storage.local.get('article:' + id).then(r => (r && r['article:' + id]) || null, () => null);
  }
  return undefined;
});

connect();
