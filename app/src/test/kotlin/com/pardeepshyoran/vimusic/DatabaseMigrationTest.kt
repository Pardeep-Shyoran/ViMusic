package com.pardeepshyoran.vimusic

import android.content.Context
import android.database.Cursor
import androidx.media3.common.MediaItem
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.vimusic.models.Format
import com.pardeepshyoran.vimusic.utils.completed
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseMigrationTest {

    @Test
    fun `database annotation targets version 25`() {
        val impl = DatabaseInitializer_Impl()
        val createDelegate = DatabaseInitializer_Impl::class.java.getDeclaredMethod("createOpenDelegate").apply {
            isAccessible = true
        }
        val openDelegate = createDelegate.invoke(impl) as androidx.room.RoomOpenDelegate
        assertEquals(25, openDelegate.version)
        assertNotNull(openDelegate.identityHash)
    }

    @Test
    fun `DatabaseInitializer invoke and reopen accept Context parameter without context receivers`() {
        val invokeMethod = DatabaseInitializer.Companion::class.java.getDeclaredMethod(
            "invoke",
            Context::class.java
        )
        val reopenMethod = DatabaseInitializer.Companion::class.java.getDeclaredMethod(
            "reopen",
            Context::class.java
        )
        assertNotNull(invokeMethod)
        assertNotNull(reopenMethod)
    }

    @Test
    fun `completed terminates on duplicate continuation, null page, and max page cap`() = runBlocking {
        fun song(id: String) = Innertube.SongItem(
            info = Innertube.Info(
                name = "Song $id",
                endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)
            ),
            authors = null,
            album = null,
            durationText = null,
            thumbnail = null
        )

        fun page(songIds: List<String>, continuation: String?) = Innertube.PlaylistOrAlbumPage(
            title = "Playlist",
            authors = null,
            year = null,
            thumbnail = null,
            url = null,
            songsPage = Innertube.ItemsPage(
                items = songIds.map(::song),
                continuation = continuation
            ),
            otherVersions = null
        )

        // Duplicate continuation token terminates after 1 fetch
        var duplicateCalls = 0
        val duplicateResult = Result.success(page(listOf("s1"), "dup-token")).completed { token ->
            duplicateCalls++
            assertEquals("dup-token", token)
            Result.success(Innertube.ItemsPage(items = listOf(song("s2")), continuation = "dup-token"))
        }
        assertEquals(1, duplicateCalls)
        assertEquals(listOf("s1", "s2"), duplicateResult?.getOrNull()?.songsPage?.items?.map { it.key })

        // Cyclic continuation tokens (A -> B -> A) terminate cleanly
        var cycleCalls = 0
        val cycleResult = Result.success(page(listOf("s1"), "token-a")).completed { token ->
            cycleCalls++
            when (token) {
                "token-a" -> Result.success(Innertube.ItemsPage(items = listOf(song("s2")), continuation = "token-b"))
                "token-b" -> Result.success(Innertube.ItemsPage(items = listOf(song("s3")), continuation = "token-a"))
                else -> error("Unexpected token: $token")
            }
        }
        assertEquals(2, cycleCalls)
        assertEquals(listOf("s1", "s2", "s3"), cycleResult?.getOrNull()?.songsPage?.items?.map { it.key })

        // Null continuation page result terminates cleanly instead of spinning
        var nullCalls = 0
        val nullPageResult = Result.success(page(listOf("s1"), "next-token")).completed {
            nullCalls++
            Result.success<Innertube.ItemsPage<Innertube.SongItem>?>(null)
        }
        assertEquals(1, nullCalls)
        assertEquals(listOf("s1"), nullPageResult?.getOrNull()?.songsPage?.items?.map { it.key })

        // Unbounded distinct continuation tokens stop at the default 50-page cap
        var maxCapCalls = 0
        val cappedResult = Result.success(page(listOf("s0"), "page-1")).completed { _ ->
            maxCapCalls++
            Result.success(
                Innertube.ItemsPage(
                    items = listOf(song("s$maxCapCalls")),
                    continuation = "page-${maxCapCalls + 1}"
                )
            )
        }
        assertEquals(50, maxCapCalls)
        assertEquals(51, cappedResult?.getOrNull()?.songsPage?.items?.size)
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
    fun `From24To25Migration adds offsetMs column with default 0 to Lyrics`() {
        val executedSql = mutableListOf<String>()
        val db = recordingSupportSQLiteDatabase(executedSql)

        val migration = DatabaseInitializer.From24To25Migration()
        assertEquals(24, migration.startVersion)
        assertEquals(25, migration.endVersion)

        migration.migrate(db)

        assertTrue(
            executedSql.contains("ALTER TABLE `Lyrics` ADD COLUMN `offsetMs` INTEGER NOT NULL DEFAULT 0")
        )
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
                it.contains("FROM Info JOIN SongWithAuthors ON Info.id = SongWithAuthors.authorInfoId WHERE browseId IS NOT NULL")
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
        val dbSourceFile = listOf(
            java.io.File("src/main/kotlin/com/pardeepshyoran/vimusic/Database.kt"),
            java.io.File("app/src/main/kotlin/com/pardeepshyoran/vimusic/Database.kt")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected Database.kt source file", dbSourceFile)
        val dbSource = dbSourceFile!!.readText()

        assertTrue(dbSource.contains("MAX(((:now - timestamp) / 86400000) + 1, 1)"))
        assertTrue(dbSource.contains("LEFT JOIN Format"))
        listOf("itag", "mimeType", "bitrate", "contentLength", "lastModified", "loudnessDb").forEach { col ->
            assertTrue("Expected COALESCE for $col", dbSource.contains("$col = COALESCE(:$col, $col)"))
        }
        assertTrue(dbSource.contains("@Insert(onConflict = OnConflictStrategy.IGNORE)"))
        assertTrue(dbSource.contains("fun insertFormatIgnore(format: Format): Long"))

        val intObj = Int::class.javaObjectType
        val longObj = Long::class.javaObjectType
        val floatObj = Float::class.javaObjectType

        assertNotNull(Database_Impl::class.java.getDeclaredMethod("trending", Long::class.javaPrimitiveType))
        assertNotNull(Database_Impl::class.java.getDeclaredMethod("songsWithContentLength"))
        assertNotNull(
            Database_Impl::class.java.getDeclaredMethod(
                "updateFormatMetadata",
                String::class.java,
                intObj,
                String::class.java,
                longObj,
                longObj,
                longObj,
                floatObj
            )
        )
        assertNotNull(Database_Impl::class.java.getDeclaredMethod("insertFormatIgnore", Format::class.java))
        assertNotNull(
            Database_Impl::class.java.getDeclaredMethod(
                "upsertFormatMetadata",
                String::class.java,
                intObj,
                String::class.java,
                longObj,
                longObj,
                floatObj,
                MediaItem::class.java,
                longObj
            )
        )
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
