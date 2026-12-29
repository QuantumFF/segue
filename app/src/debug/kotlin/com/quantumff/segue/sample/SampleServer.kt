package com.quantumff.segue.sample

import com.quantumff.segue.core.network.model.NetworkAlbum
import com.quantumff.segue.core.network.model.NetworkAlbumList
import com.quantumff.segue.core.network.model.NetworkArtist
import com.quantumff.segue.core.network.model.NetworkArtistIndex
import com.quantumff.segue.core.network.model.NetworkArtistInfo
import com.quantumff.segue.core.network.model.NetworkChild
import com.quantumff.segue.core.network.model.NetworkError
import com.quantumff.segue.core.network.model.NetworkExtension
import com.quantumff.segue.core.network.model.NetworkGenre
import com.quantumff.segue.core.network.model.NetworkGenres
import com.quantumff.segue.core.network.model.NetworkIndex
import com.quantumff.segue.core.network.model.NetworkInternetRadioStations
import com.quantumff.segue.core.network.model.NetworkLicense
import com.quantumff.segue.core.network.model.NetworkLyricLine
import com.quantumff.segue.core.network.model.NetworkLyricsList
import com.quantumff.segue.core.network.model.NetworkMusicFolder
import com.quantumff.segue.core.network.model.NetworkMusicFolders
import com.quantumff.segue.core.network.model.NetworkPlayQueue
import com.quantumff.segue.core.network.model.NetworkPlayQueueByIndex
import com.quantumff.segue.core.network.model.NetworkPlaylist
import com.quantumff.segue.core.network.model.NetworkPlaylists
import com.quantumff.segue.core.network.model.NetworkSearchResult3
import com.quantumff.segue.core.network.model.NetworkSongList
import com.quantumff.segue.core.network.model.NetworkStructuredLyrics
import com.quantumff.segue.core.network.model.SubsonicEnvelope
import com.quantumff.segue.core.network.model.SubsonicResponse
import java.io.File
import java.net.InetAddress
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.random.Random
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import okio.BufferedSink

/**
 * An OpenSubsonic server for [SampleLibrary] that runs inside the debug app. Segue signs in to it
 * like to any other server, so everything above the network is the real thing, but nothing leaves the
 * device. It accepts any username and password.
 */
internal class SampleServer(stateFile: File, private val drawCover: (id: String, size: Int) -> ByteArray) {
    private val store = SampleStateStore(stateFile)
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = respond(request)
        }
    }
    private val state get() = store.state

    /** Listens on this device only. */
    fun start(port: Int): String {
        // One line in logcat for every request otherwise.
        Logger.getLogger(MockWebServer::class.java.name).level = Level.WARNING
        // The file says that there is a sample server to bring back with the next process.
        store.update { it }
        server.start(InetAddress.getByName(HOST), port)
        return "http://$HOST:${server.port}"
    }

    fun close() = server.close()

    private fun respond(request: RecordedRequest): MockResponse {
        // MockWebServer keeps every request for tests to look at, which nothing here does.
        while (server.takeRequest(0, TimeUnit.MILLISECONDS) != null) Unit
        val call = Call(request.url, request.body?.utf8().orEmpty())
        return try {
            when (call.endpoint) {
                "stream", "download" -> audio(song(call.id), request.headers["Range"])
                "getCoverArt" -> cover(call.id, call.int("size", DEFAULT_COVER_SIZE))
                else -> json(answer(call))
            }
        } catch (e: NoSuchElementException) {
            json(response(status = "failed").copy(error = NetworkError(ERROR_NOT_FOUND, e.message)))
        }
    }

    private class Call(url: HttpUrl, form: String) {
        val endpoint = url.encodedPath.substringAfterLast('/').removeSuffix(".view")
        private val query = url
        private val body = "http://form/?$form".toHttpUrl()

        val id get() = string("id") ?: throw NoSuchElementException("id is missing")
        fun string(name: String): String? = query.queryParameter(name) ?: body.queryParameter(name)
        fun strings(name: String): List<String> =
            (query.queryParameterValues(name) + body.queryParameterValues(name)).filterNotNull()
        fun int(name: String, default: Int): Int = string(name)?.toIntOrNull() ?: default
    }

    private fun response(status: String = "ok") = SubsonicResponse(
        status = status,
        version = "1.16.1",
        type = "segue-sample",
        serverVersion = "1",
        openSubsonic = true,
    )

    @Suppress("CyclomaticComplexMethod")
    private fun answer(call: Call): SubsonicResponse {
        val ok = response()
        return when (call.endpoint) {
            "ping" -> ok

            "getOpenSubsonicExtensions" -> ok.copy(
                openSubsonicExtensions = listOf("songLyrics", "formPost", "indexBasedQueue", "topSongsByArtistId")
                    .map { NetworkExtension(it, listOf(1)) },
            )

            "getLicense" -> ok.copy(license = NetworkLicense(valid = true))

            "getMusicFolders" -> ok.copy(musicFolders = NetworkMusicFolders(listOf(NetworkMusicFolder("1", "Sample"))))

            "getArtists" -> ok.copy(artists = artistIndex())

            "getArtist" -> ok.copy(artist = artist(call.id).let { it.copy(album = it.album.map(::withState)) })

            "getAlbum" -> ok.copy(album = album(call.id).let { it.copy(song = it.song.map(::withState)) })

            "getAlbumList2" -> ok.copy(albumList2 = NetworkAlbumList(albumList(call)))

            "getSong" -> ok.copy(song = withState(song(call.id)))

            "getGenres" -> ok.copy(genres = NetworkGenres(genres()))

            "getSongsByGenre" -> ok.copy(
                songsByGenre = songList(SampleLibrary.songs.filter { it.genre == call.string("genre") }, call),
            )

            "search3" -> ok.copy(searchResult3 = search(call))

            "getSimilarSongs2" -> ok.copy(similarSongs2 = NetworkSongList(similarSongs(call.id, call.int("count", 50))))

            "getTopSongs" -> ok.copy(
                topSongs = NetworkSongList(
                    SampleLibrary.songs.filter { it.artist == call.string("artist") }
                        .take(call.int("count", 50)).map(::withState),
                ),
            )

            "getArtistInfo2" -> ok.copy(artistInfo2 = artistInfo(artist(call.id)))

            "getLyricsBySongId" -> ok.copy(lyricsList = NetworkLyricsList(lyrics(song(call.id))))

            "getInternetRadioStations" -> ok.copy(internetRadioStations = NetworkInternetRadioStations())

            "getPlaylists" -> ok.copy(playlists = NetworkPlaylists(state.playlists.map { playlist(it) }))

            "getPlaylist" -> ok.copy(playlist = playlist(samplePlaylist(call.id), withSongs = true))

            "getPlayQueue" -> ok.copy(playQueue = state.queue?.let(::playQueue))

            "getPlayQueueByIndex" -> ok.copy(playQueueByIndex = state.queue?.let(::playQueueByIndex))

            else -> if (change(call)) ok else throw NoSuchElementException("no such endpoint: ${call.endpoint}")
        }
    }

    // ---- Changes ----

    /** False when the endpoint is unknown. */
    private fun change(call: Call): Boolean {
        val now = Instant.now().toString()
        when (call.endpoint) {
            "star" -> store.update { it.copy(starred = it.starred + starIds(call).associateWith { now }) }

            "unstar" -> store.update { it.copy(starred = it.starred - starIds(call).toSet()) }

            "setRating" -> store.update {
                val rating = call.int("rating", 0)
                it.copy(ratings = if (rating == 0) it.ratings - call.id else it.ratings + (call.id to rating))
            }

            "scrobble" -> if (call.string("submission") != "false") {
                val played = call.strings("id").mapNotNull { id -> SampleLibrary.songs.find { it.id == id }?.albumId }
                store.update { old ->
                    old.copy(
                        plays = old.plays + played.associateWith { (old.plays[it] ?: 0) + 1 },
                        lastPlayed = old.lastPlayed + played.associateWith { now },
                    )
                }
            }

            "savePlayQueue", "savePlayQueueByIndex" -> saveQueue(call, now)

            "createPlaylist" -> store.update {
                val number = it.playlistsMade + 1
                val made = SamplePlaylist("pl-$number", call.string("name").orEmpty(), call.strings("songId"), now)
                it.copy(playlists = it.playlists + made, playlistsMade = number)
            }

            "updatePlaylist" -> updatePlaylist(call, now)

            "deletePlaylist" -> store.update { it.copy(playlists = it.playlists - samplePlaylist(call.id)) }

            else -> return false
        }
        return true
    }

    private fun starIds(call: Call) = call.strings("id") + call.strings("albumId") + call.strings("artistId")

    private fun saveQueue(call: Call, now: String) = store.update {
        val ids = call.strings("id")
        val index = call.string("currentIndex")?.toIntOrNull() ?: ids.indexOf(call.string("current")).coerceAtLeast(0)
        val position = call.string("position")?.toLongOrNull() ?: 0
        val queue = SampleQueue(ids, index, position, now, call.string("c") ?: "Segue")
        it.copy(queue = queue.takeIf { ids.isNotEmpty() })
    }

    private fun updatePlaylist(call: Call, now: String) {
        val old = samplePlaylist(call.string("playlistId").orEmpty())
        val removed = call.strings("songIndexToRemove").mapNotNull { it.toIntOrNull() }.toSet()
        val new = old.copy(
            name = call.string("name") ?: old.name,
            comment = call.string("comment") ?: old.comment,
            public = call.string("public")?.toBoolean() ?: old.public,
            songIds = old.songIds.filterIndexed { i, _ -> i !in removed } + call.strings("songIdToAdd"),
            changed = now,
        )
        store.update { state -> state.copy(playlists = state.playlists.map { if (it.id == old.id) new else it }) }
    }

    // ---- Reads ----

    private fun song(id: String) =
        SampleLibrary.songs.find { it.id == id } ?: throw NoSuchElementException("no song $id")

    private fun album(id: String) =
        withState(SampleLibrary.albums.find { it.id == id } ?: throw NoSuchElementException("no album $id"))

    private fun artist(id: String) =
        withState(SampleLibrary.artists.find { it.id == id } ?: throw NoSuchElementException("no artist $id"))

    private fun samplePlaylist(id: String) =
        state.playlists.find { it.id == id } ?: throw NoSuchElementException("no playlist $id")

    private fun withState(song: NetworkChild) =
        song.copy(starred = state.starred[song.id], userRating = state.ratings[song.id])

    private fun withState(album: NetworkAlbum) = album.copy(
        starred = state.starred[album.id],
        userRating = state.ratings[album.id],
        playCount = state.plays[album.id]?.toLong(),
        played = state.lastPlayed[album.id],
    )

    private fun withState(artist: NetworkArtist) =
        artist.copy(starred = state.starred[artist.id], userRating = state.ratings[artist.id])

    private fun artistIndex() = NetworkArtistIndex(
        lastModified = LIBRARY_MODIFIED,
        index = SampleLibrary.artists.map { withState(it).copy(album = emptyList()) }
            .groupBy { artist -> artist.name.first().takeIf { it in 'A'..'Z' }?.toString() ?: "#" }
            .map { (letter, artists) -> NetworkIndex(letter, artists) },
    )

    private fun albumList(call: Call): List<NetworkAlbum> {
        val all = SampleLibrary.albums
        val years = call.int("fromYear", 0) to call.int("toYear", Int.MAX_VALUE)
        val sorted = when (val type = call.string("type")) {
            "alphabeticalByName" -> all.sortedBy { it.name }

            "alphabeticalByArtist" -> all.sortedBy { it.artist }

            "newest" -> all.sortedByDescending { it.created }

            "recent" -> all.filter { it.id in state.lastPlayed }.sortedByDescending { state.lastPlayed[it.id] }

            "frequent" -> all.filter { it.id in state.plays }.sortedByDescending { state.plays[it.id] }

            "highest" -> all.filter { it.id in state.ratings }.sortedByDescending { state.ratings[it.id] }

            "starred" -> all.filter { it.id in state.starred }.sortedByDescending { state.starred[it.id] }

            "random" -> all.shuffled()

            "byGenre" -> all.filter { it.genre == call.string("genre") }

            "byYear" -> all.filter {
                (it.year ?: 0) in
                    minOf(years.first, years.second)..maxOf(years.first, years.second)
            }
                .sortedBy { it.year }.let { if (years.first > years.second) it.reversed() else it }

            else -> throw NoSuchElementException("no album list $type")
        }
        return sorted.drop(call.int("offset", 0)).take(call.int("size", 10)).map {
            withState(it).copy(song = emptyList())
        }
    }

    private fun songList(songs: List<NetworkChild>, call: Call) =
        NetworkSongList(songs.drop(call.int("offset", 0)).take(call.int("count", 10)).map(::withState))

    private fun genres() = SampleLibrary.albums.filter {
        it.genre != null
    }.groupBy { it.genre }.map { (genre, albums) ->
        NetworkGenre(value = genre.orEmpty(), songCount = albums.sumOf { it.songCount }, albumCount = albums.size)
    }

    private fun search(call: Call): NetworkSearchResult3 {
        val query = call.string("query").orEmpty().trim('"')
        fun <T> List<T>.page(kind: String, vararg fields: (T) -> String?) =
            filter { item -> fields.any { it(item).orEmpty().contains(query, ignoreCase = true) } }
                .drop(call.int("${kind}Offset", 0)).take(call.int("${kind}Count", 20))
        return NetworkSearchResult3(
            artist = SampleLibrary.artists.page("artist", { it.name }).map { withState(it).copy(album = emptyList()) },
            album = SampleLibrary.albums.page("album", { it.name }, { it.artist })
                .map { withState(it).copy(song = emptyList()) },
            song = SampleLibrary.songs.page("song", { it.title }, { it.artist }, { it.album }).map(::withState),
        )
    }

    /** Songs of the same genre as a song, an album or an artist. */
    private fun similarSongs(id: String, count: Int): List<NetworkChild> {
        val seed = SampleLibrary.songs.firstOrNull { it.id == id || it.albumId == id || it.artistId == id }
            ?: throw NoSuchElementException("nothing with ID $id")
        return SampleLibrary.songs.filter { it.genre == seed.genre && it.id != seed.id }
            .shuffled(Random(id.hashCode())).take(count).map(::withState)
    }

    private fun artistInfo(artist: NetworkArtist) = NetworkArtistInfo(
        biography = "${artist.name} is an invented artist in Segue's sample library, with ${artist.albumCount} " +
            "albums here. This text is long enough to show how a biography wraps and where it is cut off.",
        similarArtist = SampleLibrary.artists.filter { it.id != artist.id }
            .shuffled(Random(artist.id.hashCode())).take(6).map { it.copy(album = emptyList()) },
    )

    /** Synced for two songs in three; the rest have none. */
    private fun lyrics(song: NetworkChild): List<NetworkStructuredLyrics> {
        if (song.track.let { it == null || it % 3 == 0 }) return emptyList()
        val lines = (0 until song.duration step SECONDS_PER_LYRIC_LINE).mapIndexed { i, second ->
            NetworkLyricLine(start = second * 1_000L, value = "Line ${i + 1} of ${song.title}")
        }
        return listOf(
            NetworkStructuredLyrics(
                "en",
                synced = true,
                displayArtist = song.artist,
                displayTitle = song.title,
                line = lines,
            ),
        )
    }

    private fun playlist(playlist: SamplePlaylist, withSongs: Boolean = false): NetworkPlaylist {
        val songs = playlist.songIds.map { withState(song(it)) }
        return NetworkPlaylist(
            id = playlist.id,
            name = playlist.name,
            comment = playlist.comment,
            owner = SAMPLE_USERNAME,
            public = playlist.public,
            songCount = songs.size,
            duration = songs.sumOf { it.duration },
            created = playlist.changed,
            changed = playlist.changed,
            coverArt = playlist.id.takeIf { songs.isNotEmpty() },
            entry = if (withSongs) songs else emptyList(),
        )
    }

    private fun playQueue(queue: SampleQueue) = NetworkPlayQueue(
        entry = queue.songIds.map { withState(song(it)) },
        current = queue.songIds.getOrNull(queue.currentIndex),
        position = queue.positionMillis,
        username = SAMPLE_USERNAME,
        changed = queue.changed,
        changedBy = queue.changedBy,
    )

    private fun playQueueByIndex(queue: SampleQueue) = NetworkPlayQueueByIndex(
        entry = queue.songIds.map { withState(song(it)) },
        currentIndex = queue.currentIndex,
        position = queue.positionMillis,
        username = SAMPLE_USERNAME,
        changed = queue.changed,
        changedBy = queue.changedBy,
    )

    // ---- Media ----

    private fun cover(id: String, size: Int): MockResponse = MockResponse.Builder()
        .addHeader("Content-Type", "image/png")
        .addHeader("Cache-Control", "public, max-age=315360000")
        .body(Buffer().write(drawCover(id, size.coerceIn(1, LARGEST_COVER_SIZE))))
        .build()

    private fun audio(song: NetworkChild, range: String?): MockResponse {
        val audio = SampleAudio(song.id, song.duration)
        val bounds = range?.let { RANGE.matchEntire(it) }?.groupValues
        val first = bounds?.get(1)?.toLong() ?: 0
        val last = bounds?.get(2)?.toLongOrNull()?.coerceAtMost(audio.sizeBytes - 1) ?: (audio.sizeBytes - 1)
        if (first > last) return MockResponse(code = HTTP_RANGE_NOT_SATISFIABLE)
        val response = MockResponse.Builder()
            .code(if (bounds == null) HTTP_OK else HTTP_PARTIAL)
            .addHeader("Content-Type", SampleAudio.CONTENT_TYPE)
            .addHeader("Accept-Ranges", "bytes")
        if (bounds != null) response.addHeader("Content-Range", "bytes $first-$last/${audio.sizeBytes}")
        return response.body(
            object : MockResponseBody {
                override val contentLength = last - first + 1
                override fun writeTo(sink: BufferedSink) = audio.writeTo(sink, first, last)
            },
        ).build()
    }

    private fun json(response: SubsonicResponse): MockResponse = MockResponse.Builder()
        .addHeader("Content-Type", "application/json")
        .body(JSON.encodeToString(SubsonicEnvelope.serializer(), SubsonicEnvelope(response)))
        .build()

    companion object {
        const val SAMPLE_USERNAME = "sample"
        private const val HOST = "127.0.0.1"
        private const val LIBRARY_MODIFIED = 1_735_732_800_000
        private const val DEFAULT_COVER_SIZE = 600
        private const val LARGEST_COVER_SIZE = 1_200
        private const val SECONDS_PER_LYRIC_LINE = 5
        private const val ERROR_NOT_FOUND = 70
        private const val HTTP_OK = 200
        private const val HTTP_PARTIAL = 206
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private val RANGE = Regex("""bytes=(\d+)-(\d*)""")

        // Leaves out what is not set, as Navidrome does.
        private val JSON = Json { explicitNulls = false }
    }
}
