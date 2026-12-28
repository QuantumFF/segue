package com.quantumff.segue.core.database.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.quantumff.segue.core.database.FtsQuery
import com.quantumff.segue.core.database.model.AlbumArtistCrossRef
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.AlbumGenreCrossRef
import com.quantumff.segue.core.database.model.AlbumListEntryEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.GenreEntity
import com.quantumff.segue.core.database.model.PlaylistEntity
import com.quantumff.segue.core.database.model.PlaylistSongEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.database.util.JsonColumns
import com.quantumff.segue.core.model.InitialCount
import kotlinx.coroutines.flow.Flow

/**
 * Android before API 31 ships SQLite with a 999 bound-parameter limit, so `IN (:ids)` queries run
 * in chunks of this size.
 */
internal const val SQL_CHUNK = 500

/** Albums tagged with `:genre` in `album_genres`. */
internal const val ALBUM_IN_GENRE =
    "id IN (SELECT albumId FROM album_genres WHERE serverId = :serverId AND genre = :genre)"

/**
 * The album filter row (DESIGN.md §4.2): favorites or the rest, one genre, one year. Null parameters
 * do not filter. A genre matches any of the album's genres, as the server counts them.
 */
private const val ALBUM_FILTER =
    "serverId = :serverId AND (:starred IS NULL OR (starredAt IS NOT NULL) = :starred) " +
        "AND (:genre IS NULL OR genre = :genre OR $ALBUM_IN_GENRE) AND (:year IS NULL OR year = :year)"

/** Albums with at least one downloaded song. Only in queries that need it, so others do not observe `downloads`. */
private const val DOWNLOADED_ALBUM =
    "id IN (SELECT s.albumId FROM songs s INNER JOIN downloads d ON d.serverId = s.serverId AND d.songId = s.id " +
        "WHERE s.serverId = :serverId AND d.state = 'Completed' AND s.albumId IS NOT NULL)"

/** [ALBUM_FILTER], keeping albums with a downloaded song if `:downloaded`, else albums without one. */
private const val ALBUM_FILTER_BY_DOWNLOAD = "$ALBUM_FILTER AND ($DOWNLOADED_ALBUM) = :downloaded"

// A name sort's section index: how many rows of a table there are per first character of the sort key.
// The key leads the list's order, so ordering by its first character gives the runs in list order.
private const val NAME_INITIALS = "SELECT substr(sortName, 1, 1) AS keyStart, COUNT(*) AS count"
private const val ARTIST_NAME_INITIALS = "SELECT substr(artistSortName, 1, 1) AS keyStart, COUNT(*) AS count"
private const val ALBUM_NAME_INITIALS = "SELECT substr(albumSortName, 1, 1) AS keyStart, COUNT(*) AS count"
private const val BY_KEY_START = "GROUP BY keyStart ORDER BY keyStart"

/**
 * The artist and song filter rows (DESIGN.md §4.2): favorites or the rest. A null parameter does
 * not filter.
 */
private const val STARRED_FILTER = "serverId = :serverId AND (:starred IS NULL OR (starredAt IS NOT NULL) = :starred)"

/**
 * Artists with a downloaded song, as its track artist or as the artist of its album. Only in
 * queries that need it, so others do not observe `downloads`. Null IDs are left out, or
 * `NOT IN` would match nothing.
 */
private const val DOWNLOADED_ARTIST =
    "id IN (SELECT s.artistId FROM songs s INNER JOIN downloads d ON d.serverId = s.serverId AND d.songId = s.id " +
        "WHERE s.serverId = :serverId AND d.state = 'Completed' AND s.artistId IS NOT NULL " +
        "UNION SELECT a.artistId FROM albums a INNER JOIN songs s ON s.serverId = a.serverId AND s.albumId = a.id " +
        "INNER JOIN downloads d ON d.serverId = s.serverId AND d.songId = s.id " +
        "WHERE a.serverId = :serverId AND d.state = 'Completed' AND a.artistId IS NOT NULL)"

/** [STARRED_FILTER], keeping artists with a downloaded song if `:downloaded`, else artists without one. */
private const val ARTIST_FILTER_BY_DOWNLOAD = "$STARRED_FILTER AND ($DOWNLOADED_ARTIST) = :downloaded"

/**
 * When the artist's newest album was added: the newest added date among their albums, by
 * `index_albums_serverId_artistId_createdAt`. Null for an artist without albums, which sorts last.
 */
private const val ARTIST_NEWEST_ALBUM_ADDED_AT =
    "(SELECT MAX(al.createdAt) FROM albums al WHERE al.serverId = artists.serverId AND al.artistId = artists.id)"

// The Artists tab's sorts. "Recently added" goes by each artist's newest album.
private const val ARTISTS_BY_NAME = "ORDER BY sortName, id"
private const val ARTISTS_BY_NEWEST_ALBUM = "ORDER BY $ARTIST_NEWEST_ALBUM_ADDED_AT DESC, sortName, id"
private const val ARTISTS_BY_ALBUM_COUNT = "ORDER BY albumCount DESC, sortName, id"

/** Songs with a finished download. Only in queries that need it, so others do not observe `downloads`. */
private const val DOWNLOADED_SONG =
    "id IN (SELECT songId FROM downloads WHERE serverId = :serverId AND state = 'Completed')"

/** [STARRED_FILTER], keeping downloaded songs if `:downloaded`, else songs without a finished download. */
private const val SONG_FILTER_BY_DOWNLOAD = "$STARRED_FILTER AND ($DOWNLOADED_SONG) = :downloaded"

/** An album's songs stay together, in track order. */
private const val IN_TRACK_ORDER = "albumId, discNumber, track, id"

// The Songs tab's sorts, each read in the order of a `songs` index (SongEntity). Descending sorts
// put songs without a value (no date, year or plays) last. "Recently added" goes by each song's
// own added date.
private const val SONGS_BY_TITLE = "ORDER BY sortName, id"
private const val SONGS_BY_ARTIST = "ORDER BY artistSortName, albumSortName, $IN_TRACK_ORDER"
private const val SONGS_BY_ALBUM = "ORDER BY albumSortName, $IN_TRACK_ORDER"
private const val SONGS_BY_ADDED_DATE = "ORDER BY createdAt DESC, $IN_TRACK_ORDER"
private const val SONGS_BY_YEAR = "ORDER BY year DESC, albumSortName, $IN_TRACK_ORDER"
private const val SONGS_BY_PLAY_COUNT = "ORDER BY playCount DESC, sortName, id"

@Dao
abstract class ArtistDao {
    // The Artists tab: one query per sort, then the same three limited to artists with or without a
    // downloaded song (the "Downloaded" chip, offline mode). Ties are broken by ID for stable paging.

    @Query("SELECT * FROM artists WHERE $STARRED_FILTER $ARTISTS_BY_NAME")
    abstract fun pagingSourceByName(serverId: String, starred: Boolean?): PagingSource<Int, ArtistEntity>

    @Query("SELECT * FROM artists WHERE $STARRED_FILTER $ARTISTS_BY_NEWEST_ALBUM")
    abstract fun pagingSourceByRecentlyAdded(serverId: String, starred: Boolean?): PagingSource<Int, ArtistEntity>

    @Query("SELECT * FROM artists WHERE $STARRED_FILTER $ARTISTS_BY_ALBUM_COUNT")
    abstract fun pagingSourceByAlbumCount(serverId: String, starred: Boolean?): PagingSource<Int, ArtistEntity>

    @Query("SELECT COUNT(*) FROM artists WHERE $STARRED_FILTER")
    abstract fun observeCount(serverId: String, starred: Boolean?): Flow<Int>

    /** The runs of initials in [pagingSourceByName]'s list. */
    @Query("$NAME_INITIALS FROM artists WHERE $STARRED_FILTER $BY_KEY_START")
    abstract fun observeNameInitials(serverId: String, starred: Boolean?): Flow<List<InitialCount>>

    @Query("SELECT * FROM artists WHERE $ARTIST_FILTER_BY_DOWNLOAD $ARTISTS_BY_NAME")
    abstract fun downloadFilteredPagingSourceByName(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, ArtistEntity>

    @Query("SELECT * FROM artists WHERE $ARTIST_FILTER_BY_DOWNLOAD $ARTISTS_BY_NEWEST_ALBUM")
    abstract fun downloadFilteredPagingSourceByRecentlyAdded(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, ArtistEntity>

    @Query("SELECT * FROM artists WHERE $ARTIST_FILTER_BY_DOWNLOAD $ARTISTS_BY_ALBUM_COUNT")
    abstract fun downloadFilteredPagingSourceByAlbumCount(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, ArtistEntity>

    @Query("SELECT COUNT(*) FROM artists WHERE $ARTIST_FILTER_BY_DOWNLOAD")
    abstract fun observeDownloadFilteredCount(serverId: String, starred: Boolean?, downloaded: Boolean): Flow<Int>

    @Query("$NAME_INITIALS FROM artists WHERE $ARTIST_FILTER_BY_DOWNLOAD $BY_KEY_START")
    abstract fun observeDownloadFilteredNameInitials(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): Flow<List<InitialCount>>

    @Query("SELECT * FROM artists WHERE serverId = :serverId ORDER BY sortName")
    abstract fun observeAll(serverId: String): Flow<List<ArtistEntity>>

    @Query("SELECT * FROM artists WHERE serverId = :serverId AND id = :id")
    abstract fun observe(serverId: String, id: String): Flow<ArtistEntity?>

    @Query("SELECT * FROM artists WHERE serverId = :serverId AND starredAt IS NOT NULL ORDER BY starredAt DESC")
    abstract fun observeStarred(serverId: String): Flow<List<ArtistEntity>>

    @Upsert
    abstract suspend fun upsertAll(artists: List<ArtistEntity>)

    @Query("SELECT id FROM artists WHERE serverId = :serverId")
    abstract suspend fun ids(serverId: String): List<String>

    @Query("UPDATE artists SET starredAt = :starredAt WHERE serverId = :serverId AND id = :id")
    abstract suspend fun setStarred(serverId: String, id: String, starredAt: Long?)

    @Query("UPDATE artists SET userRating = :rating WHERE serverId = :serverId AND id = :id")
    abstract suspend fun setRating(serverId: String, id: String, rating: Int?)

    @Transaction
    open suspend fun deleteByIds(serverId: String, ids: Collection<String>) {
        ids.chunked(SQL_CHUNK).forEach { deleteChunk(serverId, it) }
    }

    @Query("DELETE FROM artists WHERE serverId = :serverId AND id IN (:ids)")
    protected abstract suspend fun deleteChunk(serverId: String, ids: List<String>)
}

@Dao
abstract class AlbumDao {
    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER ORDER BY sortName, id")
    abstract fun pagingSourceByName(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER ORDER BY artistSortName, year, sortName, id")
    abstract fun pagingSourceByArtist(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER ORDER BY createdAt DESC, sortName, id")
    abstract fun pagingSourceByRecentlyAdded(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER ORDER BY year DESC, sortName, id")
    abstract fun pagingSourceByYear(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT COUNT(*) FROM albums WHERE $ALBUM_FILTER")
    abstract fun observeCount(serverId: String, starred: Boolean?, genre: String?, year: Int?): Flow<Int>

    /** The runs of initials in [pagingSourceByName]'s list. */
    @Query("$NAME_INITIALS FROM albums WHERE $ALBUM_FILTER $BY_KEY_START")
    abstract fun observeNameInitials(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
    ): Flow<List<InitialCount>>

    /** The runs of initials in [pagingSourceByArtist]'s list. */
    @Query("$ARTIST_NAME_INITIALS FROM albums WHERE $ALBUM_FILTER $BY_KEY_START")
    abstract fun observeArtistInitials(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
    ): Flow<List<InitialCount>>

    // The same four orders limited to albums with or without a downloaded song (the "Downloaded" chip, offline mode).

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD ORDER BY sortName, id")
    abstract fun downloadFilteredPagingSourceByName(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD ORDER BY artistSortName, year, sortName, id")
    abstract fun downloadFilteredPagingSourceByArtist(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD ORDER BY createdAt DESC, sortName, id")
    abstract fun downloadFilteredPagingSourceByRecentlyAdded(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT * FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD ORDER BY year DESC, sortName, id")
    abstract fun downloadFilteredPagingSourceByYear(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): PagingSource<Int, AlbumEntity>

    @Query("SELECT COUNT(*) FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD")
    abstract fun observeDownloadFilteredCount(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): Flow<Int>

    @Query("$NAME_INITIALS FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD $BY_KEY_START")
    abstract fun observeDownloadFilteredNameInitials(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): Flow<List<InitialCount>>

    @Query("$ARTIST_NAME_INITIALS FROM albums WHERE $ALBUM_FILTER_BY_DOWNLOAD $BY_KEY_START")
    abstract fun observeDownloadFilteredArtistInitials(
        serverId: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean,
    ): Flow<List<InitialCount>>

    /**
     * The IDs of the albums the paged Library list shows for this sort and filter, in the same
     * order ("Play albums"). [sort] is an `AlbumSortOrder` name; each branch mirrors the matching
     * paging query above, ties broken by ID.
     */
    @Query(
        """
        SELECT id FROM albums WHERE $ALBUM_FILTER AND (:downloaded IS NULL OR ($DOWNLOADED_ALBUM) = :downloaded)
        ORDER BY
            CASE WHEN :sort = 'Artist' THEN artistSortName END,
            CASE WHEN :sort = 'Artist' THEN year END,
            CASE WHEN :sort = 'RecentlyAdded' THEN createdAt END DESC,
            CASE WHEN :sort = 'Year' THEN year END DESC,
            sortName, id
        """,
    )
    abstract suspend fun idsInViewOrder(
        serverId: String,
        sort: String,
        starred: Boolean?,
        genre: String?,
        year: Int?,
        downloaded: Boolean?,
    ): List<String>

    /** Release years present in the library, newest first. */
    @Query(
        "SELECT DISTINCT year FROM albums WHERE serverId = :serverId AND year IS NOT NULL AND year > 0 ORDER BY year DESC",
    )
    abstract fun observeYears(serverId: String): Flow<List<Int>>

    @Query("SELECT * FROM albums WHERE serverId = :serverId AND id = :id")
    abstract fun observe(serverId: String, id: String): Flow<AlbumEntity?>

    /** The album's genres from `album_genres`, in the order they were written (the server's order). */
    @Query("SELECT genre FROM album_genres WHERE serverId = :serverId AND albumId = :albumId ORDER BY rowid")
    abstract fun observeGenres(serverId: String, albumId: String): Flow<List<String>>

    /** Albums by the artist, including albums that only credit them in OpenSubsonic `artists`. */
    @Query(
        """
        SELECT * FROM albums WHERE serverId = :serverId AND (
            artistId = :artistId OR id IN (SELECT albumId FROM album_artists WHERE serverId = :serverId AND artistId = :artistId)
        )
        ORDER BY year DESC, sortName
        """,
    )
    abstract fun observeByArtist(serverId: String, artistId: String): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM albums WHERE serverId = :serverId AND starredAt IS NOT NULL ORDER BY starredAt DESC")
    abstract fun observeStarred(serverId: String): Flow<List<AlbumEntity>>

    @Upsert
    abstract suspend fun upsertAll(albums: List<AlbumEntity>)

    @Query("SELECT id FROM albums WHERE serverId = :serverId")
    abstract suspend fun ids(serverId: String): List<String>

    @Query("SELECT COUNT(*) FROM albums WHERE serverId = :serverId")
    abstract suspend fun count(serverId: String): Int

    /** The subset of [ids] already stored. */
    open suspend fun knownIds(serverId: String, ids: Collection<String>): List<String> =
        ids.chunked(SQL_CHUNK).flatMap { knownIdsChunk(serverId, it) }

    @Query("UPDATE albums SET starredAt = :starredAt WHERE serverId = :serverId AND id = :id")
    abstract suspend fun setStarred(serverId: String, id: String, starredAt: Long?)

    @Query("UPDATE albums SET userRating = :rating WHERE serverId = :serverId AND id = :id")
    abstract suspend fun setRating(serverId: String, id: String, rating: Int?)

    /** Replaces the artist credits of [albumIds] with [refs]. */
    @Transaction
    open suspend fun replaceAlbumArtists(
        serverId: String,
        albumIds: Collection<String>,
        refs: List<AlbumArtistCrossRef>,
    ) {
        albumIds.chunked(SQL_CHUNK).forEach { deleteAlbumArtistsChunk(serverId, it) }
        insertAlbumArtists(refs)
    }

    /** Replaces the genre tags of [albumIds] with [refs]. */
    @Transaction
    open suspend fun replaceAlbumGenres(
        serverId: String,
        albumIds: Collection<String>,
        refs: List<AlbumGenreCrossRef>,
    ) {
        albumIds.chunked(SQL_CHUNK).forEach { deleteAlbumGenresChunk(serverId, it) }
        insertAlbumGenres(refs)
    }

    /** Deletes albums with their songs, artist credits and genre tags. */
    @Transaction
    open suspend fun deleteByIds(serverId: String, ids: Collection<String>) {
        ids.chunked(SQL_CHUNK).forEach {
            deleteAlbumArtistsChunk(serverId, it)
            deleteAlbumGenresChunk(serverId, it)
            deleteSongsOfAlbumsChunk(serverId, it)
            deleteChunk(serverId, it)
        }
    }

    @Query("SELECT id FROM albums WHERE serverId = :serverId AND id IN (:ids)")
    protected abstract suspend fun knownIdsChunk(serverId: String, ids: List<String>): List<String>

    @Insert
    protected abstract suspend fun insertAlbumArtists(refs: List<AlbumArtistCrossRef>)

    @Query("DELETE FROM album_artists WHERE serverId = :serverId AND albumId IN (:albumIds)")
    protected abstract suspend fun deleteAlbumArtistsChunk(serverId: String, albumIds: List<String>)

    @Insert
    protected abstract suspend fun insertAlbumGenres(refs: List<AlbumGenreCrossRef>)

    @Query("DELETE FROM album_genres WHERE serverId = :serverId AND albumId IN (:albumIds)")
    protected abstract suspend fun deleteAlbumGenresChunk(serverId: String, albumIds: List<String>)

    @Query("DELETE FROM songs WHERE serverId = :serverId AND albumId IN (:albumIds)")
    protected abstract suspend fun deleteSongsOfAlbumsChunk(serverId: String, albumIds: List<String>)

    @Query("DELETE FROM albums WHERE serverId = :serverId AND id IN (:ids)")
    protected abstract suspend fun deleteChunk(serverId: String, ids: List<String>)
}

@Dao
abstract class SongDao {
    // The Songs tab: one query per sort, then the same six limited to songs with or without a
    // finished download (the "Downloaded" chip, offline mode). Ties are broken by ID for stable paging.

    @Query("SELECT * FROM songs WHERE $STARRED_FILTER $SONGS_BY_TITLE")
    abstract fun pagingSourceByTitle(serverId: String, starred: Boolean?): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $STARRED_FILTER $SONGS_BY_ARTIST")
    abstract fun pagingSourceByArtist(serverId: String, starred: Boolean?): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $STARRED_FILTER $SONGS_BY_ALBUM")
    abstract fun pagingSourceByAlbum(serverId: String, starred: Boolean?): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $STARRED_FILTER $SONGS_BY_ADDED_DATE")
    abstract fun pagingSourceByRecentlyAdded(serverId: String, starred: Boolean?): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $STARRED_FILTER $SONGS_BY_YEAR")
    abstract fun pagingSourceByYear(serverId: String, starred: Boolean?): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $STARRED_FILTER $SONGS_BY_PLAY_COUNT")
    abstract fun pagingSourceByPlayCount(serverId: String, starred: Boolean?): PagingSource<Int, SongEntity>

    @Query("SELECT COUNT(*) FROM songs WHERE $STARRED_FILTER")
    abstract fun observeCount(serverId: String, starred: Boolean?): Flow<Int>

    /** The runs of initials in [pagingSourceByTitle]'s list. */
    @Query("$NAME_INITIALS FROM songs WHERE $STARRED_FILTER $BY_KEY_START")
    abstract fun observeTitleInitials(serverId: String, starred: Boolean?): Flow<List<InitialCount>>

    /** The runs of initials in [pagingSourceByArtist]'s list. */
    @Query("$ARTIST_NAME_INITIALS FROM songs WHERE $STARRED_FILTER $BY_KEY_START")
    abstract fun observeArtistInitials(serverId: String, starred: Boolean?): Flow<List<InitialCount>>

    /** The runs of initials in [pagingSourceByAlbum]'s list. */
    @Query("$ALBUM_NAME_INITIALS FROM songs WHERE $STARRED_FILTER $BY_KEY_START")
    abstract fun observeAlbumInitials(serverId: String, starred: Boolean?): Flow<List<InitialCount>>

    @Query("SELECT * FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $SONGS_BY_TITLE")
    abstract fun downloadFilteredPagingSourceByTitle(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $SONGS_BY_ARTIST")
    abstract fun downloadFilteredPagingSourceByArtist(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $SONGS_BY_ALBUM")
    abstract fun downloadFilteredPagingSourceByAlbum(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $SONGS_BY_ADDED_DATE")
    abstract fun downloadFilteredPagingSourceByRecentlyAdded(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $SONGS_BY_YEAR")
    abstract fun downloadFilteredPagingSourceByYear(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $SONGS_BY_PLAY_COUNT")
    abstract fun downloadFilteredPagingSourceByPlayCount(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): PagingSource<Int, SongEntity>

    @Query("SELECT COUNT(*) FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD")
    abstract fun observeDownloadFilteredCount(serverId: String, starred: Boolean?, downloaded: Boolean): Flow<Int>

    @Query("$NAME_INITIALS FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $BY_KEY_START")
    abstract fun observeDownloadFilteredTitleInitials(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): Flow<List<InitialCount>>

    @Query("$ARTIST_NAME_INITIALS FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $BY_KEY_START")
    abstract fun observeDownloadFilteredArtistInitials(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): Flow<List<InitialCount>>

    @Query("$ALBUM_NAME_INITIALS FROM songs WHERE $SONG_FILTER_BY_DOWNLOAD $BY_KEY_START")
    abstract fun observeDownloadFilteredAlbumInitials(
        serverId: String,
        starred: Boolean?,
        downloaded: Boolean,
    ): Flow<List<InitialCount>>

    @Query("SELECT * FROM songs WHERE serverId = :serverId AND genre = :genre ORDER BY sortName")
    abstract fun pagingSourceByGenre(serverId: String, genre: String): PagingSource<Int, SongEntity>

    /** Every song with a finished download, in no particular order: what Shuffle all plays offline. */
    @Query(
        """
        SELECT songs.* FROM songs INNER JOIN downloads ON downloads.serverId = songs.serverId AND downloads.songId = songs.id
        WHERE songs.serverId = :serverId AND downloads.state = 'Completed'
        """,
    )
    abstract suspend fun getDownloaded(serverId: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE serverId = :serverId AND albumId = :albumId ORDER BY discNumber, track, sortName")
    abstract fun observeByAlbum(serverId: String, albumId: String): Flow<List<SongEntity>>

    /**
     * The artist's songs, most played first: the ones they are the artist of, every song of their own albums,
     * and on albums that only credit them in OpenSubsonic `artists`, the songs whose `artists` hold [credit]
     * ([JsonColumns.artistCredit]). Both lookups go by an index, so a big library costs no more than the artist does.
     */
    @Query(
        """
        SELECT * FROM songs WHERE serverId = :serverId AND (
            artistId = :artistId
            OR albumId IN (SELECT id FROM albums WHERE serverId = :serverId AND artistId = :artistId)
            OR (
                albumId IN (SELECT albumId FROM album_artists WHERE serverId = :serverId AND artistId = :artistId)
                AND instr(artists, :credit) > 0
            )
        )
        $SONGS_BY_PLAY_COUNT
        """,
    )
    protected abstract fun observeByArtist(serverId: String, artistId: String, credit: String): Flow<List<SongEntity>>

    /** The artist's songs, most played first, with the ones that only credit them. */
    fun observeByArtist(serverId: String, artistId: String): Flow<List<SongEntity>> =
        observeByArtist(serverId, artistId, JsonColumns.artistCredit(artistId))

    @Query("SELECT * FROM songs WHERE serverId = :serverId AND id = :id")
    abstract fun observe(serverId: String, id: String): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE serverId = :serverId")
    abstract suspend fun getAll(serverId: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE serverId = :serverId AND starredAt IS NOT NULL ORDER BY starredAt DESC")
    abstract fun observeStarred(serverId: String): Flow<List<SongEntity>>

    /** Songs for [ids], in no particular order. Missing IDs are skipped. */
    open suspend fun getByIds(serverId: String, ids: Collection<String>): List<SongEntity> =
        ids.distinct().chunked(SQL_CHUNK).flatMap { getByIdsChunk(serverId, it) }

    /** Songs of [albumIds], each album in disc then track order; albums in no particular order. */
    open suspend fun getByAlbumIds(serverId: String, albumIds: Collection<String>): List<SongEntity> =
        albumIds.distinct().chunked(SQL_CHUNK).flatMap { getByAlbumIdsChunk(serverId, it) }

    @Upsert
    abstract suspend fun upsertAll(songs: List<SongEntity>)

    @Query("UPDATE songs SET starredAt = :starredAt WHERE serverId = :serverId AND id = :id")
    abstract suspend fun setStarred(serverId: String, id: String, starredAt: Long?)

    @Query("UPDATE songs SET userRating = :rating WHERE serverId = :serverId AND id = :id")
    abstract suspend fun setRating(serverId: String, id: String, rating: Int?)

    /**
     * Makes [songs] the complete track list of [albumIds]: songs no longer on those albums are removed,
     * or left for the caller to delete unless [deleteRemoved]. Returns their IDs.
     */
    @Transaction
    open suspend fun replaceSongsOfAlbums(
        serverId: String,
        albumIds: Collection<String>,
        songs: List<SongEntity>,
        deleteRemoved: Boolean = true,
    ): List<String> {
        val keep = songs.mapTo(HashSet()) { it.id }
        val removed = albumIds.chunked(SQL_CHUNK).flatMap { idsOfAlbumsChunk(serverId, it) }.filterNot { it in keep }
        if (deleteRemoved) deleteByIds(serverId, removed)
        upsertAll(songs)
        return removed
    }

    @Transaction
    open suspend fun deleteByIds(serverId: String, ids: Collection<String>) {
        ids.chunked(SQL_CHUNK).forEach { deleteChunk(serverId, it) }
    }

    @Query("SELECT * FROM songs WHERE serverId = :serverId AND id IN (:ids)")
    protected abstract suspend fun getByIdsChunk(serverId: String, ids: List<String>): List<SongEntity>

    @Query(
        "SELECT * FROM songs WHERE serverId = :serverId AND albumId IN (:albumIds) " +
            "ORDER BY albumId, discNumber, track, sortName",
    )
    protected abstract suspend fun getByAlbumIdsChunk(serverId: String, albumIds: List<String>): List<SongEntity>

    @Query("SELECT id FROM songs WHERE serverId = :serverId AND albumId IN (:albumIds)")
    protected abstract suspend fun idsOfAlbumsChunk(serverId: String, albumIds: List<String>): List<String>

    @Query("DELETE FROM songs WHERE serverId = :serverId AND id IN (:ids)")
    protected abstract suspend fun deleteChunk(serverId: String, ids: List<String>)
}

@Dao
abstract class GenreDao {
    @Query("SELECT * FROM genres WHERE serverId = :serverId ORDER BY name COLLATE NOCASE")
    abstract fun observeAll(serverId: String): Flow<List<GenreEntity>>

    /**
     * The genres of albums with a downloaded song, counting only those albums and their downloaded
     * songs. An album is in a genre as in [ALBUM_FILTER], so a genre's page lists as many.
     */
    @Query(
        """
        SELECT d.serverId AS serverId, g.genre AS name,
            COUNT(DISTINCT s.id) AS songCount, COUNT(DISTINCT s.albumId) AS albumCount
        FROM downloads d
        INNER JOIN songs s ON s.serverId = d.serverId AND s.id = d.songId
        INNER JOIN (
            SELECT albumId, genre FROM album_genres WHERE serverId = :serverId
            UNION SELECT id, genre FROM albums WHERE serverId = :serverId AND genre IS NOT NULL AND genre != ''
        ) g ON g.albumId = s.albumId
        WHERE d.serverId = :serverId AND d.state = 'Completed'
        GROUP BY g.genre ORDER BY g.genre COLLATE NOCASE
        """,
    )
    abstract fun observeDownloaded(serverId: String): Flow<List<GenreEntity>>

    @Transaction
    open suspend fun replaceAll(serverId: String, genres: List<GenreEntity>) {
        deleteAll(serverId)
        insertAll(genres)
    }

    @Query("DELETE FROM genres WHERE serverId = :serverId")
    protected abstract suspend fun deleteAll(serverId: String)

    @Upsert
    protected abstract suspend fun insertAll(genres: List<GenreEntity>)
}

@Dao
abstract class PlaylistDao {
    @Query("SELECT * FROM playlists WHERE serverId = :serverId ORDER BY name COLLATE NOCASE")
    abstract fun observeAll(serverId: String): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE serverId = :serverId AND id = :id")
    abstract fun observe(serverId: String, id: String): Flow<PlaylistEntity?>

    /** The playlist's songs in order, duplicates included. Songs not yet synced are skipped. */
    @Query(
        """
        SELECT songs.* FROM playlist_songs
        INNER JOIN songs ON songs.serverId = playlist_songs.serverId AND songs.id = playlist_songs.songId
        WHERE playlist_songs.serverId = :serverId AND playlist_songs.playlistId = :playlistId
        ORDER BY playlist_songs.position
        """,
    )
    abstract fun observeSongs(serverId: String, playlistId: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM playlists WHERE serverId = :serverId")
    abstract suspend fun getAll(serverId: String): List<PlaylistEntity>

    /**
     * The playlists whose names match [query] as Search matches other names
     * ([FtsQuery.matchesPrefixes]), in name order, at most [limit]. Playlists have no FTS table; a
     * user has few enough of them to match in memory.
     */
    open suspend fun search(serverId: String, query: String, limit: Int): List<PlaylistEntity> =
        getAllByName(serverId).filter { FtsQuery.matchesPrefixes(it.name, query) }.take(limit)

    @Query("SELECT * FROM playlists WHERE serverId = :serverId ORDER BY name COLLATE NOCASE")
    protected abstract suspend fun getAllByName(serverId: String): List<PlaylistEntity>

    @Upsert
    abstract suspend fun upsertAll(playlists: List<PlaylistEntity>)

    /** Stores the playlist and makes [songIds] its complete track list. */
    @Transaction
    open suspend fun replacePlaylist(playlist: PlaylistEntity, songIds: List<String>) {
        upsertAll(listOf(playlist))
        deleteSongs(playlist.serverId, playlist.id)
        insertSongs(songIds.mapIndexed { index, id -> PlaylistSongEntity(playlist.serverId, playlist.id, index, id) })
    }

    @Transaction
    open suspend fun deleteByIds(serverId: String, ids: Collection<String>) {
        ids.forEach {
            deleteSongs(serverId, it)
            delete(serverId, it)
        }
    }

    @Query("DELETE FROM playlists WHERE serverId = :serverId AND id = :id")
    protected abstract suspend fun delete(serverId: String, id: String)

    @Query("DELETE FROM playlist_songs WHERE serverId = :serverId AND playlistId = :playlistId")
    protected abstract suspend fun deleteSongs(serverId: String, playlistId: String)

    @Insert
    protected abstract suspend fun insertSongs(songs: List<PlaylistSongEntity>)
}

@Dao
abstract class AlbumListDao {
    @Query(
        """
        SELECT albums.* FROM album_list_entries
        INNER JOIN albums ON albums.serverId = album_list_entries.serverId AND albums.id = album_list_entries.albumId
        WHERE album_list_entries.serverId = :serverId AND album_list_entries.listType = :listType
        ORDER BY album_list_entries.position
        """,
    )
    abstract fun observeAlbums(serverId: String, listType: String): Flow<List<AlbumEntity>>

    @Transaction
    open suspend fun replace(serverId: String, listType: String, albumIds: List<String>) {
        deleteList(serverId, listType)
        insertAll(albumIds.mapIndexed { index, id -> AlbumListEntryEntity(serverId, listType, index, id) })
    }

    @Query("DELETE FROM album_list_entries WHERE serverId = :serverId AND listType = :listType")
    protected abstract suspend fun deleteList(serverId: String, listType: String)

    @Upsert
    protected abstract suspend fun insertAll(entries: List<AlbumListEntryEntity>)
}
