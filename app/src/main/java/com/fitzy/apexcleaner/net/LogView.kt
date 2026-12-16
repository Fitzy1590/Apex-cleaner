package com.fitzy.apexcleaner.net

/** Plain-English labels and filtering for the Network Logs screen. */
object LogView {
    private val ads = listOf("doubleclick", "googlesyndication", "googleadservices", "adservice", "unityads", "vungle", "inmobi", "applovin", "mopub", "taboola", "outbrain", "criteo", "adnxs", "adsrvr", "amazon-adsystem", "chartboost", "ironsrc", "pubmatic", "openx", "rubicon", "smaato", "admob", "ads.", ".ads", "adserver", "advert")
    private val analytics = listOf("analytics", "crashlytics", "app-measurement", "scorecardresearch", "mixpanel", "flurry", "appsflyer", "adjust", "branch.io", "kochava", "hotjar", "segment", "telemetry", "metrics", "stats.", "measure", "sentry", "bugsnag", "amplitude", "firebase-settings")
    private val tvSpy = listOf("samsungacr", "lgsmartad", "lgtvsdp", "tvinteractive", "samsungads", "acr.")

    // Names that apps need to log in, pay, stay connected or load content. A guess from the name only.
    private val strong = listOf("login", "auth", "oauth", "accounts.", "sso", "pay", "checkout", "captive", "connectivity", "ocsp", "ntp", "fcm", "mtalk", "remoteconfig", "installations", "license", "drm", "gateway")
    private val weak = listOf("cdn", "api", ".api", "api.", "static", "assets", "config", "update", "cloudfront", "akamai", "fastly", "gstatic", "img", "image", "media", "content")

    enum class Risk(val label: String) { SAFE("Likely safe to block"), UNSURE("Not sure"), CHECK("May break things") }

    /** Rule-of-thumb guess from the name alone, never a certainty. Reason is shown next to the label. */
    fun risk(domain: String): Pair<Risk, String> {
        val d = domain.lowercase()
        strong.firstOrNull { it in d }?.let { return Risk.CHECK to "name looks like login, payment or connection checks" }
        if (tvSpy.any { it in d } || ads.any { it in d } || analytics.any { it in d }) return Risk.SAFE to "looks like ${category(d).lowercase()}"
        weak.firstOrNull { it in d }?.let { return Risk.CHECK to "name looks like content or settings the app may need" }
        return Risk.UNSURE to "unknown name; allow it if the app misbehaves"
    }

    fun category(domain: String): String {
        val d = domain.lowercase()
        return when {
            tvSpy.any { it in d } -> "TV tracking"
            ads.any { it in d } -> "Ads"
            analytics.any { it in d } -> "Analytics"
            else -> "Tracker"
        }
    }

    /** Newest first. Search matches any part of the name. "Blocked only" keeps names that were blocked or that you blocked. */
    fun filter(items: List<DomainStat>, query: String, blockedOnly: Boolean, rules: Map<String, Rule>): List<DomainStat> {
        val q = query.trim().lowercase()
        return items.filter { q.isEmpty() || q in it.domain }
            .filter { !blockedOnly || it.blocked > 0 || rules[it.domain] == Rule.DENY }
            .sortedByDescending { it.last }
    }
}
