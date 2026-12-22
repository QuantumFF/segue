package com.quantumff.segue.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.quantumff.segue.core.database.model.AlbumEntity
import com.quantumff.segue.core.database.model.ArtistEntity
import com.quantumff.segue.core.database.model.SongEntity
import com.quantumff.segue.core.model.InitialCount
import com.quantumff.segue.core.model.sectionIndex
import com.quantumff.segue.core.model.sortKey

fun inMemoryDatabase(): SegueDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SegueDatabase::class.java)
        .allowMainThreadQueries()
        .build()

fun artist(id: String, name: String = id, serverId: String = "s1") =
    ArtistEntity(serverId = serverId, id = id, name = name, sortName = sortKey(name))

fun album(id: String, name: String = id, artistId: String? = null, artist: String? = null, serverId: String = "s1") =
    AlbumEntity(
        serverId = serverId,
        id = id,
        name = name,
        sortName = sortKey(name),
        artist = artist,
        artistId = artistId,
        artistSortName = artist?.let(::sortKey),
    )

fun song(
    id: String,
    title: String = id,
    albumId: String? = null,
    disc: Int? = null,
    track: Int? = null,
    artist: String? = null,
    serverId: String = "s1",
) = SongEntity(
    serverId = serverId,
    id = id,
    title = title,
    sortName = sortKey(title),
    albumId = albumId,
    artist = artist,
    discNumber = disc,
    track = track,
)

/** This song with the artist and album sort keys the sync derives from its names. */
fun SongEntity.withSortKeys() = copy(artistSortName = artist?.let(::sortKey), albumSortName = album?.let(::sortKey))

/** The initial a section index with these counts gives every item, in list order. */
fun List<InitialCount>.initials(): List<String> {
    val index = sectionIndex(this)
    return List(index.itemCount) { index.initialAt(it)!! }
}
