package com.bane23.iptvplayer.data.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Izmišljeni nazivi kanala, ekipa i takmičenja. */
class SportMatchTest {

    private fun parse(
        title: String,
        channel: String = "Gama Sport 1",
        epgCategory: String? = null,
        description: String? = null,
        category: String? = null,
    ) = SportMatch.parse(title, description, epgCategory, channel, category)

    @Test
    fun `recognises sport channels by name or list category`() {
        assertTrue(SportMatch.isSportChannel("Gama Sport 1 HD", null))
        assertTrue(SportMatch.isSportChannel("Arena Premium 2", null))
        assertTrue(SportMatch.isSportChannel("SK 3", null))
        assertTrue(SportMatch.isSportChannel("Kanal Alfa HD", "RS | Sport"))
        assertTrue(SportMatch.isSportChannel("Спорт 1", null))
        assertFalse(SportMatch.isSportChannel("Kanal Alfa HD", "Filmovi"))
    }

    @Test
    fun `match on a sport channel`() {
        val info = parse("Plavi Grad - Severni Lav")!!
        assertEquals("Plavi Grad – Severni Lav", info.match)
        assertNull(info.competition)
        assertEquals(SportKind.OTHER, info.kind)
    }

    @Test
    fun `labels give sport and competition`() {
        val info = parse("Fudbal: Evropski kup: Crvena Luka – Zlatno Polje (U)")!!
        assertEquals("Crvena Luka – Zlatno Polje", info.match)
        assertEquals("Evropski kup", info.competition)
        assertEquals(SportKind.FOOTBALL, info.kind)
    }

    @Test
    fun `live markers are removed and extra goes to competition`() {
        val info = parse("UŽIVO Zvezdani Most vs. Rečni Vukovi (četvrtfinale)", epgCategory = "Sports, Basketball")!!
        assertEquals("Zvezdani Most – Rečni Vukovi", info.match)
        assertEquals("četvrtfinale", info.competition)
        assertEquals(SportKind.BASKETBALL, info.kind)
    }

    @Test
    fun `text after comma is extra information`() {
        val info = parse("M. Horvat - L. Brandt, polufinale", channel = "Gama Tenis")!!
        assertEquals("M. Horvat – L. Brandt", info.match)
        assertEquals("polufinale", info.competition)
        assertEquals(SportKind.TENNIS, info.kind)
    }

    @Test
    fun `kind falls back to channel name and description`() {
        assertEquals(SportKind.BASKETBALL, parse("Jug - Sever", channel = "Gama Košarka")!!.kind)
        assertEquals(SportKind.HANDBALL, parse("Jug - Sever", description = "Rukomet, prva liga, 3. kolo.")!!.kind)
        assertEquals(SportKind.WATER_POLO, parse("Jug - Sever", description = "Vaterpolo prvenstvo")!!.kind)
    }

    @Test
    fun `match on a general channel needs a sport hint`() {
        assertNull(parse("Ljubav - Mržnja", channel = "Kanal Alfa"))
        val labelled = parse("Fudbal: Jug - Sever", channel = "Kanal Alfa")!!
        assertEquals(SportKind.FOOTBALL, labelled.kind)
        assertEquals(SportKind.OTHER, parse("Jug - Sever", channel = "Kanal Alfa", epgCategory = "Sport")!!.kind)
    }

    @Test
    fun `repeats, previews and shows are skipped`() {
        assertNull(parse("Plavi Grad - Severni Lav (R)"))
        assertNull(parse("Snimak: Plavi Grad - Severni Lav"))
        assertNull(parse("Najava: Plavi Grad - Severni Lav"))
        assertNull(parse("Highlights: Plavi Grad - Severni Lav"))
        assertNull(parse("Studio - pre utakmice"))
    }

    @Test
    fun `titles that are not matches are skipped`() {
        assertNull(parse("Sportski pregled dana"))
        assertNull(parse("Fudbal - Liga šampiona"))
        assertNull(parse("Velika serija - epizoda 5"))
        assertNull(parse("Dokumentarac - Part 2"))
        assertNull(parse("Rezultat - 2:1"))
        assertNull(parse("Plavi Grad - Severni Lav - Jug"))
    }

    @Test
    fun `same match on two channels has the same key`() {
        val a = parse("Plavi Grad - Severni Lav")!!
        val b = parse("Fudbal: Plavi grad – Severni lav (U)", channel = "Gama Sport 1 HD")!!
        assertEquals(SportMatch.sameMatchKey(a, 1_000), SportMatch.sameMatchKey(b, 1_000))
    }

    @Test
    fun `sport categories`() {
        assertTrue(SportMatch.isSportCategory("Sports"))
        assertTrue(SportMatch.isSportCategory("Fudbal"))
        assertFalse(SportMatch.isSportCategory("Film, Drama"))
        assertFalse(SportMatch.isSportCategory(null))
    }
}

class SportScheduleTest {

    private fun row(id: Long, channel: String, title: String, start: Long = 1_000) = com.bane23.iptvplayer.data.db.SportRow(
        channelId = id,
        channelName = channel,
        logo = null,
        playlistId = 1,
        stableKey = "k$id",
        categoryName = "Sport",
        startMs = start,
        stopMs = start + 7_200_000,
        title = title,
        description = null,
        epgCategory = null,
    )

    @Test
    fun `same match on several channels becomes one event`() {
        val events = SportSchedule.events(
            listOf(
                row(1, "Gama Sport 1", "Plavi Grad - Severni Lav"),
                row(2, "Gama Sport 1 HD", "Fudbal: Plavi Grad – Severni Lav (U)"),
                row(3, "Gama Sport 2", "Jug - Sever"),
                row(4, "Gama Sport 3", "Sportski pregled"),
                row(5, "Gama Sport 1", "Plavi Grad - Severni Lav", start = 500),
            ),
        )
        assertEquals(listOf(500L, 1_000L, 1_000L), events.map { it.startMs })
        assertEquals(listOf(1L, 2L), events[1].channels.map { it.channelId })
        assertEquals("1|k1|1000", events[1].reminderKey())
        assertTrue(events[1].isLive(1_500))
        assertFalse(events[1].isLive(500))
    }
}
