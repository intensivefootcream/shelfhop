// ShelfHop bookmark: collects the library of the Audible store you are on.
// It runs only when you tap it, only on an Audible website where you're signed in,
// and only reads your library pages there. The list goes straight to the ShelfHop
// web viewer in your own browser. No server in between, no password, no cookies sent anywhere.
(async () => {
  const VIEWER = "https://intensivefootcream.github.io/shelfhop/";
  const VIEWER_ORIGIN = "https://intensivefootcream.github.io";
  const STORES = {
    "www.audible.com": ["us", "🇺🇸 United States"], "www.audible.co.uk": ["uk", "🇬🇧 United Kingdom"],
    "www.audible.ca": ["ca", "🇨🇦 Canada"], "www.audible.com.au": ["au", "🇦🇺 Australia"],
    "www.audible.de": ["de", "🇩🇪 Germany"], "www.audible.fr": ["fr", "🇫🇷 France"],
    "www.audible.it": ["it", "🇮🇹 Italy"], "www.audible.es": ["es", "🇪🇸 Spain"],
    "www.audible.in": ["in", "🇮🇳 India"], "www.audible.co.jp": ["jp", "🇯🇵 Japan"],
    "www.audible.com.br": ["br", "🇧🇷 Brazil"],
  };

  // ---------------------------------------------------------------- panel
  const old = document.getElementById("shelfhop-panel");
  if (old) old.remove();
  const host = document.createElement("div");
  host.id = "shelfhop-panel";
  host.style.cssText = "position:fixed;inset:0;z-index:2147483647;display:flex;align-items:center;justify-content:center;background:rgba(10,8,20,.55)";
  const root = host.attachShadow({ mode: "open" });
  const css = `
    .box{font:16px/1.45 system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:#fff;color:#1C1A26;border-radius:18px;
      padding:22px;width:min(420px,calc(100vw - 32px));box-shadow:0 20px 60px rgba(0,0,0,.35)}
    h2{margin:0 0 8px;font-size:20px;color:#7C5CFF}p{margin:0 0 14px}
    .bar{height:8px;background:#ECE8FF;border-radius:4px;overflow:hidden;margin:0 0 14px}
    .bar i{display:block;height:100%;width:0;background:#7C5CFF;transition:width .3s}
    button{font:inherit;border:0;border-radius:24px;min-height:48px;padding:0 20px;margin:4px 8px 0 0;cursor:pointer;background:#7C5CFF;color:#fff}
    button.flat{background:transparent;color:#7C5CFF}
    @media (prefers-color-scheme:dark){.box{background:#1D1A26;color:#F1EFF8}.bar{background:#2E2A3B}}
  `;
  // A constructed stylesheet works even where the site's security policy blocks <style> tags.
  try { const sheet = new CSSStyleSheet(); sheet.replaceSync(css); root.adoptedStyleSheets = [sheet]; }
  catch (e) { const st = document.createElement("style"); st.textContent = css; root.appendChild(st); }
  root.innerHTML += `<div class="box"><h2>ShelfHop</h2><p id="msg"></p><div class="bar" id="bar" hidden><i id="fill"></i></div><div id="btns"></div></div>`;
  document.body.appendChild(host);
  const $ = (id) => root.getElementById(id);
  const show = (text, buttons, progress) => {
    $("msg").textContent = text;
    $("bar").hidden = progress == null;
    if (progress != null) $("fill").style.width = Math.round(progress * 100) + "%";
    $("btns").innerHTML = "";
    (buttons || [["Close", () => host.remove(), true]]).forEach(([label, fn, flat]) => {
      const b = document.createElement("button");
      b.textContent = label;
      if (flat) b.className = "flat";
      b.onclick = fn;
      $("btns").appendChild(b);
    });
  };

  const store = STORES[location.hostname];
  if (!store) {
    show("Open your Audible website first (for example audible.com or audible.co.uk), sign in, then tap the ShelfHop bookmark there.");
    return;
  }
  const [code, storeName] = store;

  // ---------------------------------------------------------------- reading
  // Audible serves different page layouts to computers and phones, so nothing below relies on one exact
  // layout: each book is found by its Audible ID (ASIN), then its details are read from what is in that block.
  const parse = (html) => new DOMParser().parseFromString(html, "text/html");
  const clean = (s) => (s || "").replace(/\s+/g, " ").trim();
  const text = (el) => (el ? clean(el.textContent) : "");
  const names = (els) => [...new Set([...els].map(text).filter(Boolean))].join(", ");
  const pageUrl = (n) => `/library/titles?pageSize=20&page=${n}`;
  const ASIN = /^[A-Z0-9]{10}$/;

  async function getPage(n) {
    const r = await fetch(pageUrl(n), { credentials: "same-origin" });
    if (!r.ok) throw new Error("Audible answered " + r.status);
    if (/\/(ap\/)?signin/.test(r.url)) return null;
    const doc = parse(await r.text());
    if (doc.querySelector('form[name="signIn"], #ap_email, input[name="password"]')) return null;
    return doc;
  }

  // Which Audible ID does this element point to?
  function asinOf(el) {
    const id = el.getAttribute("id") || "";
    let m = id.match(/^adbl-library-content-row-([A-Z0-9]{10})$/);
    if (m) return m[1];
    const d = el.getAttribute("data-asin");
    if (d && ASIN.test(d)) return d;
    if (el.tagName === "INPUT" && el.name === "asin" && ASIN.test(el.value)) return el.value;
    const href = el.getAttribute("href") || "";
    m = href.match(/\/pd\/(?:[^/?#]*\/)?([A-Z0-9]{10})(?:[/?#]|$)/) || href.match(/[?&]asin=([A-Z0-9]{10})/);
    return m ? m[1] : "";
  }

  // One block per book: the largest element that mentions only that book's ID.
  function findRows(doc) {
    const scope = doc.querySelector("#adbl-library-content-main") || doc.querySelector("main") || doc.body;
    if (!scope) return [];
    const byId = [...scope.querySelectorAll('[id^="adbl-library-content-row-"]')].filter((el) => asinOf(el));
    if (byId.length) return byId.map((el) => [asinOf(el), el]);
    const marks = [...scope.querySelectorAll('[data-asin], a[href*="/pd/"], a[href*="asin="], input[name="asin"]')]
      .map((el) => [asinOf(el), el]).filter(([a]) => a);
    const seen = new Map(); // element -> set of IDs inside it
    for (const [a, el] of marks) {
      for (let p = el; p && p !== scope; p = p.parentElement) {
        if (!seen.has(p)) seen.set(p, new Set());
        seen.get(p).add(a);
      }
    }
    const rows = new Map();
    for (const [a, el] of marks) {
      if (rows.has(a)) continue;
      let row = el;
      for (let p = el.parentElement; p && p !== scope && seen.get(p).size === 1; p = p.parentElement) row = p;
      rows.set(a, row);
    }
    return [...rows];
  }

  // Visible bits of text inside a block, in reading order.
  function bits(row, skipActions) {
    const out = [];
    const walk = (el) => {
      for (const n of el.childNodes) {
        if (n.nodeType === 3) { const t = clean(n.nodeValue); if (t) out.push(t); }
        else if (n.nodeType === 1) {
          if (/^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE|BUTTON|SELECT|OPTION)$/.test(n.tagName)) continue;
          if (n.hidden || n.classList.contains("bc-pub-hidden") || /display:\s*none/.test(n.getAttribute("style") || "")) continue;
          if (skipActions && n.tagName === "A" && /webplayer|asin=|download|cloudplayer/i.test(n.getAttribute("href") || "")) continue;
          walk(n);
        }
      }
    };
    walk(row);
    return out;
  }
  const FINISHED = /^(finished|beendet|abgeschlossen|terminé|terminado|finito|concluído|finalizado|完了|再生済み)$/i;
  const TIME = /^(\d+\s*(h|hr|hrs|hours?|std\.?|時間)\.?\s*(and|und|et|y|e)?\s*)?(\d+\s*(m|min|mins|minutes?|分)\.?)?\s*(left|remaining|verbleibend|restant(e|es)?|rimanent[ei]|残り)?$/i;

  function minutesFrom(s) {
    // "15 hrs and 3 mins", "15h 3m", "15 Std. 3 Min.": hours first, then minutes.
    const nums = (s.match(/\d+/g) || []).map(Number);
    if (nums.length >= 2) return nums[0] * 60 + nums[1];
    if (nums.length === 1) return /h|std|hr|時間/i.test(s) ? nums[0] * 60 : nums[0];
    return 0;
  }

  function readRow(asin, row, order) {
    const pieces = bits(row);
    const first = (...sels) => { for (const q of sels) { const el = row.querySelector(q); if (text(el)) return text(el); } return ""; };
    // Title
    let title = first(":scope > div > div > div > div > span > ul > li:nth-child(1)", ".bc-size-headline3", "h1", "h2", "h3", "h4",
      '[class*="title" i]:not([class*="subtitle" i])');
    if (!title) for (const a of row.querySelectorAll('a[href*="/pd/"]')) { if (text(a)) { title = text(a); break; } }
    const imgs = [...row.querySelectorAll("img")];
    if (!title) { const im = imgs.find((i) => clean(i.alt)); if (im) title = clean(im.alt); }
    // Otherwise the first line that isn't a label, a time, a status or a button.
    if (!title) title = bits(row, true).find((t) => t.length > 1 && /\p{L}/u.test(t) && !TIME.test(t) && !FINISHED.test(t) && !/%/.test(t)
      && !/^(written by|by|narrated by|von|de|di|por|gesprochen von|lu par|narrado por|letto da|series|serie|reihe|length|länge)\b/i.test(t)
      && !/^(all|audiobooks|podcasts|wish ?list|library|play|listen( now)?|download|more|options|sort|filter)$/i.test(t)) || "";
    // People
    let authors = names(row.querySelectorAll('.authorLabel a, a[href*="/author/"], a[href*="searchAuthor="]'));
    let narrators = names(row.querySelectorAll('.narratorLabel a, a[href*="searchNarrator="]'));
    const after = (re) => { for (const t of pieces) { const m = t.match(re); if (m && clean(m[1])) return clean(m[1]); } return ""; };
    if (!authors) authors = after(/^(?:written )?by:?\s+(.+)$/i) || after(/^(?:von|de|di|por):?\s+(.+)$/i);
    if (!narrators) narrators = after(/^narrated by:?\s+(.+)$/i) || after(/^(?:gesprochen von|lu par|narrado por|letto da):?\s+(.+)$/i);
    // Series
    let series = "", seriesPos = "";
    const sEl = row.querySelector(".seriesLabel > span") || row.querySelector('a[href*="/series/"]')?.parentElement;
    if (sEl) {
      const a = sEl.querySelector("a");
      series = text(a);
      const m = text(sEl).replace(series, "").match(/(\d+(?:\.\d+)?)/);
      if (m) seriesPos = m[1];
    }
    // Cover
    let cover = "";
    for (const im of imgs) {
      const src = im.getAttribute("src") || im.getAttribute("data-lazy") || im.getAttribute("data-src") || "";
      if (/media-amazon|images-amazon|ssl-images/.test(src) && !/coverart-prod-unavailable|pixel|transparent/.test(src)) { cover = src; break; }
    }
    // Progress
    const finished = !!row.querySelector('[id^="time-remaining-finished"]:not(.bc-pub-hidden)') || pieces.some((t) => FINISHED.test(t));
    const bar = row.querySelector('[role="progressbar"]');
    let percent = 0, started = false;
    if (bar) {
      const v = parseFloat(bar.getAttribute("aria-valuenow"));
      const w = bar.querySelector("[style*='width']") || (/width/.test(bar.getAttribute("style") || "") ? bar : null);
      percent = !isNaN(v) ? v : w ? parseFloat(w.style.width) || 0 : 0;
      started = true;
    }
    const pct = after(/^(\d{1,3})\s*%/);
    if (!bar && pct) { percent = +pct; started = true; }
    const timeText = text(row.querySelector('[id^="time-remaining"]:not(.bc-pub-hidden):not([id^="time-remaining-finished"])'))
      || pieces.find((t) => t.length < 40 && /\d/.test(t) && TIME.test(t)) || "";
    if (/left|remaining|verbleibend|restant|rimanent|残り/i.test(timeText)) started = true;
    const delivery = row.querySelector('input[name="contentDeliveryType"]');
    const type = row.querySelector('input[name="contentType"]');
    return {
      asin, order, title, authors, narrators, series, seriesPos,
      minutes: !started && !finished ? minutesFrom(timeText) : 0, cover,
      percent: finished ? 100 : Math.round(Math.max(0, Math.min(100, percent))), finished,
      delivery: delivery ? delivery.value : "", type: type ? type.value : "",
    };
  }

  const items = [];
  const have = new Set();
  function readDoc(doc) {
    let added = 0;
    for (const [asin, row] of findRows(doc)) {
      if (have.has(asin)) continue;
      const it = readRow(asin, row, items.length);
      if (!it.title) continue;
      have.add(asin);
      items.push(it);
      added++;
    }
    return added;
  }

  let firstDoc = null;
  try {
    show(`Reading your ${storeName} library…`, [], 0);
    firstDoc = await getPage(1);
    if (!firstDoc) {
      show(`You're not signed in to ${location.hostname}. Sign in, open your Library, then tap the ShelfHop bookmark again.`,
        [["Go to my Library", () => { location.href = "/library/titles"; }], ["Close", () => host.remove(), true]]);
      return;
    }
    const nums = [...firstDoc.querySelectorAll(".pagingElements .pageNumberElement, .pagingElements a, [class*='paging'] a")]
      .map((e) => parseInt(text(e), 10)).filter((n) => n > 0 && n < 1000);
    let pages = nums.length ? Math.max(...nums) : 0; // 0: unknown, keep going until a page adds nothing new
    for (let p = 1; p <= 500; p++) {
      const doc = p === 1 ? firstDoc : await getPage(p);
      if (!doc || !readDoc(doc)) break;
      show(`Reading your ${storeName} library… ${items.length} books` + (pages ? `, page ${p} of ${pages}` : ""), [],
        pages ? p / pages : 1 - 1 / (p + 1));
      if (pages && p >= pages) break;
      await new Promise((r) => setTimeout(r, 350)); // go easy on Audible
    }
    // Last resort: read the Library page that is open right now.
    if (!items.length && /^\/library/.test(location.pathname)) readDoc(document);
  } catch (e) {
    show("Couldn't read the library: " + e.message + ". Check your connection and try again.");
    return;
  }
  if (!items.length) {
    show(`No books found in your ${storeName} library. If you have books there, Audible changed its pages. Tap "Copy details" and send them to the ShelfHop developer (it holds no password or account details).`,
      [["Copy details", copyDetails], ["Close", () => host.remove(), true]]);
    return;
  }

  // A short sample of the page layout (book blocks only, no scripts), so the reader can be fixed.
  function copyDetails() {
    const live = /^\/library/.test(location.pathname) ? document : null;
    const doc = live || firstDoc || document;
    const box = doc.querySelector("#adbl-library-content-main") || doc.querySelector("main") || doc.body;
    const copy = box.cloneNode(true);
    copy.querySelectorAll("script,style,noscript,svg,template,iframe,#shelfhop-panel").forEach((e) => e.remove());
    copy.querySelectorAll("*").forEach((e) => {
      for (const a of [...e.attributes]) if (a.value.length > 160 || /^on/i.test(a.name)) e.removeAttribute(a.name);
    });
    const count = (q) => doc.querySelectorAll(q).length;
    const report = [
      "ShelfHop bookmark report", location.hostname + location.pathname, navigator.userAgent,
      "read from: " + (live ? "open page" : "fetched page 1"),
      "container: " + !!doc.querySelector("#adbl-library-content-main") +
        ", rows: " + count(".adbl-library-content-row") + ", row ids: " + count('[id^="adbl-library-content-row-"]') +
        ", data-asin: " + count("[data-asin]") + ", /pd/ links: " + count('a[href*="/pd/"]') + ", imgs: " + count("img"),
      "", copy.outerHTML.replace(/\n\s*\n+/g, "\n").replace(/[ \t]{2,}/g, " ").slice(0, 12000),
    ].join("\n");
    const done = () => show("Copied. Paste it in your message to the ShelfHop developer.");
    if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(report).then(done, () => manual(report));
    else manual(report);
  }
  function manual(report) {
    show("Select all the text below, copy it, and send it to the ShelfHop developer.");
    const ta = document.createElement("textarea");
    ta.value = report;
    ta.readOnly = true;
    ta.style.cssText = "width:100%;height:160px;font:12px monospace;margin-top:8px";
    $("btns").before(ta);
    ta.focus();
    ta.select();
  }

  // ---------------------------------------------------------------- hand over
  const payload = { type: "shelfhop-store", store: code, collected: new Date().toISOString(), items };
  function sendToViewer() {
    const w = window.open(VIEWER + "#collect", "_blank");
    if (!w) { saveFile(); return; }
    let done = false;
    const timer = setInterval(() => { try { w.postMessage(payload, VIEWER_ORIGIN); } catch (e) { /* not loaded yet */ } }, 500);
    window.addEventListener("message", function ack(e) {
      if (e.origin !== VIEWER_ORIGIN || !e.data || e.data.type !== "shelfhop-ack") return;
      done = true;
      clearInterval(timer);
      window.removeEventListener("message", ack);
      show(`Done: ${items.length} books from ${storeName} are in ShelfHop. Have books in another country's Audible? Open that site, sign in and tap the bookmark there too.`);
    });
    setTimeout(() => { if (!done) clearInterval(timer); }, 60000);
  }
  function saveFile() {
    const blob = new Blob([JSON.stringify(payload)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = `ShelfHop-${code}.json`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    show(`Saved ShelfHop-${code}.json. Open it in the ShelfHop web viewer.`);
  }
  show(`Found ${items.length} books in your ${storeName} library.`,
    [["Add to ShelfHop", sendToViewer], ["Save as a file", saveFile, true]]);
})();
