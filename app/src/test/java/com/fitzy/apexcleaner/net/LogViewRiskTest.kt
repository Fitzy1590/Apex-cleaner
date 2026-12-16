package com.fitzy.apexcleaner.net

import org.junit.Assert.assertEquals
import org.junit.Test

class LogViewRiskTest {
    @Test fun adsAreSafe() = assertEquals(LogView.Risk.SAFE, LogView.risk("ads.doubleclick.net").first)
    @Test fun loginMayBreak() = assertEquals(LogView.Risk.CHECK, LogView.risk("login.example.com").first)
    @Test fun loginBeatsTrackerWords() = assertEquals(LogView.Risk.CHECK, LogView.risk("auth.analytics.example.com").first)
    @Test fun cdnMayBreak() = assertEquals(LogView.Risk.CHECK, LogView.risk("d1.cloudfront.net").first)
    @Test fun unknownUnsure() = assertEquals(LogView.Risk.UNSURE, LogView.risk("zzz.example.org").first)
}
