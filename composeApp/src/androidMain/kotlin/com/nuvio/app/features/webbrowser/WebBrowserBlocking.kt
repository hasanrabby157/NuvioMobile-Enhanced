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

    val pauseVideosScript =
        "(function(){var v=document.querySelectorAll('video');for(var i=0;i<v.length;i++){try{v[i].pause();}catch(e){}}})();"
}
