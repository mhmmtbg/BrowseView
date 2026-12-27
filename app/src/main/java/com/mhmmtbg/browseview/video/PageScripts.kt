package com.mhmmtbg.browseview.video

/**
 * Sayfalara enjekte edilen JavaScript parçaları.
 * BOOTSTRAP tüm çerçevelerde (iframe dahil) belge başında çalışır:
 *  - <video>/<source> etiketlerini, play() çağrılarını, XHR/fetch ile istenen .m3u8/.mpd'leri izler
 *  - Kozmetik reklam gizleme için sayfadaki id/class'ları yerel tarafa bildirip CSS ekler
 */
object PageScripts {

    const val BRIDGE = "BVNative"

    val BOOTSTRAP = """
(function(){
  if (window.__bvBoot) return; window.__bvBoot = true;
  var N = function(){ return window.$BRIDGE; };
  var sent = {};
  function post(u, type, dur){
    try {
      if (!u) return; u = String(u);
      if (u.indexOf('blob:') === 0 || u.indexOf('data:') === 0 || u.indexOf('mediasource:') === 0) return;
      var abs = new URL(u, location.href).href;
      var key = abs + '|' + (type || '');
      if (sent[key]) return; sent[key] = 1;
      var n = N(); if (!n || !n.onMedia) return;
      n.onMedia(JSON.stringify({url: abs, type: type || '', dur: (dur && isFinite(dur)) ? dur : 0, page: location.href, title: document.title || ''}));
    } catch (e) {}
  }
  // Yanıt içeriğine bakarak uzantısız oynatma listelerini tanı (#EXTM3U / <MPD)
  function sniff(u, txt, ct){
    try {
      ct = String(ct || '').toLowerCase();
      if (ct.indexOf('mpegurl') >= 0) { post(u, 'application/x-mpegurl'); return; }
      if (ct.indexOf('dash+xml') >= 0) { post(u, 'application/dash+xml'); return; }
      if (typeof txt !== 'string' || !txt) return;
      var h = txt.slice(0, 400).replace(/^\uFEFF/, '').replace(/^\s+/, '');
      if (h.indexOf('#EXTM3U') === 0) post(u, 'application/x-mpegurl');
      else if (h.indexOf('<MPD') >= 0 || (h.indexOf('<?xml') === 0 && txt.slice(0, 1500).indexOf('<MPD') >= 0)) post(u, 'application/dash+xml');
    } catch (e) {}
  }
  var STATIC = /\.(js|mjs|css|png|jpe?g|gif|webp|avif|svg|ico|woff2?|ttf|otf|ts|m4s|m4a|aac|mp3|mp4|webm|vtt|srt|wasm)(\?|#|$)/i;
  function scanEl(el){
    try {
      if (el.tagName === 'SOURCE') { post(el.src, el.type, 0); return; }
      var s = el.currentSrc || el.src; if (s) post(s, '', el.duration);
      var ss = el.querySelectorAll ? el.querySelectorAll('source') : [];
      for (var i = 0; i < ss.length; i++) post(ss[i].src, ss[i].type, el.duration);
    } catch (e) {}
  }
  // Sayfada video başlatıldı: kısa reklam/önizleme videoları ve sessiz arka plan videoları sayılmaz
  var lastPlay = 0;
  function played(v){
    try {
      if (v.muted && v.autoplay) return;
      var d = v.duration; if (d && isFinite(d) && d < 20) return;
      var now = Date.now(); if (now - lastPlay < 3000) return; lastPlay = now;
      setTimeout(function(){ var n = N(); if (n && n.onPlay) n.onPlay(); }, 700);
    } catch (e) {}
  }
  function scanPlayers(){
    try {
      if (typeof window.jwplayer === 'function') {
        var j = window.jwplayer(); var it = j && j.getPlaylistItem && j.getPlaylistItem();
        if (it) {
          if (it.file) post(it.file, '');
          var srcs = it.sources || [];
          for (var i = 0; i < srcs.length; i++) {
            var t = String(srcs[i].type || '').toLowerCase();
            post(srcs[i].file, t === 'hls' || t === 'm3u8' ? 'application/x-mpegurl' : (t === 'dash' || t === 'mpd' ? 'application/dash+xml' : ''));
          }
        }
      }
    } catch (e) {}
    try {
      if (window.videojs && window.videojs.getPlayers) {
        var ps = window.videojs.getPlayers();
        for (var k in ps) { var p = ps[k]; if (p && p.currentSrc) post(p.currentSrc(), p.currentType ? p.currentType() : ''); }
      }
    } catch (e) {}
  }
  function scan(){
    try { var vs = document.querySelectorAll('video,source'); for (var i = 0; i < vs.length; i++) scanEl(vs[i]); } catch (e) {}
    scanPlayers();
  }
  try {
    var oPlay = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function(){ try { if (this.tagName === 'VIDEO') { scanEl(this); scanPlayers(); played(this); } } catch (e) {} return oPlay.apply(this, arguments); };
  } catch (e) {}
  var MRE = /\.(m3u8|mpd)(\?|#|&|$)/i;
  try {
    var oOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(m, u){
      try { this.__bvUrl = String(u); if (MRE.test(String(u))) post(u, ''); } catch (e) {}
      return oOpen.apply(this, arguments);
    };
    var oSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.send = function(){
      try {
        var x = this;
        if (!STATIC.test(x.__bvUrl || '')) {
          x.addEventListener('load', function(){
            try {
              var ct = String(x.getResponseHeader('content-type') || '').toLowerCase();
              if (ct.indexOf('json') >= 0 || ct.indexOf('html') >= 0 || ct.indexOf('javascript') >= 0) return;
              var txt = (x.responseType === '' || x.responseType === 'text') ? x.responseText : null;
              sniff(x.responseURL || x.__bvUrl, txt, ct);
            } catch (e) {}
          });
        }
      } catch (e) {}
      return oSend.apply(this, arguments);
    };
  } catch (e) {}
  try {
    if (window.fetch) {
      var oF = window.fetch;
      window.fetch = function(i, o){
        var u = null;
        try { u = (typeof i === 'string') ? i : (i && i.url); if (u && MRE.test(u)) post(u, ''); } catch (e) {}
        var pr = oF.apply(this, arguments);
        try {
          if (u && !STATIC.test(u)) {
            pr.then(function(r){
              try {
                var ct = String(r.headers.get('content-type') || '').toLowerCase();
                var ru = r.url || u;
                if (ct.indexOf('mpegurl') >= 0 || ct.indexOf('dash+xml') >= 0) { sniff(ru, null, ct); return; }
                if (/^(image|font|video|audio)\//.test(ct) || ct.indexOf('javascript') >= 0 || ct.indexOf('css') >= 0 || ct.indexOf('html') >= 0 || ct.indexOf('json') >= 0 || ct.indexOf('protobuf') >= 0) return;
                var cl = parseInt(r.headers.get('content-length') || '0', 10) || 0;
                if (ct.indexOf('octet-stream') >= 0 && (cl <= 0 || cl > 300000)) return;
                if (cl > 2000000) return;
                r.clone().text().then(function(t){ sniff(ru, t, ct); }).catch(function(){});
              } catch (e) {}
            }).catch(function(){});
          }
        } catch (e) {}
        return pr;
      };
    }
  } catch (e) {}
  document.addEventListener('loadedmetadata', function(e){ var t = e.target; if (t && t.tagName === 'VIDEO') { scanEl(t); scanPlayers(); } }, true);
  document.addEventListener('play', function(e){ var t = e.target; if (t && t.tagName === 'VIDEO') { scanEl(t); scanPlayers(); played(t); } }, true);

  // ---- Kozmetik filtreleme ----
  var seen = {}; var cosInit = false; var styleEl = null;
  function addCss(css){
    if (!css) return;
    try {
      if (!styleEl) { styleEl = document.createElement('style'); styleEl.setAttribute('data-bv', '1'); }
      styleEl.appendChild(document.createTextNode(css));
      var p = document.head || document.documentElement; if (p && styleEl.parentNode !== p) p.appendChild(styleEl);
    } catch (e) {}
  }
  function collect(el, toks){
    if (el.id) { var k = '#' + el.id; if (!seen[k]) { seen[k] = 1; toks.push(k); } }
    var cl = el.classList; if (cl) for (var j = 0; j < cl.length; j++) { var c = '.' + cl[j]; if (!seen[c]) { seen[c] = 1; toks.push(c); } }
  }
  function cosmeticNodes(list){
    if (!cosInit || !list.length) return;
    var n = N(); if (!n || !n.cosmetic) return;
    var toks = [], count = 0;
    try {
      for (var i = 0; i < list.length && count < 3000; i++) {
        collect(list[i], toks); count++;
        var els = list[i].querySelectorAll ? list[i].querySelectorAll('[id],[class]') : [];
        for (var j = 0; j < els.length && count < 3000; j++) { collect(els[j], toks); count++; }
      }
    } catch (e) {}
    if (!toks.length) return;
    var css = ''; try { css = n.cosmetic(location.hostname, JSON.stringify(toks), 0); } catch (e) {}
    addCss(css);
  }
  function cosmetic(){
    var n = N(); if (!n || !n.cosmetic) return;
    var toks = [];
    try {
      var els = document.querySelectorAll('[id],[class]');
      for (var i = 0; i < els.length && i < 6000; i++) collect(els[i], toks);
    } catch (e) {}
    if (!toks.length && cosInit) return;
    var css = '';
    try { css = n.cosmetic(location.hostname, JSON.stringify(toks), cosInit ? 0 : 1); } catch (e) {}
    cosInit = true;
    addCss(css);
  }
  var pending = false; var added = [];
  // Yalnızca yeni eklenen düğümleri işle; tüm sayfayı her değişimde taramak zayıf cihazlarda yavaşlatır
  function schedule(muts){
    try {
      for (var i = 0; i < muts.length && added.length < 400; i++) {
        var m = muts[i];
        if (m.type === 'attributes') { if (m.target && (m.target.tagName === 'VIDEO' || m.target.tagName === 'SOURCE')) scanEl(m.target); continue; }
        for (var j = 0; j < m.addedNodes.length; j++) { var nd = m.addedNodes[j]; if (nd.nodeType === 1) added.push(nd); }
      }
    } catch (e) {}
    if (pending) return; pending = true;
    setTimeout(function(){
      pending = false; var list = added; added = [];
      var hasMedia = false;
      for (var i = 0; i < list.length; i++) { var t = list[i].tagName; if (t === 'VIDEO' || t === 'SOURCE' || t === 'IFRAME' || (list[i].querySelector && list[i].querySelector('video'))) { hasMedia = true; break; } }
      if (hasMedia) scan();
      cosmeticNodes(list);
    }, 500);
  }
  function start(){
    scan(); cosmetic();
    try { new MutationObserver(schedule).observe(document.documentElement, {childList: true, subtree: true, attributes: true, attributeFilter: ['src']}); } catch (e) {}
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
""".trimIndent()

    /**
     * "Hızlı yükleme": kullanıcı sayfaya dokunmadan kendiliğinden başlayan sessiz videoları durdurur.
     * Sesli oynatmaya ve kullanıcının başlattığı videoya karışmaz.
     */
    const val CALM_VIDEOS = """
(function(){
  if (window.__bvCalm) return; window.__bvCalm = true;
  var ua = navigator.userActivation; if (!ua) return;
  document.addEventListener('play', function(e){
    var v = e.target; if (!v || v.tagName !== 'VIDEO' || !v.muted || window.__bvAllow || ua.hasBeenActive) return;
    v.__bvStop = (v.__bvStop || 0) + 1; if (v.__bvStop > 3) return;
    v.autoplay = false; v.pause();
  }, true);
})();
"""

    /** Sayfadaki ilk videoyu oynat/duraklat. */
    const val TOGGLE_PLAY = """
(function(){
  var vs = document.querySelectorAll('video'); var v = null;
  for (var i = 0; i < vs.length; i++) { if (vs[i].offsetWidth > 0 || !vs[i].paused) { v = vs[i]; break; } }
  if (!v) return 'none';
  window.__bvAllow = true;
  if (v.paused) { v.play(); return 'play'; } else { v.pause(); return 'pause'; }
})();
"""

    const val PAUSE_ALL = "(function(){try{var vs=document.querySelectorAll('video,audio');for(var i=0;i<vs.length;i++)vs[i].pause();}catch(e){}})();"

    /**
     * İmlece en yakın tıklanabilir öğe. Girdi ve çıktı WebView pikseli cinsindendir.
     * Dönüş: {l,t,w,h,d} ya da boş dize.
     */
    fun nearestClickable(xPx: Float, yPx: Float, viewWidthPx: Int, radiusPx: Float): String = """
(function(X,Y,VW,R){
  var k = window.innerWidth / VW; var x = X * k, y = Y * k, r = R * k;
  var SEL = 'a[href],button,input,select,textarea,summary,label[for],[role=button],[role=link],[role=tab],[role=menuitem],[role=option],[onclick],[tabindex]:not([tabindex="-1"]),video';
  // Tüm DOM yerine imlecin çevresindeki birkaç noktayı örnekle (zayıf TV'lerde hızlı)
  var pts = [[0,0]]; var steps = r > 12 * k ? [0.5, 1] : [1];
  for (var s = 0; s < steps.length; s++) { var d = r * steps[s];
    pts.push([d,0],[-d,0],[0,d],[0,-d],[d*0.7,d*0.7],[-d*0.7,d*0.7],[d*0.7,-d*0.7],[-d*0.7,-d*0.7]); }
  var best = null, bd = 1e9, seen = [];
  for (var i = 0; i < pts.length; i++) {
    var e = document.elementFromPoint(x + pts[i][0], y + pts[i][1]); if (!e || !e.closest) continue;
    var c = e.closest(SEL); if (!c || seen.indexOf(c) >= 0) continue; seen.push(c);
    var b = c.getBoundingClientRect(); if (b.width < 4 || b.height < 4) continue;
    var dx = Math.max(b.left - x, 0, x - b.right), dy = Math.max(b.top - y, 0, y - b.bottom);
    var dd = Math.sqrt(dx * dx + dy * dy);
    if (dd < bd) { bd = dd; best = b; }
  }
  if (!best || bd > r) return '';
  return JSON.stringify({l: best.left / k, t: best.top / k, w: best.width / k, h: best.height / k, d: bd / k});
})($xPx, $yPx, $viewWidthPx, $radiusPx);
"""

    /** Verilen noktadaki bağlantı ve görsel: {u,t,i} */
    fun linkAt(xPx: Float, yPx: Float, viewWidthPx: Int): String = """
(function(X,Y,VW){
  var k = window.innerWidth / VW; var e = document.elementFromPoint(X * k, Y * k); if (!e) return '{}';
  var a = e.closest ? e.closest('a[href]') : null; var i = e.tagName === 'IMG' ? e : (a ? a.querySelector('img') : null);
  return JSON.stringify({u: a && /^http/.test(a.href) ? a.href : '', t: a ? (a.innerText || a.title || '').trim().slice(0, 120) : '', i: i ? (i.currentSrc || i.src || '') : ''});
})($xPx, $yPx, $viewWidthPx);
"""

    /** Masaüstü sürümü: mobil "viewport" etiketini geniş ekrana çevirir. */
    const val DESKTOP_VIEWPORT = "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}m.content='width=1200';})();"

    /** İmlecin altındaki kaydırılabilir öğeyi (yoksa sayfayı) kaydırır. Piksel cinsinden. */
    fun scrollAt(xPx: Float, yPx: Float, viewWidthPx: Int, dx: Int, dy: Int): String = """
(function(X,Y,VW,DX,DY){
  var k = window.innerWidth / VW; var e = document.elementFromPoint(X * k, Y * k); DX *= k; DY *= k;
  while (e && e !== document.body && e !== document.documentElement) {
    var s = getComputedStyle(e);
    if ((DY && e.scrollHeight > e.clientHeight + 2 && /(auto|scroll)/.test(s.overflowY)) ||
        (DX && e.scrollWidth > e.clientWidth + 2 && /(auto|scroll)/.test(s.overflowX))) { e.scrollBy(DX, DY); return 1; }
    e = e.parentElement;
  }
  window.scrollBy(DX, DY); return 0;
})($xPx, $yPx, $viewWidthPx, $dx, $dy);
"""
}
