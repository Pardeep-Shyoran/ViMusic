package it.vfsfitvnm.vimusic

import android.content.Context
import android.database.Cursor
import androidx.media3.common.MediaItem
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import it.vfsfitvnm.vimusic.models.Format
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseMigrationTest {

    @Test
    fun `database annotation targets version 24`() {
        val dbAnnotation = DatabaseInitializer::class.java.getAnnotation(androidx.room.Database::class.java)
        assertNotNull(dbAnnotation)
        assertEquals(24, dbAnnotation!!.version)
        assertTrue(dbAnnotation.exportSchema)
    }

    @Test
    fun `DatabaseInitializer invoke accepts Context parameter without context receivers`() {
        val invokeMethod = DatabaseInitializer.Companion::class.java.getDeclaredMethod(
            "invoke",
            Context::class.java
        )
        assertNotNull(invokeMethod)
    }

    @Test
    fun `From23To24Migration executes all corruption repairs and QueuedMediaItem nullability update`() {
        val executedSql = mutableListOf<String>()
        val db = recordingSupportSQLiteDatabase(executedSql)

        val migration = DatabaseInitializer.From23To24Migration()
        assertEquals(23, migration.startVersion)
        assertEquals(24, migration.endVersion)

        migration.migrate(db)

        assertTrue(executedSql.contains("DELETE FROM SongAlbumMap WHERE albumId = 'null'"))
        assertTrue(executedSql.contains("DELETE FROM Album WHERE id = 'null'"))
        assertTrue(executedSql.contains("DELETE FROM Lyrics WHERE fixed IS NULL AND synced IS NULL"))
        assertTrue(
            executedSql.any {
                it.contains("UPDATE Format SET contentLength = CASE WHEN contentLength IS NULL OR contentLength < 0 THEN NULL ELSE CAST(ROUND(contentLength) AS INTEGER) END WHERE typeof(contentLength) = 'real'")
            }
        )
        assertTrue(
            executedSql.any {
                it.contains("CREATE TABLE IF NOT EXISTS `QueuedMediaItem_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaItem` BLOB, `position` INTEGER)")
            }
        )
        assertTrue(executedSql.contains("DROP TABLE QueuedMediaItem"))
        assertTrue(executedSql.contains("ALTER TABLE QueuedMediaItem_new RENAME TO QueuedMediaItem"))
    }

    @Test
    fun `From8To9Migration filters null browseIds before migrating albums and artists`() {
        val executedSql = mutableListOf<String>()
        val queriedSql = mutableListOf<String>()
        val db = recordingSupportSQLiteDatabase(executedSql, queriedSql)

        val migration = DatabaseInitializer.From8To9Migration()
        assertEquals(8, migration.startVersion)
        assertEquals(9, migration.endVersion)

        migration.migrate(db)

        assertTrue(
            queriedSql.any {
                it.contains("FROM Info JOIN Song ON Info.id = Song.albumId WHERE browseId IS NOT NULL")
            }
        )
        assertTrue(
            queriedSql.any {
                it.contains("FROM Info JOIN SongWithAuthors ON Info.id = SongWithAuthors.authorInfoId WHERE browseId NOT NULL")
            }
        )
        assertTrue(executedSql.contains("DROP TABLE Info;"))
        assertTrue(executedSql.contains("DROP TABLE SongWithAuthors;"))
    }

    @Test
    fun `From22To23Migration skips rows where both lyrics and synchronizedLyrics are null`() {
        val executedSql = mutableListOf<String>()
        val queriedSql = mutableListOf<String>()
        val db = recordingSupportSQLiteDatabase(executedSql, queriedSql)

        val migration = DatabaseInitializer.From22To23Migration()
        assertEquals(22, migration.startVersion)
        assertEquals(23, migration.endVersion)

        migration.migrate(db)

        assertTrue(
            queriedSql.any {
                it.contains("SELECT id, lyrics, synchronizedLyrics FROM Song WHERE lyrics IS NOT NULL OR synchronizedLyrics IS NOT NULL")
            }
        )
        assertTrue(executedSql.contains("DROP TABLE Song;"))
        assertTrue(executedSql.contains("ALTER TABLE Song_new RENAME TO Song;"))
    }

    @Test
    fun `DAO queries guard trending division by zero, allow nullable contentLength, and coalesce Format updates`() {
        val trendingMethod = Database::class.java.getDeclaredMethod("trending", Long::class.javaPrimitiveType)
        val trendingQuery = trendingMethod.getAnnotation(Query::class.java)!!.value
        assertTrue(trendingQuery.contains("MAX(((:now - timestamp) / 86400000) + 1, 1)"))

        val offlineMethod = Database::class.java.getDeclaredMethod("songsWithContentLength")
        val offlineQuery = offlineMethod.getAnnotation(Query::class.java)!!.value
        assertTrue(offlineQuery.contains("LEFT JOIN Format"))

        val updateFormatMethod = Database::class.java.getDeclaredMethod(
            "updateFormatMetadata",
            String::class.java,
            Integer::class.java,
            String::class.java,
            java.lang.Long::class.java,
            java.lang.Long::class.java,
            java.lang.Long::class.java,
            java.lang.Float::class.java
        )
        val updateQuery = updateFormatMethod.getAnnotation(Query::class.java)!!.value
        listOf("itag", "mimeType", "bitrate", "contentLength", "lastModified", "loudnessDb").forEach { col ->
            assertTrue("Expected COALESCE for $col", updateQuery.contains("$col = COALESCE(:$col, $col)"))
        }

        val insertIgnoreMethod = Database::class.java.getDeclaredMethod("insertFormatIgnore", Format::class.java)
        assertEquals(
            OnConflictStrategy.IGNORE,
            insertIgnoreMethod.getAnnotation(Insert::class.java)!!.onConflict
        )

        val upsertMethod = Database::class.java.getDeclaredMethod(
            "upsertFormatMetadata",
            String::class.java,
            Integer::class.java,
            String::class.java,
            java.lang.Long::class.java,
            java.lang.Long::class.java,
            java.lang.Float::class.java,
            MediaItem::class.java,
            java.lang.Long::class.java
        )
        assertNotNull(upsertMethod.getAnnotation(Transaction::class.java))
    }

    @Test
    fun `Converters mediaItemFromByteArray handles null, empty, and corrupt byte arrays without throwing`() {
        assertNull(Converters.mediaItemFromByteArray(null))
        assertNull(Converters.mediaItemFromByteArray(byteArrayOf()))
        assertNull(Converters.mediaItemFromByteArray(byteArrayOf(0x01, 0x02, 0x03, 0x04)))
        assertNull(Converters.mediaItemToByteArray(null))
    }

    private fun recordingSupportSQLiteDatabase(
        executedSql: MutableList<String>,
        queriedSql: MutableList<String> = mutableListOf()
    ): SupportSQLiteDatabase {
        val emptyCursor = Proxy.newProxyInstance(
            Cursor::class.java.classLoader,
            arrayOf(Cursor::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "moveToNext", "moveToFirst" -> false
                "close" -> Unit
                "getCount" -> 0
                else -> defaultReturnValue(method.returnType)
            }
        } as Cursor

        return Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String
                    if (sql != null) executedSql += sql
                    Unit
                }
                "query" -> {
                    when (val firstArg = args?.firstOrNull()) {
                        is String -> queriedSql += firstArg
                        is SupportSQLiteQuery -> queriedSql += firstArg.sql
                    }
                    emptyCursor
                }
                else -> defaultReturnValue(method.returnType)
            }
        } as SupportSQLiteDatabase
    }

    private fun defaultReturnValue(returnType: Class<*>): Any? = when (returnType) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        Unit::class.java, Void.TYPE -> Unit
        else -> null
    }
}
