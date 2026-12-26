package com.bane23.iptvplayer.data.diag

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class NetUsageTest {
    private fun kind(url: String) = NetUsage.kindOf(url.toHttpUrl())

    @Test
    fun recognizesProviderRequests() {
        assertEquals(NetUsage.Kind.GUIDE, kind("http://example.test/xmltv.php?username=a&password=b"))
        assertEquals(NetUsage.Kind.GUIDE, kind("https://example.test/guide.xml.gz"))
        assertEquals(NetUsage.Kind.LIST, kind("http://example.test/get.php?username=a&password=b&type=m3u_plus"))
        assertEquals(NetUsage.Kind.LIST, kind("http://example.test/player_api.php?username=a&password=b&action=get_live_streams"))
        assertEquals(NetUsage.Kind.CATALOG, kind("http://example.test/player_api.php?username=a&password=b&action=get_vod_streams"))
        assertEquals(NetUsage.Kind.CATALOG, kind("http://example.test/player_api.php?username=a&password=b&action=get_series"))
        assertEquals(NetUsage.Kind.OTHER, kind("https://api.example.test/sync/history"))
    }
}
