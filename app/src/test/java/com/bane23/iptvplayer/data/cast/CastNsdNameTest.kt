package com.bane23.iptvplayer.data.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class CastNsdNameTest {
    @Test
    fun nsdNameHasPrefix() {
        assertEquals("Glowbox Dnevna soba", CastServer.nsdName("Dnevna soba"))
    }

    @Test
    fun displayNameStripsPrefixAndRetrySuffix() {
        assertEquals("Projektor 4", CastServer.displayName("Glowbox Projektor 4"))
        assertEquals("Projektor 4", CastServer.displayName("Glowbox Projektor 4 #2"))
        assertEquals("Projektor 4", CastServer.displayName("Glowbox Projektor 4 (2)"))
    }

    @Test
    fun displayNameKeepsOldNames() {
        assertEquals("Stari TV", CastServer.displayName("Stari TV"))
    }
}
