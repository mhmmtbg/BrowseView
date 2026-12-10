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
      if (sent[abs]) return; sent[abs] = 1;
      var n = N(); if (!n || !n.onMedia) return;
      n.onMedia(JSON.stringify({url: abs, type: type || '', dur: (dur && isFinite(dur)) ? dur : 0, page: location.href, title: document.title || ''}));
    } catch (e) {}
  }
  function scanEl(el){
    try {
      if (el.tagName === 'SOURCE') { post(el.src, el.type, 0); return; }
      var s = el.currentSrc || el.src; if (s) post(s, '', el.duration);
      var ss = el.querySelectorAll ? el.querySelectorAll('source') : [];
      for (var i = 0; i < ss.length; i++) post(ss[i].src, ss[i].type, el.duration);
    } catch (e) {}
  }
  function scan(){
    try { var vs = document.querySelectorAll('video,source'); for (var i = 0; i < vs.length; i++) scanEl(vs[i]); } catch (e) {}
  }
  try {
    var oPlay = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function(){ try { if (this.tagName === 'VIDEO') scanEl(this); } catch (e) {} return oPlay.apply(this, arguments); };
  } catch (e) {}
  var MRE = /\.(m3u8|mpd)(\?|#|&|$)/i;
  try {
    var oOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(m, u){ try { if (MRE.test(String(u))) post(u, ''); } catch (e) {} return oOpen.apply(this, arguments); };
  } catch (e) {}
  try {
    if (window.fetch) {
      var oF = window.fetch;
      window.fetch = function(i, o){ try { var u = (typeof i === 'string') ? i : (i && i.url); if (u && MRE.test(u)) post(u, ''); } catch (e) {} return oF.apply(this, arguments); };
    }
  } catch (e) {}
  document.addEventListener('loadedmetadata', function(e){ var t = e.target; if (t && t.tagName === 'VIDEO') scanEl(t); }, true);
  document.addEventListener('play', function(e){ var t = e.target; if (t && t.tagName === 'VIDEO') scanEl(t); }, true);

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
  function cosmetic(){
    var n = N(); if (!n || !n.cosmetic) return;
    var toks = [];
    try {
      var els = document.querySelectorAll('[id],[class]');
      for (var i = 0; i < els.length && i < 6000; i++) {
        var el = els[i];
        if (el.id) { var k = '#' + el.id; if (!seen[k]) { seen[k] = 1; toks.push(k); } }
        var cl = el.classList; if (cl) for (var j = 0; j < cl.length; j++) { var c = '.' + cl[j]; if (!seen[c]) { seen[c] = 1; toks.push(c); } }
      }
    } catch (e) {}
    if (!toks.length && cosInit) return;
    var css = '';
    try { css = n.cosmetic(location.hostname, JSON.stringify(toks), cosInit ? 0 : 1); } catch (e) {}
    cosInit = true;
    addCss(css);
  }
  var pending = false;
  function schedule(){ if (pending) return; pending = true; setTimeout(function(){ pending = false; scan(); cosmetic(); }, 400); }
  function start(){
    scan(); cosmetic();
    try { new MutationObserver(schedule).observe(document.documentElement, {childList: true, subtree: true, attributes: true, attributeFilter: ['src', 'class', 'id']}); } catch (e) {}
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
""".trimIndent()

    /** Sayfadaki ilk videoyu oynat/duraklat. */
    const val TOGGLE_PLAY = """
(function(){
  var vs = document.querySelectorAll('video'); var v = null;
  for (var i = 0; i < vs.length; i++) { if (vs[i].offsetWidth > 0 || !vs[i].paused) { v = vs[i]; break; } }
  if (!v) return 'none';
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
  var sel = 'a[href],button,input,select,textarea,summary,label[for],[role=button],[role=link],[role=tab],[role=menuitem],[onclick],[tabindex]:not([tabindex="-1"]),video';
  var els = document.querySelectorAll(sel); var best = null, bd = 1e9;
  for (var i = 0; i < els.length; i++) {
    var b = els[i].getBoundingClientRect();
    if (b.width < 4 || b.height < 4) continue;
    if (b.bottom < y - r || b.top > y + r || b.right < x - r || b.left > x + r) continue;
    var dx = Math.max(b.left - x, 0, x - b.right), dy = Math.max(b.top - y, 0, y - b.bottom);
    var d = Math.sqrt(dx * dx + dy * dy);
    if (d < bd || (d === 0 && bd === 0 && b.width * b.height < best.width * best.height)) { bd = d; best = b; }
  }
  if (!best || bd > r) return '';
  return JSON.stringify({l: best.left / k, t: best.top / k, w: best.width / k, h: best.height / k, d: bd / k});
})($xPx, $yPx, $viewWidthPx, $radiusPx);
"""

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
