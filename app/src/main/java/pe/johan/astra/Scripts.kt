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

    /** Remembers the track details and button handlers that players hand to the Media Session API. */
    const val MEDIA_BRIDGE = """
(function(){
  if(window.__astra)return;
  try{
    var handlers={}, ms=navigator.mediaSession;
    if(!ms){
      ms={metadata:null,playbackState:'none',setActionHandler:function(){},setPositionState:function(){}};
      Object.defineProperty(navigator,'mediaSession',{value:ms,configurable:true});
      window.MediaMetadata=function(d){d=d||{};this.title=d.title||'';this.artist=d.artist||'';this.album=d.album||'';this.artwork=d.artwork||[];};
    }
    var original=ms.setActionHandler.bind(ms);
    ms.setActionHandler=function(a,f){handlers[a]=f;try{original(a,f)}catch(e){}};
    window.__astra={handlers:handlers};
  }catch(e){}
})();
"""

    /** Returns what is playing, or null when the page has no audible media that has started. */
    const val NOW_PLAYING = """
(function(){
  var all=Array.prototype.slice.call(document.querySelectorAll('video,audio')).filter(function(m){return !m.muted&&m.currentTime>0&&!m.ended});
  var m=all.filter(function(x){return !x.paused})[0]||all[0];
  if(!m)return null;
  var d=(navigator.mediaSession&&navigator.mediaSession.metadata)||{}, art='';
  try{if(d.artwork&&d.artwork.length)art=new URL(d.artwork[d.artwork.length-1].src,location.href).href;}catch(e){}
  return {playing:!m.paused,title:d.title||document.title,artist:d.artist||location.hostname,art:art,
    position:Math.round(m.currentTime*1000),duration:isFinite(m.duration)?Math.round(m.duration*1000):0};
})()
"""

    fun command(name: String, position: Long) = """
(function(a,t){
  var h=window.__astra&&window.__astra.handlers[a];
  if(h){h({action:a,seekTime:t});return;}
  var all=Array.prototype.slice.call(document.querySelectorAll('video,audio'));
  var m=all.filter(function(x){return !x.paused})[0]||all.filter(function(x){return x.currentTime>0})[0];
  if(a==='nexttrack'){var n=document.querySelector('.ytp-next-button,.next-button');if(n)n.click();return;}
  if(!m)return;
  if(a==='play')m.play(); else if(a==='pause')m.pause();
  else if(a==='seekto')m.currentTime=t; else if(a==='previoustrack')m.currentTime=0;
})('$name',${position / 1000.0})
"""

    fun style(css: String) =
        "(function(){var s=document.getElementById('astra-hide');if(!s){s=document.createElement('style');" +
            "s.id='astra-hide';document.documentElement.appendChild(s);}s.textContent=${JSONObject.quote(css)};})()"
}
