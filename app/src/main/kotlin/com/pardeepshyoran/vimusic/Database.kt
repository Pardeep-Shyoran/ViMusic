package com.pardeepshyoran.vimusic

import android.content.ContentValues
import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
import android.os.Parcel
import androidx.annotation.OptIn
import androidx.core.database.getFloatOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.DeleteColumn
import androidx.room.DeleteTable
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RenameColumn
import androidx.room.RenameTable
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.withTransaction
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.pardeepshyoran.vimusic.enums.AlbumSortBy
import com.pardeepshyoran.vimusic.enums.ArtistSortBy
import com.pardeepshyoran.vimusic.enums.PlaylistSortBy
import com.pardeepshyoran.vimusic.enums.SongSortBy
import com.pardeepshyoran.vimusic.enums.SortOrder
import com.pardeepshyoran.vimusic.models.Album
import com.pardeepshyoran.vimusic.models.Artist
import com.pardeepshyoran.vimusic.models.SongWithContentLength
import com.pardeepshyoran.vimusic.models.Event
import com.pardeepshyoran.vimusic.models.Format
import com.pardeepshyoran.vimusic.models.Info
import com.pardeepshyoran.vimusic.models.Lyrics
import com.pardeepshyoran.vimusic.models.Playlist
import com.pardeepshyoran.vimusic.models.PlaylistPreview
import com.pardeepshyoran.vimusic.models.PlaylistWithSongs
import com.pardeepshyoran.vimusic.models.QueuedMediaItem
import com.pardeepshyoran.vimusic.models.SearchQuery
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.models.SongAlbumMap
import com.pardeepshyoran.vimusic.models.SongArtistMap
import com.pardeepshyoran.vimusic.models.SongPlaylistMap
import com.pardeepshyoran.vimusic.models.SortedSongPlaylistMap
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.jvm.Throws
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class SongListenStats(
    val listenCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val firstPlayedAt: Long? = null
)

@Dao
interface Database {
    companion object : Database by (
        Proxy.newProxyInstance(
            Database::class.java.classLoader,
            arrayOf(Database::class.java)
        ) { _, method, args ->
            val target = DatabaseInitializer.Instance.database
            try {
                if (args == null) {
                    method.invoke(target)
                } else {
                    method.invoke(target, *args)
                }
            } catch (e: InvocationTargetException) {
                throw e.targetException ?: e
            }
        } as Database
    )

    @Transaction
    @Query("SELECT * FROM Song WHERE totalPlayTimeMs > 0 ORDER BY ROWID ASC")
    @RewriteQueriesToDropUnusedColumns
    fun songsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM Song WHERE totalPlayTimeMs > 0 ORDER BY ROWID DESC")
    @RewriteQueriesToDropUnusedColumns
    fun songsByRowIdDesc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM Song WHERE totalPlayTimeMs > 0 ORDER BY title ASC")
    @RewriteQueriesToDropUnusedColumns
    fun songsByTitleAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM Song WHERE totalPlayTimeMs > 0 ORDER BY title DESC")
    @RewriteQueriesToDropUnusedColumns
    fun songsByTitleDesc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM Song WHERE totalPlayTimeMs > 0 ORDER BY totalPlayTimeMs ASC")
    @RewriteQueriesToDropUnusedColumns
    fun songsByPlayTimeAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM Song WHERE totalPlayTimeMs > 0 ORDER BY totalPlayTimeMs DESC")
    @RewriteQueriesToDropUnusedColumns
    fun songsByPlayTimeDesc(): Flow<List<Song>>

    fun songs(sortBy: SongSortBy, sortOrder: SortOrder): Flow<List<Song>> {
        return when (sortBy) {
            SongSortBy.PlayTime -> when (sortOrder) {
                SortOrder.Ascending -> songsByPlayTimeAsc()
                SortOrder.Descending -> songsByPlayTimeDesc()
            }
            SongSortBy.Title -> when (sortOrder) {
                SortOrder.Ascending -> songsByTitleAsc()
                SortOrder.Descending -> songsByTitleDesc()
            }
            SongSortBy.DateAdded -> when (sortOrder) {
                SortOrder.Ascending -> songsByRowIdAsc()
                SortOrder.Descending -> songsByRowIdDesc()
            }
        }
    }

    @Transaction
    @Query("SELECT * FROM Song WHERE likedAt IS NOT NULL ORDER BY likedAt DESC")
    @RewriteQueriesToDropUnusedColumns
    fun favorites(): Flow<List<Song>>

    @Query("SELECT * FROM QueuedMediaItem ORDER BY id")
    fun queue(): List<QueuedMediaItem>

    @Query("DELETE FROM QueuedMediaItem")
    fun clearQueue()

    @Query("SELECT * FROM SearchQuery WHERE query LIKE :query ORDER BY id DESC")
    fun queries(query: String): Flow<List<SearchQuery>>

    @Query("SELECT COUNT (*) FROM SearchQuery")
    fun queriesCount(): Flow<Int>

    @Query("DELETE FROM SearchQuery")
    fun clearQueries()

    @Query("SELECT * FROM Song WHERE id = :id")
    fun song(id: String): Flow<Song?>

    @Query("SELECT * FROM Song WHERE id = :id")
    fun songOnce(id: String): Song?

    @Query("SELECT likedAt FROM Song WHERE id = :songId")
    fun likedAt(songId: String): Flow<Long?>

    @Query("UPDATE Song SET likedAt = :likedAt WHERE id = :songId")
    fun like(songId: String, likedAt: Long?): Int

    @Query("UPDATE Song SET durationText = :durationText WHERE id = :songId")
    fun updateDurationText(songId: String, durationText: String): Int

    @Query("SELECT * FROM Lyrics WHERE songId = :songId")
    fun lyrics(songId: String): Flow<Lyrics?>

    @Query("SELECT * FROM Lyrics WHERE songId = :songId")
    fun lyricsOnce(songId: String): Lyrics?

    @Query("DELETE FROM Lyrics WHERE songId = :songId")
    fun deleteLyrics(songId: String)

    @Query("UPDATE Lyrics SET offsetMs = :offsetMs WHERE songId = :songId")
    fun updateLyricsOffset(songId: String, offsetMs: Long): Int

    @Query("SELECT * FROM Artist WHERE id = :id")
    fun artist(id: String): Flow<Artist?>

    @Query("SELECT * FROM Artist WHERE bookmarkedAt IS NOT NULL ORDER BY name DESC")
    fun artistsByNameDesc(): Flow<List<Artist>>

    @Query("SELECT * FROM Artist WHERE bookmarkedAt IS NOT NULL ORDER BY name ASC")
    fun artistsByNameAsc(): Flow<List<Artist>>

    @Query("SELECT * FROM Artist WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt DESC")
    fun artistsByRowIdDesc(): Flow<List<Artist>>

    @Query("SELECT * FROM Artist WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt ASC")
    fun artistsByRowIdAsc(): Flow<List<Artist>>

    fun artists(sortBy: ArtistSortBy, sortOrder: SortOrder): Flow<List<Artist>> {
        return when (sortBy) {
            ArtistSortBy.Name -> when (sortOrder) {
                SortOrder.Ascending -> artistsByNameAsc()
                SortOrder.Descending -> artistsByNameDesc()
            }
            ArtistSortBy.DateAdded -> when (sortOrder) {
                SortOrder.Ascending -> artistsByRowIdAsc()
                SortOrder.Descending -> artistsByRowIdDesc()
            }
        }
    }

    @Query("SELECT * FROM Album WHERE id = :id")
    fun album(id: String): Flow<Album?>

    @Query("SELECT timestamp FROM Album WHERE id = :id")
    fun albumTimestamp(id: String): Long?

    @Transaction
    @Query("SELECT * FROM Song JOIN SongAlbumMap ON Song.id = SongAlbumMap.songId WHERE SongAlbumMap.albumId = :albumId AND position IS NOT NULL ORDER BY position")
    @RewriteQueriesToDropUnusedColumns
    fun albumSongs(albumId: String): Flow<List<Song>>

    @Query("SELECT * FROM Album WHERE bookmarkedAt IS NOT NULL ORDER BY title ASC")
    fun albumsByTitleAsc(): Flow<List<Album>>

    @Query("SELECT * FROM Album WHERE bookmarkedAt IS NOT NULL ORDER BY year ASC")
    fun albumsByYearAsc(): Flow<List<Album>>

    @Query("SELECT * FROM Album WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt ASC")
    fun albumsByRowIdAsc(): Flow<List<Album>>

    @Query("SELECT * FROM Album WHERE bookmarkedAt IS NOT NULL ORDER BY title DESC")
    fun albumsByTitleDesc(): Flow<List<Album>>

    @Query("SELECT * FROM Album WHERE bookmarkedAt IS NOT NULL ORDER BY year DESC")
    fun albumsByYearDesc(): Flow<List<Album>>

    @Query("SELECT * FROM Album WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt DESC")
    fun albumsByRowIdDesc(): Flow<List<Album>>

    fun albums(sortBy: AlbumSortBy, sortOrder: SortOrder): Flow<List<Album>> {
        return when (sortBy) {
            AlbumSortBy.Title -> when (sortOrder) {
                SortOrder.Ascending -> albumsByTitleAsc()
                SortOrder.Descending -> albumsByTitleDesc()
            }
            AlbumSortBy.Year -> when (sortOrder) {
                SortOrder.Ascending -> albumsByYearAsc()
                SortOrder.Descending -> albumsByYearDesc()
            }
            AlbumSortBy.DateAdded -> when (sortOrder) {
                SortOrder.Ascending -> albumsByRowIdAsc()
                SortOrder.Descending -> albumsByRowIdDesc()
            }
        }
    }

    @Query("UPDATE Song SET totalPlayTimeMs = totalPlayTimeMs + :addition WHERE id = :id")
    fun incrementTotalPlayTimeMs(id: String, addition: Long)

    @Transaction
    @Query("SELECT * FROM Playlist WHERE id = :id")
    fun playlistWithSongs(id: Long): Flow<PlaylistWithSongs?>

    @Transaction
    @Query("SELECT id, name, browseId, (SELECT COUNT(*) FROM SongPlaylistMap WHERE playlistId = id) as songCount FROM Playlist ORDER BY name ASC")
    fun playlistPreviewsByNameAsc(): Flow<List<PlaylistPreview>>

    @Transaction
    @Query("SELECT id, name, browseId, (SELECT COUNT(*) FROM SongPlaylistMap WHERE playlistId = id) as songCount FROM Playlist ORDER BY ROWID ASC")
    fun playlistPreviewsByDateAddedAsc(): Flow<List<PlaylistPreview>>

    @Transaction
    @Query("SELECT id, name, browseId, (SELECT COUNT(*) FROM SongPlaylistMap WHERE playlistId = id) as songCount FROM Playlist ORDER BY songCount ASC")
    fun playlistPreviewsByDateSongCountAsc(): Flow<List<PlaylistPreview>>

    @Transaction
    @Query("SELECT id, name, browseId, (SELECT COUNT(*) FROM SongPlaylistMap WHERE playlistId = id) as songCount FROM Playlist ORDER BY name DESC")
    fun playlistPreviewsByNameDesc(): Flow<List<PlaylistPreview>>

    @Transaction
    @Query("SELECT id, name, browseId, (SELECT COUNT(*) FROM SongPlaylistMap WHERE playlistId = id) as songCount FROM Playlist ORDER BY ROWID DESC")
    fun playlistPreviewsByDateAddedDesc(): Flow<List<PlaylistPreview>>

    @Transaction
    @Query("SELECT id, name, browseId, (SELECT COUNT(*) FROM SongPlaylistMap WHERE playlistId = id) as songCount FROM Playlist ORDER BY songCount DESC")
    fun playlistPreviewsByDateSongCountDesc(): Flow<List<PlaylistPreview>>

    fun playlistPreviews(
        sortBy: PlaylistSortBy,
        sortOrder: SortOrder
    ): Flow<List<PlaylistPreview>> {
        return when (sortBy) {
            PlaylistSortBy.Name -> when (sortOrder) {
                SortOrder.Ascending -> playlistPreviewsByNameAsc()
                SortOrder.Descending -> playlistPreviewsByNameDesc()
            }
            PlaylistSortBy.SongCount -> when (sortOrder) {
                SortOrder.Ascending -> playlistPreviewsByDateSongCountAsc()
                SortOrder.Descending -> playlistPreviewsByDateSongCountDesc()
            }
            PlaylistSortBy.DateAdded -> when (sortOrder) {
                SortOrder.Ascending -> playlistPreviewsByDateAddedAsc()
                SortOrder.Descending -> playlistPreviewsByDateAddedDesc()
            }
        }
    }

    @Query("SELECT thumbnailUrl FROM Song JOIN SongPlaylistMap ON id = songId WHERE playlistId = :id AND thumbnailUrl IS NOT NULL ORDER BY position LIMIT 4")
    fun playlistThumbnailUrls(id: Long): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM Song JOIN SongArtistMap ON Song.id = SongArtistMap.songId WHERE SongArtistMap.artistId = :artistId AND totalPlayTimeMs > 0 ORDER BY Song.ROWID DESC")
    @RewriteQueriesToDropUnusedColumns
    fun artistSongs(artistId: String): Flow<List<Song>>

    @Query("SELECT * FROM Format WHERE songId = :songId")
    fun format(songId: String): Flow<Format?>

    @Transaction
    @Query("SELECT Song.*, contentLength FROM Song LEFT JOIN Format ON id = songId WHERE totalPlayTimeMs > 0 ORDER BY Song.ROWID DESC")
    fun songsWithContentLength(): Flow<List<SongWithContentLength>>

    @Query("""
        UPDATE SongPlaylistMap SET position = 
          CASE 
            WHEN position < :fromPosition THEN position + 1
            WHEN position > :fromPosition THEN position - 1
            ELSE :toPosition
          END 
        WHERE playlistId = :playlistId AND position BETWEEN MIN(:fromPosition,:toPosition) and MAX(:fromPosition,:toPosition)
    """)
    fun move(playlistId: Long, fromPosition: Int, toPosition: Int)

    @Query("DELETE FROM SongPlaylistMap WHERE playlistId = :id")
    fun clearPlaylist(id: Long)

    @Query("DELETE FROM SongAlbumMap WHERE albumId = :id")
    fun clearAlbum(id: String)

    @Query("SELECT loudnessDb FROM Format WHERE songId = :songId")
    fun loudnessDb(songId: String): Flow<Float?>

    @Query("SELECT * FROM Song WHERE title LIKE :query OR artistsText LIKE :query")
    fun search(query: String): Flow<List<Song>>

    @Query("SELECT albumId AS id, NULL AS name FROM SongAlbumMap WHERE songId = :songId LIMIT 1")
    fun songAlbumInfo(songId: String): Info?

    @Query("SELECT id, name FROM Artist LEFT JOIN SongArtistMap ON id = artistId WHERE songId = :songId")
    fun songArtistInfo(songId: String): List<Info>

    @Transaction
    @Query("SELECT Song.* FROM Event JOIN Song ON Song.id = songId GROUP BY songId ORDER BY SUM(CAST(playTime AS REAL) / MAX(((:now - timestamp) / 86400000) + 1, 1)) DESC LIMIT 1")
    @RewriteQueriesToDropUnusedColumns
    fun trending(now: Long = System.currentTimeMillis()): Flow<Song?>

    @Transaction
    @Query("SELECT Song.* FROM Event JOIN Song ON Song.id = songId GROUP BY songId ORDER BY SUM(CAST(playTime AS REAL) / MAX(((:now - timestamp) / 86400000) + 1, 1)) DESC LIMIT :limit")
    @RewriteQueriesToDropUnusedColumns
    fun trendingSongs(now: Long = System.currentTimeMillis(), limit: Int = 5): Flow<List<Song>>

    @Query("SELECT COUNT (*) FROM Event")
    fun eventsCount(): Flow<Int>

    @Query("SELECT COUNT(*) AS listenCount, MAX(timestamp) AS lastPlayedAt, MIN(timestamp) AS firstPlayedAt FROM Event WHERE songId = :songId")
    fun songListenStats(songId: String): Flow<SongListenStats>

    @Query("DELETE FROM Event")
    fun clearEvents()

    @Query("DELETE FROM Event WHERE songId = :songId")
    fun clearEventsFor(songId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    @Throws(SQLException::class)
    fun insert(event: Event)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertFormatIgnore(format: Format): Long

    @Query(
        """
        UPDATE Format SET
            itag = COALESCE(:itag, itag),
            mimeType = COALESCE(:mimeType, mimeType),
            bitrate = COALESCE(:bitrate, bitrate),
            contentLength = COALESCE(:contentLength, contentLength),
            lastModified = COALESCE(:lastModified, lastModified),
            loudnessDb = COALESCE(:loudnessDb, loudnessDb)
        WHERE songId = :songId
        """
    )
    fun updateFormatMetadata(
        songId: String,
        itag: Int? = null,
        mimeType: String? = null,
        bitrate: Long? = null,
        contentLength: Long? = null,
        lastModified: Long? = null,
        loudnessDb: Float? = null
    ): Int

    @Transaction
    fun upsertFormatMetadata(
        songId: String,
        itag: Int?,
        mimeType: String?,
        bitrate: Long?,
        contentLength: Long?,
        loudnessDb: Float?,
        mediaItem: MediaItem? = null,
        lastModified: Long? = null
    ) {
        if (songId.isBlank()) return

        if (mediaItem != null && mediaItem.mediaId == songId) {
            insert(mediaItem)
        } else {
            insert(
                Song(
                    id = songId,
                    title = mediaItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() } ?: "",
                    artistsText = mediaItem?.mediaMetadata?.artist?.toString(),
                    durationText = mediaItem?.mediaMetadata?.extras?.getString("durationText"),
                    thumbnailUrl = mediaItem?.mediaMetadata?.artworkUri?.toString()
                )
            )
        }

        val updated = updateFormatMetadata(
            songId = songId,
            itag = itag,
            mimeType = mimeType,
            bitrate = bitrate,
            contentLength = contentLength,
            lastModified = lastModified,
            loudnessDb = loudnessDb
        )
        if (updated == 0) {
            val inserted = insertFormatIgnore(
                Format(
                    songId = songId,
                    itag = itag,
                    mimeType = mimeType,
                    bitrate = bitrate,
                    contentLength = contentLength,
                    lastModified = lastModified,
                    loudnessDb = loudnessDb
                )
            )
            if (inserted == -1L) {
                updateFormatMetadata(
                    songId = songId,
                    itag = itag,
                    mimeType = mimeType,
                    bitrate = bitrate,
                    contentLength = contentLength,
                    lastModified = lastModified,
                    loudnessDb = loudnessDb
                )
            }
        }
    }

    @Transaction
    fun insert(format: Format) {
        upsertFormatMetadata(
            songId = format.songId,
            itag = format.itag,
            mimeType = format.mimeType,
            bitrate = format.bitrate,
            contentLength = format.contentLength,
            loudnessDb = format.loudnessDb,
            lastModified = format.lastModified
        )
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(searchQuery: SearchQuery)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playlist: Playlist): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(songPlaylistMap: SongPlaylistMap): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(songArtistMap: SongArtistMap): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(song: Song): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(queuedMediaItems: List<QueuedMediaItem>)

    @Transaction
    fun replaceQueue(items: List<QueuedMediaItem>) {
        clearQueue()
        if (items.isNotEmpty()) {
            insert(items)
        }
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertSongPlaylistMaps(songPlaylistMaps: List<SongPlaylistMap>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(album: Album, songAlbumMap: SongAlbumMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(artists: List<Artist>, songArtistMaps: List<SongArtistMap>)

    @Query(
        """
        UPDATE Song SET
            title = CASE WHEN title = '' AND :title != '' THEN :title ELSE title END,
            artistsText = COALESCE(artistsText, :artistsText),
            durationText = COALESCE(durationText, :durationText),
            thumbnailUrl = COALESCE(thumbnailUrl, :thumbnailUrl)
        WHERE id = :id
        """
    )
    fun fillMissingSongMetadata(
        id: String,
        title: String,
        artistsText: String?,
        durationText: String?,
        thumbnailUrl: String?
    ): Int

    @Transaction
    fun insert(mediaItem: MediaItem, block: (Song) -> Song = { it }) {
        val song = Song(
            id = mediaItem.mediaId,
            title = mediaItem.mediaMetadata.title?.toString().orEmpty(),
            artistsText = mediaItem.mediaMetadata.artist?.toString(),
            durationText = mediaItem.mediaMetadata.extras?.getString("durationText"),
            thumbnailUrl = mediaItem.mediaMetadata.artworkUri?.toString()
        ).let(block)

        if (insert(song) == -1L) {
            fillMissingSongMetadata(
                id = song.id,
                title = song.title,
                artistsText = song.artistsText,
                durationText = song.durationText,
                thumbnailUrl = song.thumbnailUrl
            )
        }

        mediaItem.mediaMetadata.extras?.getString("albumId")
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?.let { albumId ->
                insert(
                    Album(id = albumId, title = mediaItem.mediaMetadata.albumTitle?.toString()),
                    SongAlbumMap(songId = song.id, albumId = albumId, position = null)
                )
            }

        mediaItem.mediaMetadata.extras?.getStringArrayList("artistNames")?.let { artistNames ->
            mediaItem.mediaMetadata.extras?.getStringArrayList("artistIds")?.let { artistIds ->
                if (artistNames.size == artistIds.size) {
                    val validArtists = artistNames.zip(artistIds)
                        .filter { (_, artistId) -> artistId.isNotBlank() && artistId != "null" }
                    if (validArtists.isNotEmpty()) {
                        insert(
                            validArtists.map { (artistName, artistId) ->
                                Artist(id = artistId, name = artistName)
                            },
                            validArtists.map { (_, artistId) ->
                                SongArtistMap(songId = song.id, artistId = artistId)
                            }
                        )
                    }
                }
            }
        }
    }

    @Update
    fun update(artist: Artist)

    @Update
    fun update(album: Album)

    @Update
    fun update(playlist: Playlist)

    @Upsert
    fun upsert(lyrics: Lyrics)

    @Upsert
    fun upsert(album: Album, songAlbumMaps: List<SongAlbumMap>)

    @Upsert
    fun upsert(songAlbumMap: SongAlbumMap)

    @Upsert
    fun upsert(artist: Artist)

    @Delete
    fun delete(searchQuery: SearchQuery)

    @Delete
    fun delete(playlist: Playlist)

    @Delete
    fun delete(songPlaylistMap: SongPlaylistMap)

    @RawQuery
    fun raw(supportSQLiteQuery: SupportSQLiteQuery): Int

    fun checkpoint() {
        raw(SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)"))
    }
}

@androidx.room.Database(
    entities = [
        Song::class,
        SongPlaylistMap::class,
        Playlist::class,
        Artist::class,
        SongArtistMap::class,
        Album::class,
        SongAlbumMap::class,
        SearchQuery::class,
        QueuedMediaItem::class,
        Format::class,
        Event::class,
        Lyrics::class,
    ],
    views = [
        SortedSongPlaylistMap::class
    ],
    version = 25,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4, spec = DatabaseInitializer.From3To4Migration::class),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8, spec = DatabaseInitializer.From7To8Migration::class),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 11, to = 12, spec = DatabaseInitializer.From11To12Migration::class),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20),
        AutoMigration(from = 20, to = 21, spec = DatabaseInitializer.From20To21Migration::class),
        AutoMigration(from = 21, to = 22, spec = DatabaseInitializer.From21To22Migration::class),
    ],
)
@TypeConverters(Converters::class)
abstract class DatabaseInitializer protected constructor() : RoomDatabase() {
    abstract val database: Database

    companion object {
        @Volatile
        lateinit var Instance: DatabaseInitializer

        private fun buildDatabase(context: Context): DatabaseInitializer = Room
            .databaseBuilder(context.applicationContext, DatabaseInitializer::class.java, "data.db")
            .addMigrations(
                From8To9Migration(),
                From10To11Migration(),
                From14To15Migration(),
                From22To23Migration(),
                From23To24Migration(),
                From24To25Migration()
            )
            .build()

        operator fun invoke(context: Context) {
            if (!::Instance.isInitialized) {
                synchronized(this) {
                    if (!::Instance.isInitialized) {
                        Instance = buildDatabase(context)
                    }
                }
            }
        }

        fun reopen(context: Context) {
            synchronized(this) {
                if (::Instance.isInitialized) {
                    try {
                        if (Instance.isOpen) {
                            Instance.close()
                        }
                    } catch (_: Throwable) {
                    }
                }
                Instance = buildDatabase(context)
            }
        }
    }

    @DeleteTable.Entries(DeleteTable(tableName = "QueuedMediaItem"))
    class From3To4Migration : AutoMigrationSpec

    @RenameColumn.Entries(RenameColumn("Song", "albumInfoId", "albumId"))
    class From7To8Migration : AutoMigrationSpec

    class From8To9Migration : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.query(SimpleSQLiteQuery("SELECT DISTINCT browseId, text, Info.id FROM Info JOIN Song ON Info.id = Song.albumId WHERE browseId IS NOT NULL;"))
                .use { cursor ->
                    val albumValues = ContentValues(2)
                    while (cursor.moveToNext()) {
                        val browseId = cursor.getStringOrNull(0) ?: continue
                        albumValues.clear()
                        albumValues.put("id", browseId)
                        albumValues.put("title", cursor.getStringOrNull(1))
                        db.insert("Album", CONFLICT_IGNORE, albumValues)

                        db.execSQL(
                            "UPDATE Song SET albumId = ? WHERE albumId = ?",
                            arrayOf<Any>(browseId, cursor.getLong(2))
                        )
                    }
                }

            db.query(SimpleSQLiteQuery("SELECT GROUP_CONCAT(text, ''), SongWithAuthors.songId FROM Info JOIN SongWithAuthors ON Info.id = SongWithAuthors.authorInfoId GROUP BY songId;"))
                .use { cursor ->
                    val songValues = ContentValues(1)
                    while (cursor.moveToNext()) {
                        val songId = cursor.getStringOrNull(1) ?: continue
                        songValues.clear()
                        songValues.put("artistsText", cursor.getStringOrNull(0))
                        db.update(
                            "Song",
                            CONFLICT_IGNORE,
                            songValues,
                            "id = ?",
                            arrayOf(songId)
                        )
                    }
                }

            db.query(SimpleSQLiteQuery("SELECT browseId, text, Info.id FROM Info JOIN SongWithAuthors ON Info.id = SongWithAuthors.authorInfoId WHERE browseId IS NOT NULL;"))
                .use { cursor ->
                    val artistValues = ContentValues(2)
                    while (cursor.moveToNext()) {
                        val browseId = cursor.getStringOrNull(0) ?: continue
                        artistValues.clear()
                        artistValues.put("id", browseId)
                        artistValues.put("name", cursor.getStringOrNull(1))
                        db.insert("Artist", CONFLICT_IGNORE, artistValues)

                        db.execSQL(
                            "UPDATE SongWithAuthors SET authorInfoId = ? WHERE authorInfoId = ?",
                            arrayOf<Any>(browseId, cursor.getLong(2))
                        )
                    }
                }

            db.execSQL("INSERT INTO SongArtistMap(songId, artistId) SELECT songId, authorInfoId FROM SongWithAuthors")

            db.execSQL("DROP TABLE Info;")
            db.execSQL("DROP TABLE SongWithAuthors;")
        }
    }

    class From10To11Migration : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.query(SimpleSQLiteQuery("SELECT id, albumId FROM Song;")).use { cursor ->
                val songAlbumMapValues = ContentValues(2)
                while (cursor.moveToNext()) {
                    songAlbumMapValues.put("songId", cursor.getString(0))
                    songAlbumMapValues.put("albumId", cursor.getString(1))
                    db.insert("SongAlbumMap", CONFLICT_IGNORE, songAlbumMapValues)
                }
            }

            db.execSQL("CREATE TABLE IF NOT EXISTS `Song_new` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artistsText` TEXT, `durationText` TEXT NOT NULL, `thumbnailUrl` TEXT, `lyrics` TEXT, `likedAt` INTEGER, `totalPlayTimeMs` INTEGER NOT NULL, `loudnessDb` REAL, `contentLength` INTEGER, PRIMARY KEY(`id`))")

            db.execSQL("INSERT INTO Song_new(id, title, artistsText, durationText, thumbnailUrl, lyrics, likedAt, totalPlayTimeMs, loudnessDb, contentLength) SELECT id, title, artistsText, durationText, thumbnailUrl, lyrics, likedAt, totalPlayTimeMs, loudnessDb, contentLength FROM Song;")
            db.execSQL("DROP TABLE Song;")
            db.execSQL("ALTER TABLE Song_new RENAME TO Song;")
        }
    }

    @RenameTable("SongInPlaylist", "SongPlaylistMap")
    @RenameTable("SortedSongInPlaylist", "SortedSongPlaylistMap")
    class From11To12Migration : AutoMigrationSpec

    class From14To15Migration : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.query(SimpleSQLiteQuery("SELECT id, loudnessDb, contentLength FROM Song;"))
                .use { cursor ->
                    val formatValues = ContentValues(3)
                    while (cursor.moveToNext()) {
                        val songId = cursor.getStringOrNull(0) ?: continue
                        formatValues.clear()
                        formatValues.put("songId", songId)
                        formatValues.put("loudnessDb", cursor.getFloatOrNull(1))
                        formatValues.put("contentLength", cursor.getLongOrNull(2))
                        db.insert("Format", CONFLICT_IGNORE, formatValues)
                    }
                }

            db.execSQL("CREATE TABLE IF NOT EXISTS `Song_new` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artistsText` TEXT, `durationText` TEXT NOT NULL, `thumbnailUrl` TEXT, `lyrics` TEXT, `likedAt` INTEGER, `totalPlayTimeMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")

            db.execSQL("INSERT INTO Song_new(id, title, artistsText, durationText, thumbnailUrl, lyrics, likedAt, totalPlayTimeMs) SELECT id, title, artistsText, durationText, thumbnailUrl, lyrics, likedAt, totalPlayTimeMs FROM Song;")
            db.execSQL("DROP TABLE Song;")
            db.execSQL("ALTER TABLE Song_new RENAME TO Song;")
        }
    }

    @DeleteColumn.Entries(
        DeleteColumn("Artist", "shuffleVideoId"),
        DeleteColumn("Artist", "shufflePlaylistId"),
        DeleteColumn("Artist", "radioVideoId"),
        DeleteColumn("Artist", "radioPlaylistId"),
    )
    class From20To21Migration : AutoMigrationSpec

    @DeleteColumn.Entries(DeleteColumn("Artist", "info"))
    class From21To22Migration : AutoMigrationSpec

    class From22To23Migration : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS Lyrics (`songId` TEXT NOT NULL, `fixed` TEXT, `synced` TEXT, PRIMARY KEY(`songId`), FOREIGN KEY(`songId`) REFERENCES `Song`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")

            db.query(SimpleSQLiteQuery("SELECT id, lyrics, synchronizedLyrics FROM Song WHERE lyrics IS NOT NULL OR synchronizedLyrics IS NOT NULL;")).use { cursor ->
                val lyricsValues = ContentValues(3)
                while (cursor.moveToNext()) {
                    val songId = cursor.getStringOrNull(0) ?: continue
                    lyricsValues.clear()
                    lyricsValues.put("songId", songId)
                    lyricsValues.put("fixed", cursor.getStringOrNull(1))
                    lyricsValues.put("synced", cursor.getStringOrNull(2))
                    db.insert("Lyrics", CONFLICT_IGNORE, lyricsValues)
                }
            }

            db.execSQL("CREATE TABLE IF NOT EXISTS Song_new (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artistsText` TEXT, `durationText` TEXT, `thumbnailUrl` TEXT, `likedAt` INTEGER, `totalPlayTimeMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("INSERT INTO Song_new(id, title, artistsText, durationText, thumbnailUrl, likedAt, totalPlayTimeMs) SELECT id, title, artistsText, durationText, thumbnailUrl, likedAt, totalPlayTimeMs FROM Song;")
            db.execSQL("DROP TABLE Song;")
            db.execSQL("ALTER TABLE Song_new RENAME TO Song;")
        }
    }

    class From23To24Migration : Migration(23, 24) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DELETE FROM SongAlbumMap WHERE albumId = 'null'")
            db.execSQL("DELETE FROM Album WHERE id = 'null'")
            db.execSQL("DELETE FROM Lyrics WHERE fixed IS NULL AND synced IS NULL")
            db.execSQL(
                "UPDATE Format SET contentLength = CASE WHEN contentLength IS NULL OR contentLength < 0 THEN NULL ELSE CAST(ROUND(contentLength) AS INTEGER) END WHERE typeof(contentLength) = 'real'"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `QueuedMediaItem_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaItem` BLOB, `position` INTEGER)"
            )
            db.execSQL(
                "INSERT INTO QueuedMediaItem_new (id, mediaItem, position) SELECT id, mediaItem, position FROM QueuedMediaItem"
            )
            db.execSQL("DROP TABLE QueuedMediaItem")
            db.execSQL("ALTER TABLE QueuedMediaItem_new RENAME TO QueuedMediaItem")
        }
    }

    class From24To25Migration : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `Lyrics` ADD COLUMN `offsetMs` INTEGER NOT NULL DEFAULT 0")
        }
    }
}

@OptIn(UnstableApi::class)
object Converters {
    @TypeConverter
    fun mediaItemFromByteArray(value: ByteArray?): MediaItem? {
        if (value == null || value.isEmpty()) return null
        return runCatching {
            val parcel = Parcel.obtain()
            try {
                parcel.unmarshall(value, 0, value.size)
                parcel.setDataPosition(0)
                val bundle = parcel.readBundle(MediaItem::class.java.classLoader)
                bundle?.let { MediaItem.fromBundle(it, MediaLibraryInfo.INTERFACE_VERSION) }
            } finally {
                parcel.recycle()
            }
        }.getOrNull()
    }

    private const val MAX_SERIALIZED_MEDIA_ITEM_BYTES = 64 * 1024

    private fun serializeMediaItem(mediaItem: MediaItem): ByteArray? =
        mediaItem.toBundleIncludeLocalConfiguration(MediaLibraryInfo.INTERFACE_VERSION).let { persistableBundle ->
            runCatching {
                val parcel = Parcel.obtain()
                try {
                    parcel.writeBundle(persistableBundle)
                    parcel.marshall()
                } finally {
                    parcel.recycle()
                }
            }.getOrNull()
        }

    @TypeConverter
    fun mediaItemToByteArray(mediaItem: MediaItem?): ByteArray? {
        if (mediaItem == null) return null
        val bytes = serializeMediaItem(mediaItem) ?: return null
        if (bytes.size <= MAX_SERIALIZED_MEDIA_ITEM_BYTES) return bytes

        val stripped = mediaItem.buildUpon()
            .setMediaMetadata(
                mediaItem.mediaMetadata.buildUpon()
                    .setExtras(null)
                    .build()
            )
            .build()
        val strippedBytes = serializeMediaItem(stripped) ?: return null
        return strippedBytes.takeIf { it.size <= MAX_SERIALIZED_MEDIA_ITEM_BYTES }
    }
}

val Database.internal: RoomDatabase
    get() = DatabaseInitializer.Instance

val queueDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

internal val databaseLock = ReentrantLock()

fun query(block: () -> Unit) = DatabaseInitializer.Instance.queryExecutor.execute {
    databaseLock.withLock(block)
}

fun transaction(block: () -> Unit) = with(DatabaseInitializer.Instance) {
    transactionExecutor.execute {
        databaseLock.withLock {
            runInTransaction(block)
        }
    }
}

suspend fun <T> databaseTransaction(block: suspend () -> T): T =
    withContext(queueDispatcher) {
        DatabaseInitializer.Instance.withTransaction {
            block()
        }
    }

val RoomDatabase.databasePath: String?
    get() = openHelper.writableDatabase.path
