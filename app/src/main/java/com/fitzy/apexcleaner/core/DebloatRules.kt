package com.fitzy.apexcleaner.core

/**
 * Debloater rules (owner request 2026-12-11). Pure logic, no Android calls, so it is unit-tested.
 *
 * Only SYSTEM apps are scanned (user-installed apps are handled by Stop / Sleepy apps).
 * - KEEP: phone-critical, protected, launcher/input/accessibility-style names. Never offered.
 * - SAFE: on the short, explicit list below (known preinstalled extras). Only group that can be disabled.
 * - CHECK: every other system app. Shown with a note, never disabled from this screen.
 *
 * "Disable" means Android's own `pm disable-user` (reversible with `pm enable`). Nothing is uninstalled.
 */
object DebloatRules {

    enum class Verdict(val label: String) {
        SAFE("Safe to turn off"),
        CHECK("Check first"),
        KEEP("Keep on"),
    }

    data class Rated(val pkg: String, val verdict: Verdict, val reason: String)

    /** Explicit, known preinstalled extras. Nothing is disabled unless it is on this list. */
    val SAFE_LIST: Map<String, String> = mapOf(
        "com.facebook.appmanager" to "Facebook app manager preinstalled by the phone maker",
        "com.facebook.services" to "Facebook background services preinstalled by the phone maker",
        "com.facebook.system" to "Facebook system helper preinstalled by the phone maker",
        "com.netflix.partner.activation" to "Netflix setup helper preinstalled by the phone maker",
        "com.amazon.mShop.android.shopping" to "Amazon shopping app preinstalled by the phone maker",
    )

    /** Name prefixes of system software the phone needs to work (calls, settings, updates, screen, input, security). */
    private val CRITICAL_PREFIXES = listOf(
        "android", "com.android.", "com.google.android.gms", "com.google.android.gsf", "com.google.android.apps.nexuslauncher",
        "com.google.android.inputmethod", "com.google.android.packageinstaller", "com.google.android.permissioncontroller",
        "com.google.android.tvlauncher", "com.google.android.leanback", "com.google.android.webview",
        "com.android.vending", "com.sec.android.app.launcher", "com.samsung.android.honeyboard", "com.samsung.android.incallui",
        "com.samsung.android.dialer", "com.samsung.android.messaging", "com.samsung.android.service.peoplestripe",
        "com.samsung.android.knox", "com.samsung.android.security", "com.samsung.android.sm", "com.samsung.android.authfw",
        "com.qualcomm.", "com.mediatek.", "com.google.android.as", "com.oneplus.", "com.oppo.", "com.miui.", "com.xiaomi.",
    )

    private val PROTECTED_WORDS = listOf("launcher", "keyboard", "inputmethod", "dialer", "phone", "telecom", "sms", "clock", "alarm", "timer", "systemui")

    fun rate(pkg: String, isProtected: Boolean, isLauncher: Boolean, isOwnOrHelper: Boolean): Rated {
        if (isOwnOrHelper) return Rated(pkg, Verdict.KEEP, "Part of Apex or its helper")
        if (isProtected) return Rated(pkg, Verdict.KEEP, "On your protected list or needed for alarms, clock or push")
        if (isLauncher) return Rated(pkg, Verdict.KEEP, "Home screen app")
        if (CRITICAL_PREFIXES.any { pkg.startsWith(it) }) return Rated(pkg, Verdict.KEEP, "Phone system software")
        val lower = pkg.lowercase()
        if (PROTECTED_WORDS.any { it in lower }) return Rated(pkg, Verdict.KEEP, "Looks like calls, messages, input, clock or screen software")
        SAFE_LIST[pkg]?.let { return Rated(pkg, Verdict.SAFE, it) }
        return Rated(pkg, Verdict.CHECK, "Preinstalled system app. Turning it off could break something; not offered here")
    }

    /** Only the explicit safe list may be disabled, and never a protected, critical or malformed name. */
    fun mayDisable(pkg: String, isProtected: Boolean): Boolean =
        !isProtected && SAFE_LIST.containsKey(pkg) && PerfRules.isPackageName(pkg) &&
            CRITICAL_PREFIXES.none { pkg.startsWith(it) } && !PerfRules.looksLikeAlarmApp(pkg)

    /** Parses `pm list packages -d` output ("package:x" lines) into the set of disabled names. */
    fun parseDisabled(out: String): Set<String> =
        out.lineSequence().map { it.trim() }.filter { it.startsWith("package:") }.map { it.removePrefix("package:") }.toSet()
}
