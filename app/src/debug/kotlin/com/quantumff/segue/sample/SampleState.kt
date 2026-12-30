package com.quantumff.segue.sample

import java.io.File
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What a user changes on the sample server. */
@Serializable
internal data class SampleState(
    /** When each song, album or artist became a favorite, by ID. */
    val starred: Map<String, String> = emptyMap(),
    val ratings: Map<String, Int> = emptyMap(),
    val plays: Map<String, Int> = emptyMap(),
    val lastPlayed: Map<String, String> = emptyMap(),
    val playlists: List<SamplePlaylist> = emptyList(),
    val playlistsMade: Int = 0,
    val queue: SampleQueue? = null,
) {
    companion object {
        private const val EPOCH = "2025-06-01T12:00:00Z"

        /** A new sample server is not blank: some screens only show anything with these. */
        fun initial(): SampleState {
            val albums = SampleLibrary.albums
            val songs = SampleLibrary.songs
            val favorites = albums.filterIndexed { i, _ -> i % 9 == 2 }.map { it.id } +
                songs.filterIndexed { i, _ -> i % 23 == 5 }.map { it.id } +
                SampleLibrary.artists.filterIndexed { i, _ -> i % 6 == 1 }.map { it.id }
            val played = albums.filterIndexed { i, _ -> i % 5 == 0 }
            return SampleState(
                starred = favorites.associateWith { EPOCH },
                ratings = albums.filterIndexed { i, _ -> i % 7 == 3 }.associate { it.id to 4 },
                plays = played.withIndex().associate { (i, album) -> album.id to 3 + i },
                lastPlayed = played.withIndex().associate { (i, album) ->
                    album.id to Instant.parse(EPOCH).plusSeconds(i * 3_600L).toString()
                },
                playlists = listOf(
                    SamplePlaylist("pl-1", "Morning", songs.filterIndexed { i, _ -> i % 31 == 0 }.map { it.id }, EPOCH),
                    SamplePlaylist(
                        "pl-2",
                        "Long drive",
                        songs.filterIndexed { i, _ ->
                            i % 5 == 1
                        }.map { it.id },
                        EPOCH,
                    ),
                    SamplePlaylist("pl-3", "Empty playlist", emptyList(), EPOCH),
                ),
                playlistsMade = 3,
            )
        }
    }
}

@Serializable
internal data class SamplePlaylist(
    val id: String,
    val name: String,
    val songIds: List<String>,
    val changed: String,
    val comment: String? = null,
    val public: Boolean = false,
)

@Serializable
internal data class SampleQueue(
    val songIds: List<String>,
    val currentIndex: Int,
    val positionMillis: Long,
    val changed: String,
    val changedBy: String,
)

/** Keeps a [SampleState] in a file, so favorites and playlists outlive the app's process. */
internal class SampleStateStore(private val file: File) {
    @Volatile
    var state: SampleState = load()
        private set

    @Synchronized
    fun update(change: (SampleState) -> SampleState) {
        state = change(state)
        val next = File(file.path + ".new")
        next.writeText(Json.encodeToString(SampleState.serializer(), state))
        next.renameTo(file)
    }

    private fun load(): SampleState = try {
        if (file.exists()) Json.decodeFromString(SampleState.serializer(), file.readText()) else SampleState.initial()
    } catch (_: SerializationException) {
        // Written by a build whose state looked different.
        SampleState.initial()
    }
}
