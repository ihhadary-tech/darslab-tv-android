// Darslab app helper. Runs on every darslab.com page before the page's own scripts.
// It fills the gaps between a browser and the app's page view: read-aloud voices, printing, sharing, saving a share card,
// and it hides what the app must not show (the ad slot and the buy pages — see README "Store rules").
(function () {
  if (window.__dlApp) return; window.__dlApp = 1;
  var A = window.DarslabApp; if (!A) return;

  // 1. Mark the page and hide ads + buy links.
  var CSS = "#adtop,.adtop,ins.adsbygoogle,a[href$='plus.html'],a[href*='plus.html?'],a[href*='plus.html#']," +
    "a[href$='yordam.html'],a[href*='yordam.html?'],.brd-plus{display:none!important}" +
    // the app's own top bar has home, accessibility and login: the page's copies are hidden (the button stays pressable by the app)
    "header.top .logo,header.top #a11y-btn,header.top #who{display:none!important}";
  function mark() {
    var d = document.documentElement; if (!d) return false;
    d.classList.add("dl-app");
    if (!document.getElementById("dl-app-css")) {
      var s = document.createElement("style"); s.id = "dl-app-css"; s.textContent = CSS;
      (document.head || d).appendChild(s);
    }
    return true;
  }
  if (!mark()) { var mo = new MutationObserver(function () { if (mark()) mo.disconnect(); }); mo.observe(document, { childList: true }); }
  document.addEventListener("DOMContentLoaded", mark);

  // 2. Printing (the page view has no window.print of its own).
  try { window.print = function () { A.print(); }; } catch (e) {}

  // 3. Sharing a link or text.
  if (!navigator.share) {
    try {
      navigator.share = function (o) {
        o = o || {};
        if (o.files && o.files.length) return Promise.reject(new DOMException("files", "NotAllowedError"));
        A.share(String(o.title || ""), String(o.text || ""), String(o.url || ""));
        return Promise.resolve();
      };
    } catch (e) {}
  }

  // 4. "Download" of a picture made on the page (share cards): hand it to the phone's share sheet instead.
  document.addEventListener("click", function (ev) {
    var a = ev.target && ev.target.closest ? ev.target.closest("a[download]") : null;
    if (!a || !/^blob:/.test(a.href)) return;
    ev.preventDefault(); ev.stopPropagation();
    var name = a.getAttribute("download") || "darslab.png";
    fetch(a.href).then(function (r) { return r.blob(); }).then(function (b) {
      if (b.size > 6e6) return;
      var fr = new FileReader();
      fr.onload = function () { var s = String(fr.result), i = s.indexOf(","); A.shareFile(name, s.slice(i + 1), b.type || "image/png"); };
      fr.readAsDataURL(b);
    }).catch(function () {});
  }, true);

  // 5. Read-aloud: the page view has no speechSynthesis, so the phone's text-to-speech engine stands in for it.
  if (!("speechSynthesis" in window)) {
    var q = {}, n = 0, subs = [];
    var U = function (t) {
      this.text = t == null ? "" : String(t); this.lang = ""; this.rate = 1; this.pitch = 1; this.volume = 1; this.voice = null;
      this.onstart = this.onend = this.onerror = this.onboundary = null;
    };
    var S = {
      speaking: false, pending: false, paused: false, onvoiceschanged: null,
      getVoices: function () {
        try {
          return JSON.parse(A.ttsVoices() || "[]").map(function (l) { return { lang: l, name: l, voiceURI: l, localService: true, "default": false }; });
        } catch (e) { return []; }
      },
      speak: function (u) {
        if (!u) return; var id = String(++n); q[id] = u; S.speaking = true;
        var lang = (u.voice && u.voice.lang) || u.lang || document.documentElement.lang || "";
        A.ttsSpeak(id, String(u.text || ""), String(lang), +u.rate || 1, +u.pitch || 1);
      },
      cancel: function () { q = {}; S.speaking = false; A.ttsStop(); },
      pause: function () {}, resume: function () {},
      addEventListener: function (t, f) { if (t === "voiceschanged" && typeof f === "function") subs.push(f); },
      removeEventListener: function (t, f) { subs = subs.filter(function (x) { return x !== f; }); }
    };
    window.SpeechSynthesisUtterance = U;
    try { Object.defineProperty(window, "speechSynthesis", { value: S, configurable: true }); } catch (e) { window.speechSynthesis = S; }
    window.__dlTts = function (id, what) {
      var u = q[id]; if (!u) return;
      if (what === "start") { if (u.onstart) u.onstart({ utterance: u }); return; }
      delete q[id]; S.speaking = Object.keys(q).length > 0;
      var f = what === "end" ? u.onend : u.onerror;
      if (f) f(what === "end" ? { utterance: u } : { utterance: u, error: "synthesis-failed" });
    };
    window.__dlVoices = function () {
      var e = { type: "voiceschanged" };
      if (typeof S.onvoiceschanged === "function") { try { S.onvoiceschanged(e); } catch (x) {} }
      subs.forEach(function (f) { try { f(e); } catch (x) {} });
    };
  }
})();
