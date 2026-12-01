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
        assertEquals(SportMatch.sameMatchKey(a), SportMatch.sameMatchKey(b))
    }

    @Test
    fun `foreign guide words give the sport`() {
        assertEquals(SportKind.FOOTBALL, parse("Plavi Grad – 1. FC Sever", description = "DFB-Pokal, 2. Runde")!!.kind)
        assertEquals(SportKind.BASKETBALL, parse("Plavi Grad – Sever", description = "Koszykówka mężczyzn")!!.kind)
        assertEquals(SportKind.VOLLEYBALL, parse("Plavi Grad – Sever", description = "Siatkówka, PlusLiga")!!.kind)
        assertEquals(SportKind.OTHER, parse("Am. nogomet (M): Zlatni – Srebrni")!!.kind)
        assertEquals(SportKind.OTHER, parse("1st ODI Jug – Sever", channel = "Gama Cricket")!!.kind)
    }

    @Test
    fun `competition in brackets or after comma also gives the sport`() {
        assertEquals(SportKind.HANDBALL, parse("Jug – Sever (EHF Liga)", channel = "Kanal Alfa")!!.kind)
    }

    @Test
    fun `league and round before the home team go to competition`() {
        val info = parse("BSL (26-27) 04.Hafta Plavi Basket – Sever")!!
        assertEquals("Plavi Basket – Sever", info.match)
        assertEquals("BSL (26-27) 04.Hafta", info.competition)
        assertEquals(SportKind.BASKETBALL, info.kind)
    }

    @Test
    fun `dates and shows are not teams`() {
        assertNull(parse("Tue, 12/1 – The Big Talk Show"))
        assertNull(parse("Sre 3. 12. – Jutarnji program"))
        assertNull(parse("Plavi Grad – Severni Lav 28/11/26"))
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

    private val min = 60_000L

    private fun row(id: Long, channel: String, title: String, start: Long, length: Long = 110 * min) =
        com.bane23.iptvplayer.data.db.SportRow(
            channelId = id,
            channelName = channel,
            logo = null,
            playlistId = 1,
            stableKey = "k$id",
            categoryName = "Sport",
            startMs = start,
            stopMs = start + length,
            title = title,
            description = null,
            epgCategory = null,
        )

    @Test
    fun `overlapping airings are one event and later ones are replays`() {
        val t = 1_000 * min
        val events = SportSchedule.events(
            listOf(
                row(1, "Gama Sport 1", "Plavi Grad - Severni Lav", start = t),
                row(2, "Gama Sport 1 HD", "Fudbal: Plavi Grad – Severni Lav (U)", start = t + 5 * min),
                row(3, "Gama Sport 2", "Jug - Sever", start = t),
                row(4, "Gama Sport 3", "Sportski pregled", start = t),
                row(5, "Gama Sport 3", "Plavi Grad - Severni Lav", start = t + 180 * min),
                row(1, "Gama Sport 1", "Plavi Grad - Severni Lav", start = t + 10 * min),
            ),
            now = t,
        )
        assertEquals(2, events.size)
        val match = events.first { it.info.match.startsWith("Plavi") }
        assertEquals(listOf(1L, 2L), match.channels.map { it.channelId })
        assertEquals(SportKind.FOOTBALL, match.info.kind)
        assertEquals("1|k1|${t}", match.reminderKey())
        assertTrue(match.isLive(t + min))
        assertFalse(match.isLive(t - min))
    }

    @Test
    fun `replay is hidden when the live airing already ended`() {
        val t = 1_000 * min
        val events = SportSchedule.events(
            listOf(
                row(1, "Gama Sport 1", "Jug - Sever", start = t),
                row(2, "Gama Sport 2", "Jug - Sever", start = t + 300 * min),
            ),
            now = t + 200 * min,
        )
        assertTrue(events.isEmpty())
    }
}
