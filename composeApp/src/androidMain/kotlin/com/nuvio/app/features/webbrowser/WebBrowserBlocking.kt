package com.nuvio.app.features.webbrowser

import java.net.URI

/** Small built-in ad and popunder host list plus page scripts used by the browser. */
internal object WebBrowserBlocking {
    private val adHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "googletagservices.com", "adnxs.com", "popads.net", "popcash.net", "propellerads.com",
        "onclickads.net", "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.com",
        "adsterra.com", "adcash.com", "clickadu.com", "hilltopads.net", "a-ads.com", "ad-maven.com",
        "admaven.com", "revcontent.com", "taboola.com", "outbrain.com", "mgid.com", "richpartners.com",
        "ero-advertising.com", "plugrush.com", "trafficstars.com", "tsyndicate.com", "rubiconproject.com",
        "pubmatic.com", "openx.net", "criteo.com", "moatads.com", "adsco.re", "acscdn.com", "onclkds.com",
        "popunderjs.com", "adspyglass.com", "adskeeper.com", "yllix.com", "bidvertiser.com",
        "monetag.com", "pushame.com", "notix.io", "pushails.com", "ad.gt", "smartadserver.com",
        "adform.net", "amazon-adsystem.com", "2mdn.net", "serving-sys.com", "zedo.com", "popmyads.com",
        "clickaine.com", "adtng.com", "tsyndicate.com", "realsrv.com", "syndication.realsrv.com",
        "mobtrks.com", "trk.pub", "profitablegatecpm.com", "highperformanceformat.com",
    )

    fun hostOf(url: String): String? =
        runCatching { URI(url).host?.lowercase() }.getOrNull()

    /** Rough "same site" key: the last two host labels. */
    fun siteKey(host: String?): String? {
        val clean = host?.removePrefix("www.") ?: return null
        val parts = clean.split('.')
        return if (parts.size <= 2) clean else parts.takeLast(2).joinToString(".")
    }

    fun isSameSite(a: String?, b: String?): Boolean {
        val keyA = siteKey(hostOf(a ?: return false))
        val keyB = siteKey(hostOf(b ?: return false))
        return keyA != null && keyA == keyB
    }

    // Words that mark ad and popunder requests from other sites. Only used for third-party requests.
    private val adPattern = Regex(
        """(^|[/._\-?&=])(ads?|adserver|adsystem|adserve|adverts?|advertising|popunder|popads?|clickunder|pagead|prebid|doubleclick|adsbygoogle|aclk)([/._\-?&=]|$)""",
        RegexOption.IGNORE_CASE,
    )

    fun looksLikeAd(url: String, pageUrl: String?): Boolean {
        if (pageUrl != null && isSameSite(url, pageUrl)) return false
        val host = hostOf(url) ?: return false
        val rest = url.substringAfter(host, "")
        return adPattern.containsMatchIn(host) || adPattern.containsMatchIn(rest)
    }

    fun isAdHost(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return adHosts.any { host == it || host.endsWith(".$it") }
    }

    private val mediaRegex = Regex("""\.(m3u8|mpd|mp4|mkv|webm|m4v|mov)(\?|#|$)""", RegexOption.IGNORE_CASE)

    fun isMediaUrl(url: String): Boolean =
        url.startsWith("http", ignoreCase = true) && mediaRegex.containsMatchIn(url)

    fun mediaKind(url: String): String =
        mediaRegex.find(url)?.groupValues?.get(1)?.uppercase() ?: "VIDEO"

    val hideAdsScript = """
(function(){
  var id='nuvio-adhide';
  if(document.getElementById(id)) return;
  var s=document.createElement('style'); s.id=id;
  s.textContent='ins.adsbygoogle,.adsbygoogle,iframe[src*="doubleclick"],iframe[src*="googlesyndication"],iframe[id^="google_ads"],div[id^="google_ads"],[id^="div-gpt-ad"],.ad-banner,.ad-container,.adsbox,div[class*="popunder"]{display:none!important}';
  (document.head||document.documentElement).appendChild(s);
})();
"""

    /** Stops notification prompts and removes ad overlays and click-hijack links drawn on top of the page. */
    val overlayKillerScript = """
(function(){
  if(window.__nuvioOverlay) return; window.__nuvioOverlay=true;
  try{
    Object.defineProperty(window,'Notification',{value:{permission:'denied',requestPermission:function(){return Promise.resolve('denied');}},configurable:true});
  }catch(e){}
  var bait=/(over\s*18|are you 18|click\s*["']?allow|allow to (view|continue|watch)|enable notifications|not a robot|human verification)/i;
  function foreign(u){ try{ return !!u && new URL(u,location.href).host!==location.host; }catch(e){ return false; } }
  function scan(){
    if(!document.body) return;
    var vw=innerWidth, vh=innerHeight;
    var all=document.body.querySelectorAll('div,section,aside,a');
    for(var i=0;i<all.length;i++){
      var el=all[i], cs;
      try{ cs=getComputedStyle(el); }catch(e){ continue; }
      if(cs.position!=='fixed') continue;
      var z=parseInt(cs.zIndex,10);
      if(isNaN(z)||z<1000) continue;
      var r=el.getBoundingClientRect();
      if(r.width*r.height < vw*vh*0.10) continue;
      if(el.querySelector('video,iframe,form,input,textarea,select')) continue;
      var bad=false;
      if(el.tagName==='A' && foreign(el.href)) bad=true;
      if(!bad && bait.test((el.innerText||'').slice(0,400))) bad=true;
      if(!bad){
        var nodes=el.querySelectorAll('a[href],img[src]');
        for(var j=0;j<nodes.length&&!bad;j++){ bad=foreign(nodes[j].getAttribute('href')||nodes[j].getAttribute('src')); }
      }
      if(bad){ try{ el.remove(); }catch(e){} }
    }
  }
  setInterval(scan,1000); scan();
})();
"""

    /** Runs before the page's own scripts: makes the page see a Chrome-like browser. */
    val documentStartScript = """
(function(){
  try{ if(!window.chrome){ window.chrome={runtime:{},app:{isInstalled:false}}; } }catch(e){}
})();
"""

    val mediaHookScript = """
(function(){
  if(window.__nuvioHook) return; window.__nuvioHook=true;
  var re=/\.(m3u8|mpd|mp4|mkv|webm|m4v|mov)(\?|#|${'$'})/i;
  function rep(u){
    try{
      if(u && typeof u==='string' && u.indexOf('blob:')!==0 && re.test(u) && window.NuvioBrowser){
        NuvioBrowser.onMedia(new URL(u, location.href).href);
      }
    }catch(e){}
  }
  var of=window.fetch;
  if(of){ window.fetch=function(a){ try{ rep(typeof a==='string'?a:(a&&a.url)); }catch(e){} return of.apply(this,arguments); }; }
  var oo=XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open=function(m,u){ rep(u); return oo.apply(this,arguments); };
  setInterval(function(){
    var v=document.querySelectorAll('video');
    for(var i=0;i<v.length;i++){
      rep(v[i].currentSrc||v[i].src);
      var s=v[i].querySelectorAll('source');
      for(var j=0;j<s.length;j++) rep(s[j].src);
    }
  },2000);
})();
"""

    /** One-off scan used by "Scan for videos": reports every video, source and likely player frame. */
    val scanVideosScript = """
(function(){
  var re=/\.(m3u8|mpd|mp4|mkv|webm|m4v|mov)(\?|#|${'$'})/i;
  function rep(u){ try{ if(u && typeof u==='string' && u.indexOf('blob:')!==0 && re.test(u) && window.NuvioBrowser){ NuvioBrowser.onMedia(new URL(u,location.href).href); } }catch(e){} }
  var v=document.querySelectorAll('video');
  for(var i=0;i<v.length;i++){ rep(v[i].currentSrc||v[i].src); var s=v[i].querySelectorAll('source'); for(var j=0;j<s.length;j++) rep(s[j].src); }
  try{ var r=performance.getEntriesByType('resource'); for(var k=0;k<r.length;k++) rep(r[k].name); }catch(e){}
})();
"""

    /** Measures how tall the page thinks the screen is, to find layout problems. */
    val layoutProbeScript = """
(function(){
  try{
    var d=document.createElement('div');
    d.style.cssText='position:absolute;visibility:hidden;height:100vh;width:100%;top:0;left:0';
    document.documentElement.appendChild(d);
    var h=d.getBoundingClientRect().height; d.remove();
    var p=document.createElement('div');
    p.style.cssText='position:absolute;visibility:hidden;height:100%;top:0;left:0';
    document.documentElement.appendChild(p);
    var ph=p.getBoundingClientRect().height; p.remove();
    return JSON.stringify({iw:innerWidth,ih:innerHeight,vh100:h,pct100:ph,
      docH:document.documentElement.clientHeight,bodyH:document.body?document.body.clientHeight:-1,
      dpr:window.devicePixelRatio,chromeStub:!!(window.chrome&&window.chrome.runtime)});
  }catch(e){ return 'probe failed '+e; }
})();
"""

    val pauseVideosScript =
        "(function(){var v=document.querySelectorAll('video');for(var i=0;i<v.length;i++){try{v[i].pause();}catch(e){}}})();"
}
