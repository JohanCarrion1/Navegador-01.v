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
    // Only the page losing focus or being frozen, never events of elements inside it.
    var away=function(e){if(e.target===window||e.target===document)e.stopImmediatePropagation()};
    ['blur','pagehide','freeze'].forEach(function(n){window.addEventListener(n,away,true);});
    document.hasFocus=function(){return true};
    // YouTube pauses with "are you still there?" when it sees no activity for a long time.
    if(/(^|\\.)youtube\\.com$/.test(location.hostname))setInterval(function(){window._lact=Date.now()},60000);
  } catch(e) {}
})();
"""

    /**
     * YouTube serves video ads from its own domain, so lists cannot block them. The ad entries are
     * removed from the player data before the player reads it; anything that still slips through is
     * hidden, muted and skipped.
     */
    const val SKIP_YOUTUBE_ADS = """
(function(){
  if(!/(^|\.)youtube\.com$/.test(location.hostname)||window.__astraYt)return; window.__astraYt=1;
  function strip(o){
    if(o&&typeof o==='object'){
      [o,o.playerResponse].forEach(function(x){ if(x){delete x.adPlacements;delete x.playerAds;delete x.adSlots;} });
    }
    return o;
  }
  var parse=JSON.parse; JSON.parse=function(){return strip(parse.apply(this,arguments))};
  var json=Response.prototype.json; Response.prototype.json=function(){return json.apply(this,arguments).then(strip)};
  try{
    var first=strip(window.ytInitialPlayerResponse);
    Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,get:function(){return first},set:function(v){first=strip(v)}});
  }catch(e){}
  var s=document.createElement('style');
  s.textContent='.ad-showing video{opacity:0!important}ytd-ad-slot-renderer,ad-slot-renderer,ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-ad-renderer,.ytp-ad-overlay-container,#masthead-ad{display:none!important}';
  document.documentElement.appendChild(s);
  var muted=null;
  function skip(){
    var v=document.querySelector('.html5-video-player.ad-showing video');
    if(!v){ if(muted){muted.muted=false;muted=null;} return; }
    if(!v.muted){v.muted=true;muted=v;}
    if(isFinite(v.duration))v.currentTime=v.duration;
    var b=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');
    if(b)b.click();
  }
  new MutationObserver(skip).observe(document.documentElement,{subtree:true,attributes:true,attributeFilter:['class']});
  setInterval(skip,250);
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

    /** Adds or replaces a stylesheet; with [host], only on that site. */
    fun style(css: String, id: String, host: String? = null): String {
        val guard = if (host == null) "" else "if(location.hostname!==${JSONObject.quote(host)})return;"
        return "(function(){${guard}var r=document.documentElement;if(!r)return;var s=document.getElementById('$id');" +
            "if(!s){s=document.createElement('style');s.id='$id';r.appendChild(s);}s.textContent=${JSONObject.quote(css)};})();"
    }
}
