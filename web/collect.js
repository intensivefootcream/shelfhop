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
  const parse = (html) => new DOMParser().parseFromString(html, "text/html");
  const text = (el) => (el ? el.textContent.replace(/\s+/g, " ").trim() : "");
  const names = (els) => [...els].map(text).filter(Boolean).join(", ");
  const pageUrl = (n) => `/library/titles?pageSize=20&page=${n}`;

  async function getPage(n) {
    const r = await fetch(pageUrl(n), { credentials: "same-origin" });
    if (!r.ok) throw new Error("Audible answered " + r.status);
    if (/\/(ap\/)?signin/.test(r.url)) return null;
    const doc = parse(await r.text());
    return doc.querySelector("#adbl-library-content-main") ? doc : null;
  }

  function minutesFrom(s) {
    // "15 hrs and 3 mins", "15h 3m", "15 Std. 3 Min.": hours first, then minutes.
    const nums = (s.match(/\d+/g) || []).map(Number);
    if (nums.length >= 2) return nums[0] * 60 + nums[1];
    if (nums.length === 1) return /h|std|hr|時間/i.test(s) ? nums[0] * 60 : nums[0];
    return 0;
  }

  function readRow(row, order) {
    const asinEl = row.querySelector("[data-asin]");
    const asin = asinEl ? asinEl.getAttribute("data-asin") : "";
    if (!/^[A-Za-z0-9]{6,16}$/.test(asin)) return null;
    const titleEl = row.querySelector(":scope > div > div > div > div > span > ul > li:nth-child(1)")
      || row.querySelector("ul li.bc-list-item") || row.querySelector('a[href*="/pd/"]');
    const seriesEl = row.querySelector(".seriesLabel > span");
    let series = "", seriesPos = "";
    if (seriesEl) {
      const a = seriesEl.querySelector("a");
      series = text(a);
      const rest = text(seriesEl).replace(series, "");
      const m = rest.match(/(\d+(?:\.\d+)?)/);
      if (m) seriesPos = m[1];
    }
    const img = row.querySelector("img.bc-image-inset-border");
    let cover = img ? img.getAttribute("src") || "" : "";
    if (/img-coverart-prod-unavailable/.test(cover)) cover = "";
    const finished = !!row.querySelector('[id^="time-remaining-finished"]:not(.bc-pub-hidden)');
    const bar = row.querySelector('[id^="time-remaining-display"] [role="progressbar"]');
    let percent = 0;
    if (bar) {
      const v = parseFloat(bar.getAttribute("aria-valuenow"));
      const w = bar.querySelector("[style*='width']");
      percent = !isNaN(v) ? v : w ? parseFloat(w.style.width) || 0 : 0;
    }
    const remaining = text(row.querySelector('[id^="time-remaining"]:not(.bc-pub-hidden)'));
    const delivery = row.querySelector('input[name="contentDeliveryType"]');
    const type = row.querySelector('input[name="contentType"]');
    return {
      asin, order,
      title: text(titleEl), authors: names(row.querySelectorAll(".authorLabel a")),
      narrators: names(row.querySelectorAll(".narratorLabel a")), series, seriesPos,
      minutes: !bar && !finished ? minutesFrom(remaining) : 0, cover,
      percent: finished ? 100 : Math.round(Math.max(0, Math.min(100, percent))), finished,
      delivery: delivery ? delivery.value : "", type: type ? type.value : "",
    };
  }

  const items = [];
  try {
    show(`Reading your ${storeName} library…`, [], 0);
    const first = await getPage(1);
    if (!first) {
      show(`You're not signed in to ${location.hostname}. Sign in, open your Library, then tap the ShelfHop bookmark again.`,
        [["Go to my Library", () => { location.href = "/library/titles"; }], ["Close", () => host.remove(), true]]);
      return;
    }
    const nums = [...first.querySelectorAll(".pagingElements .pageNumberElement")].map((e) => parseInt(text(e), 10)).filter((n) => n > 0);
    const pages = nums.length ? Math.max(...nums) : 1;
    for (let p = 1; p <= pages; p++) {
      const doc = p === 1 ? first : await getPage(p);
      if (!doc) break;
      doc.querySelectorAll("#adbl-library-content-main > .adbl-library-content-row").forEach((row) => {
        const it = readRow(row, items.length);
        if (it && it.title) items.push(it);
      });
      show(`Reading your ${storeName} library… page ${p} of ${pages}`, [], p / pages);
      if (p < pages) await new Promise((r) => setTimeout(r, 350)); // go easy on Audible
    }
  } catch (e) {
    show("Couldn't read the library: " + e.message + ". Check your connection and try again.");
    return;
  }
  if (!items.length) {
    show(`No books found in your ${storeName} library. If you have books there, Audible may have changed its pages. Please tell the ShelfHop developer.`);
    return;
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
