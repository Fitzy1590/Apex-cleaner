package com.fitzy.apexcleaner.net

import org.junit.Assert.assertEquals
import org.junit.Test

class LogViewNeedTest {
    private fun n(d: String, p: String = "") = LogView.need(d, p).first
    @Test fun adsNotNeeded() = assertEquals(LogView.Need.NOT_NEEDED, n("ads.doubleclick.net"))
    @Test fun loginEssential() = assertEquals(LogView.Need.ESSENTIAL, n("login.example.com"))
    @Test fun loginBeatsTrackerWords() = assertEquals(LogView.Need.ESSENTIAL, n("auth.analytics.example.com"))
    @Test fun cdnLikely() = assertEquals(LogView.Need.LIKELY, n("d1.cloudfront.net"))
    @Test fun ownServerLikely() = assertEquals(LogView.Need.LIKELY, n("video.spotify.com", "com.spotify.music"))
    @Test fun ownAdsStillNotNeeded() = assertEquals(LogView.Need.NOT_NEEDED, n("ads.spotify.com", "com.spotify.music"))
    @Test fun unknownUnsure() = assertEquals(LogView.Need.UNSURE, n("zzz.example.org", "com.other.app"))
}
