package com.fitzy.apexcleaner.core

import android.content.Context

/** Simple on/off choices from the Settings page, kept on the device. */
object AppSettings {
    /** On Android TV the shield defaults to light mode (lookups only) so video never goes through the relay (owner choice 2026-12-18). */
    private fun isTv(ctx: Context) = (ctx.getSystemService(Context.UI_MODE_SERVICE) as android.app.UiModeManager).currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Weekly automatic sleep for long-unused apps. Off until switched on; runs only while charging and idle. */
    fun autoSleep(ctx: Context) = p(ctx).getBoolean("auto_sleep", false)
    fun setAutoSleep(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("auto_sleep", on).apply()

    /** "rare" (gentle) or "restricted" (deep). */
    fun sleepLevel(ctx: Context) = p(ctx).getString("sleep_level", "rare")?.takeIf { it == "rare" || it == "restricted" } ?: "rare"
    fun setSleepLevel(ctx: Context, level: String) = p(ctx).edit().putString("sleep_level", level).apply()

    fun nightClean(ctx: Context) = p(ctx).getBoolean("night_clean", true)
    fun setNightClean(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("night_clean", on).apply()

    fun encryptedDns(ctx: Context) = p(ctx).getBoolean("doh", true)
    fun setEncryptedDns(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("doh", on).apply()

    /** Ask the lookup server of the Wi-Fi or mobile network first (fastest, but those lookups are not encrypted). Off by default. */
    fun routerDns(ctx: Context) = p(ctx).getBoolean("router_dns", false)
    fun setRouterDns(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("router_dns", on).apply()

    /** Blocked names answered "this site does not exist" (most ad kits then report "no ad" and collapse the slot). On by default. */
    fun nxdomainReply(ctx: Context) = p(ctx).getBoolean("nxdomain", true)
    fun setNxdomainReply(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("nxdomain", on).apply()

    /** Stops apps sidestepping the shield with their own private lookup service or a hard-wired public one (they fall back to the phone's lookup). On by default. */
    fun blockSidestep(ctx: Context) = p(ctx).getBoolean("block_sidestep", true)
    fun setBlockSidestep(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("block_sidestep", on).apply()

    /** Lets the small ad-blocker-detection scripts load so sites show the page instead of "please allow ads". On by default. */
    fun allowAdblockChecks(ctx: Context) = p(ctx).getBoolean("allow_adblock_checks", true)
    fun setAllowAdblockChecks(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("allow_adblock_checks", on).apply()

    /** Cover leftover empty ad boxes (needs the Accessibility service switched on). Off by default. */
    fun hideAdBoxes(ctx: Context) = p(ctx).getBoolean("hide_ad_boxes", false)
    fun setHideAdBoxes(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("hide_ad_boxes", on).apply()

    /** Close or black out "we noticed ads aren't being displayed" notices in web browsers (needs the Accessibility service). Off by default. */
    fun hideAdNotices(ctx: Context) = p(ctx).getBoolean("hide_ad_notices", false)
    fun setHideAdNotices(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("hide_ad_notices", on).apply()

    /** Streaming priority (speed limiter for other apps while a video, music or game app is on screen). On by default. */
    fun limiter(ctx: Context) = p(ctx).getBoolean("limiter", !isTv(ctx))
    fun setLimiter(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("limiter", on).apply()

    /** Foreground boost: while you use an app, background apps in the shield share a slice of the connection (needs Streaming priority). On by default (owner request 2026-12-03). */
    fun foregroundBoost(ctx: Context) = p(ctx).getBoolean("foreground_boost", true)
    fun setForegroundBoost(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("foreground_boost", on).apply()

    /** Instant Mode (phone animations off via the Shizuku helper). Off by default. */
    fun instantMode(ctx: Context) = p(ctx).getBoolean("instant_mode", false)
    fun setInstantMode(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("instant_mode", on).apply()

    /** Smoothness level: "normal", "snappy" or "instant". Older installs that had Instant Mode on read as "instant". */
    fun smoothLevel(ctx: Context) = p(ctx).getString("smooth_level", if (instantMode(ctx)) "instant" else "normal").orEmpty()
    fun setSmoothLevel(ctx: Context, v: String) = p(ctx).edit().putString("smooth_level", v).apply()

    /** Web page cleaner for browsers (needs the local certificate installed in Android). Off by default. */
    fun httpsCleaner(ctx: Context) = p(ctx).getBoolean("https_cleaner", false)
    fun setHttpsCleaner(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("https_cleaner", on).apply()

    /** Paywall reader for news sites in browsers (needs the web page cleaner). Off by default. */
    fun paywallReader(ctx: Context) = p(ctx).getBoolean("paywall_reader", false)
    fun setPaywallReader(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("paywall_reader", on).apply()

    /** Soft chime when charging reaches the limit. Off by default. */
    fun chargeChime(ctx: Context) = p(ctx).getBoolean("charge_chime", false)
    fun setChargeChime(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("charge_chime", on).apply()

    /** Night data pause: after 30 minutes of screen-off, apps in the shield wait for the connection. Off by default. */
    fun nightPause(ctx: Context) = p(ctx).getBoolean("night_pause", false)
    fun setNightPause(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("night_pause", on).apply()

    /** Voice typing (swipe in on a phone, talk button on a TV). Off by default. */
    const val VOICE_KEY_ON = "voice_typing"
    fun prefs(ctx: Context) = p(ctx)
    fun voiceTyping(ctx: Context) = p(ctx).getBoolean(VOICE_KEY_ON, false)
    fun setVoiceTyping(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(VOICE_KEY_ON, on).apply()
    /** The TV remote button chosen for talking; 0 means the microphone keys. */
    fun voiceButton(ctx: Context) = p(ctx).getInt("voice_button", 0)
    fun setVoiceButton(ctx: Context, id: Int) = p(ctx).edit().putInt("voice_button", id).apply()
    /** While this time is in the future, the next remote button pressed becomes the talk button. */
    fun voiceLearnUntil(ctx: Context) = p(ctx).getLong("voice_learn_until", 0)
    fun setVoiceLearnUntil(ctx: Context, at: Long) = p(ctx).edit().putLong("voice_learn_until", at).apply()

    /** Country last picked for Location Spoof (two-letter code). Whether spoof is ON is never saved: it is off after every restart. */
    fun spoofCountry(ctx: Context) = p(ctx).getString("spoof_country", null)
    /** Apps that go through the spoof relay. Empty means every app. */
    fun spoofApps(ctx: Context): Set<String> = p(ctx).getStringSet("spoof_apps", null)?.toSet() ?: emptySet()
    fun setSpoofApps(ctx: Context, apps: Set<String>) = p(ctx).edit().putStringSet("spoof_apps", apps).apply()
    fun setSpoofCountry(ctx: Context, code: String?) = p(ctx).edit().putString("spoof_country", code).apply()
}
