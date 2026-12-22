package pe.johan.astra

import org.json.JSONObject

object Scripts {
    /** Runs before the page's own scripts, so sites cannot tell the app went to the background. */
    const val KEEP_PLAYING = """
(function(){
  try {
    Object.defineProperty(document,'hidden',{get:function(){return false},configurable:true});
    Object.defineProperty(document,'visibilityState',{get:function(){return 'visible'},configurable:true});
    var stop=function(e){e.stopImmediatePropagation()};
    ['visibilitychange','webkitvisibilitychange'].forEach(function(n){
      document.addEventListener(n,stop,true); window.addEventListener(n,stop,true);});
  } catch(e) {}
})();
"""

    /** YouTube serves video ads from its own domain, so lists cannot block them: skip them in the page. */
    const val SKIP_YOUTUBE_ADS = """
(function(){
  if(!/(^|\.)youtube\.com$/.test(location.hostname)||window.__astraYt)return; window.__astraYt=1;
  var s=document.createElement('style');
  s.textContent='ytd-ad-slot-renderer,ad-slot-renderer,ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-ad-renderer,#masthead-ad{display:none!important}';
  document.documentElement.appendChild(s);
  setInterval(function(){
    var v=document.querySelector('.html5-video-player.ad-showing video');
    if(v&&isFinite(v.duration))v.currentTime=v.duration;
    var b=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');
    if(b)b.click();
  },500);
})();
"""

    const val IS_PLAYING =
        "Array.prototype.some.call(document.querySelectorAll('video,audio'),function(m){return !m.paused&&!m.muted&&!m.ended})"

    const val TOGGLE_PLAY = """
(function(){var all=Array.prototype.slice.call(document.querySelectorAll('video,audio'));
  var on=all.filter(function(m){return !m.paused});
  if(on.length){window.__astraPaused=on;on.forEach(function(m){m.pause()});}
  else{(window.__astraPaused||all.slice(0,1)).forEach(function(m){m.play()});}})()
"""

    fun style(css: String) =
        "(function(){var s=document.getElementById('astra-hide');if(!s){s=document.createElement('style');" +
            "s.id='astra-hide';document.documentElement.appendChild(s);}s.textContent=${JSONObject.quote(css)};})()"
}
