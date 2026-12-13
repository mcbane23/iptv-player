package com.bane23.iptvplayer.data.db

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Migracija mora da napravi tabele tačno kakve ih Room očekuje, inače se baza posle nadogradnje ne otvara.
 * Room ovde nema svoj test za migracije (nema instrumentacije), pa se SQL migracije poredi sa SQL-om koji
 * Room generiše u `AppDatabase_Impl` pri prevođenju.
 */
class MigrationSchemaTest {
    private val generated: String by lazy {
        val roots = listOf(File("build/generated"), File("app/build/generated"))
        val file = roots.filter { it.isDirectory }
            .flatMap { root -> root.walkTopDown().filter { it.name.startsWith("AppDatabase_Impl.") }.toList() }
            .firstOrNull()
        checkNotNull(file) { "AppDatabase_Impl nije nađen u build/generated" }
        file.readText()
    }

    @Test
    fun `vod_items table matches Room`() {
        assertTrue(VodItemsSql.CREATE_TABLE, VodItemsSql.CREATE_TABLE in generated)
        for (index in VodItemsSql.CREATE_INDICES) assertTrue(index, index in generated)
    }

    @Test
    fun `search indices match Room`() {
        for (index in SearchIndexSql.CREATE) assertTrue(index, index in generated)
        // Stari indeksi koje migracija briše Room više ne pravi.
        assertTrue("`index_vod_items_playlistId_kind_position`" !in generated)
        assertTrue("`index_epg_programs_playlistId_channelKey_startMs`" !in generated)
    }

    @Test
    fun `vod_search table and triggers match Room`() {
        assertTrue(VodSearchSql.CREATE_TABLE, VodSearchSql.CREATE_TABLE in generated)
        for (trigger in VodSearchSql.TRIGGERS) assertTrue(trigger, trigger in generated)
    }

    @Test
    fun `epg_import table matches Room`() {
        assertTrue(EpgImportSql.CREATE_TABLE, EpgImportSql.CREATE_TABLE in generated)
    }

    @Test
    fun `short write tables match Room`() {
        for (sql in ShortWritesSql.CREATE) assertTrue(sql, sql in generated)
    }

    @Test
    fun `new channel columns match Room`() {
        val channels = generated.lines().first { "CREATE TABLE IF NOT EXISTS `channels`" in it }
        for (column in listOf(
            "`searchName` TEXT NOT NULL DEFAULT ''",
            "`userHidden` INTEGER NOT NULL DEFAULT 0",
            "`categoryFlags` INTEGER NOT NULL DEFAULT 0",
        )) {
            assertTrue(column, column in channels)
        }
    }
}
