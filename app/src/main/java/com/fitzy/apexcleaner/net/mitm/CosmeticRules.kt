package com.fitzy.apexcleaner.net.mitm

/** What gets added to web pages: a style rule that hides well-known ad containers, and two tiny stubs that stop ad scripts erroring. */
object CosmeticRules {
    /** Conservative selectors (ad-network containers and obvious ad boxes). Wide guesses are left out so real content is not hidden. */
    val hideSelectors = listOf(
        "ins.adsbygoogle", ".adsbygoogle", "[id^=\"google_ads_iframe\"]", "[id^=\"div-gpt-ad\"]", ".google-auto-placed", "[data-google-query-id]",
        "iframe[src*=\"doubleclick.net\"]", "iframe[src*=\"googlesyndication.com\"]", "iframe[src*=\"adservice.google.\"]", "iframe[src*=\"amazon-adsystem.com\"]",
        "[data-ad-slot]", "[data-ad-client]", ".ad-banner", ".ad-container", ".advertisement", ".adsbox", "#ad-banner", ".banner-ad", ".top-ads-container",
        ".taboola-widget", "[id^=\"taboola-\"]", "[id^=\"outbrain\"]", ".OUTBRAIN", "[id^=\"google_image_div\"]")

    /** Plain "hide this element" lines from EasyList (generic ones only, no site-specific or script-style rules). */
    @Volatile private var easyList: List<String> = emptyList()
    private const val MAX_EASY = 1500

    fun loadEasyList(lines: Sequence<String>) {
        easyList = lines.filter { it.startsWith("##") }.map { it.substring(2).trim() }
            .filter { it.isNotEmpty() && it.length <= 200 && !it.contains(Regex("""[{}\\]|:has|:-abp|:xpath|:contains|:matches|:not\(|:style|\+js""")) }
            .take(MAX_EASY).toList()
    }

    fun css() = (hideSelectors + easyList).joinToString(",") + "{display:none!important;height:0!important}"

    /** Not a full scriptlet engine: only stubs the Google ad queue and a common "can ads run" flag. */
    fun script() = "window.adsbygoogle=window.adsbygoogle||{push:function(){}};window.canRunAds=true;" + SCRIPTLETS + WALL_SCRIPT

    /**
     * Small scriptlets in the spirit of AdGuard's: quiet the ad-slot queue (googletag) and drop tracking beacons sent to ad networks,
     * so ad scripts end quietly instead of retrying. Page requests themselves are untouched.
     */
    const val SCRIPTLETS = "(function(){try{var g=window.googletag=window.googletag||{};g.cmd=g.cmd||[];g.cmd.push=function(f){};" +
        "var bad=/doubleclick\\.net|googlesyndication\\.com|google-analytics\\.com|adservice\\.google|amazon-adsystem\\.com|taboola\\.com|outbrain\\.com|criteo\\.(com|net)|adnxs\\.com|scorecardresearch\\.com/i;" +
        "var sb=navigator.sendBeacon;if(sb){navigator.sendBeacon=function(u){try{if(bad.test(String(u)))return true}catch(x){}return sb.apply(navigator,arguments)}}}catch(x){}})();"

    /**
     * Removes "please turn off your ad blocker" pop-ups: only a fixed, page-covering box whose short text mentions an ad blocker is hidden,
     * then page scrolling is given back. Ordinary pop-ups (cookies, sign-in, newsletters) do not match and are left alone.
     */
    const val WALL_SCRIPT = "(function(){var re=/ad[\\s-]?block|ads? blocker|disable (your )?ad|turn off (your )?ad|allow ads|whitelist (this|our) (site|page)/i;" +
        "function sweep(){try{var hit=false;var els=document.querySelectorAll('div,section,aside,dialog');" +
        "for(var i=0;i<els.length;i++){var e=els[i];if(e.dataset.apexWall)continue;var cs=getComputedStyle(e);" +
        "if((cs.position!=='fixed'&&cs.position!=='absolute')||e.offsetWidth<window.innerWidth*0.6||e.offsetHeight<window.innerHeight*0.25)continue;" +
        "var t=e.innerText||'';if(t.length<600&&re.test(t)){e.dataset.apexWall='1';e.style.setProperty('display','none','important');hit=true}}" +
        "if(hit){[document.documentElement,document.body].forEach(function(n){if(n){n.style.setProperty('overflow','auto','important');n.style.setProperty('position','static','important')}})}}catch(x){}}" +
        "var t0=null;function later(){if(t0)return;t0=setTimeout(function(){t0=null;sweep()},300)}" +
        "document.addEventListener('DOMContentLoaded',sweep);new MutationObserver(later).observe(document,{childList:true,subtree:true});setTimeout(sweep,1500)})();"

    /** Puts the style and script just before </head> (else after <head>, else before <body>). Null if the page has none of those. */
    fun inject(html: ByteArray, nonce: String, extraHtml: String = ""): ByteArray? {
        val s = String(html, Charsets.ISO_8859_1)
        val low = s.lowercase()
        val add = "<style nonce=\"$nonce\">${css()}</style><script nonce=\"$nonce\">${script()}</script>$extraHtml"
        val at = low.indexOf("</head>").takeIf { it >= 0 }
            ?: low.indexOf("<head").takeIf { it >= 0 }?.let { h -> low.indexOf('>', h).takeIf { it >= 0 }?.plus(1) }
            ?: low.indexOf("<body").takeIf { it >= 0 } ?: return null
        return (s.substring(0, at) + add + s.substring(at)).toByteArray(Charsets.ISO_8859_1)
    }

    /** Lets our own style and script run under the page's Content-Security-Policy by adding a one-time nonce. Nothing else is loosened. */
    fun patchCsp(policy: String, nonce: String): String {
        val dirs = policy.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val names = dirs.map { it.substringBefore(' ').lowercase() }
        val needDefault = ("style-src" !in names && "style-src-elem" !in names) || ("script-src" !in names && "script-src-elem" !in names)
        val targets = setOf("script-src", "script-src-elem", "style-src", "style-src-elem") + if (needDefault) setOf("default-src") else emptySet()
        return dirs.joinToString("; ") { d ->
            val n = d.substringBefore(' ').lowercase()
            // A nonce makes browsers ignore 'unsafe-inline', which un-styles pages that rely on it. Those pages already allow our tag, so leave them alone.
            val relies = d.contains("'unsafe-inline'", true) && !d.contains("'nonce-", true) && !d.contains("'sha", true)
            if (n in targets && !d.contains("'none'") && !relies) "$d 'nonce-$nonce'" else d
        }
    }
}
