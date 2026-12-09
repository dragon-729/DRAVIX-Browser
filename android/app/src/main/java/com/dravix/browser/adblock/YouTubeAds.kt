package com.dravix.browser.adblock

/**
 * Removes YouTube's own video ads. YouTube serves them from its own servers, so list-based blocking cannot
 * stop them. This script runs before the page's own scripts (document-start) on YouTube only. It strips the
 * ad data out of the player responses, and as a fallback skips an ad that still starts.
 * YouTube changes its code often, so this may need updating from time to time.
 */
object YouTubeAds {
    val origins = setOf(
        "https://www.youtube.com",
        "https://m.youtube.com",
        "https://music.youtube.com",
    )

    val script: String = """
(function(){
  if (window.__dravixYt) return;
  window.__dravixYt = true;
  var KEYS = ['adPlacements','playerAds','adSlots','adBreakHeartbeatParams'];
  function strip(o){
    try {
      if (o && typeof o === 'object') {
        for (var i = 0; i < KEYS.length; i++) {
          if (KEYS[i] in o) { try { delete o[KEYS[i]]; } catch (e) {} }
        }
        if (o.playerResponse && typeof o.playerResponse === 'object') strip(o.playerResponse);
      }
    } catch (e) {}
    return o;
  }
  try {
    var ipr;
    Object.defineProperty(window, 'ytInitialPlayerResponse', {
      configurable: true,
      get: function(){ return ipr; },
      set: function(v){ ipr = strip(v); }
    });
  } catch (e) {}
  try {
    var parse = JSON.parse;
    JSON.parse = function(){ return strip(parse.apply(this, arguments)); };
  } catch (e) {}
  try {
    var rj = Response.prototype.json;
    Response.prototype.json = function(){ return rj.apply(this, arguments).then(strip); };
  } catch (e) {}
  function tick(){
    try {
      var p = document.querySelector('.html5-video-player');
      if (p && p.classList.contains('ad-showing')) {
        var v = p.querySelector('video');
        if (v && isFinite(v.duration) && v.duration > 0) v.currentTime = v.duration;
        var b = document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');
        if (b) b.click();
      }
      var c = document.querySelector('.ytp-ad-overlay-close-button');
      if (c) c.click();
    } catch (e) {}
  }
  setInterval(tick, 300);
  document.addEventListener('DOMContentLoaded', function(){
    try {
      var s = document.createElement('style');
      s.textContent = 'ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,ytd-banner-promo-renderer,#masthead-ad,ytd-display-ad-renderer,.ytp-ad-overlay-container,ytm-promoted-sparkles-web-renderer,ytm-companion-ad-renderer{display:none!important}';
      (document.head || document.documentElement).appendChild(s);
    } catch (e) {}
  });
})();
""".trimIndent()
}
