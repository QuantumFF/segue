package com.quantumff.segue.sample

import com.quantumff.segue.core.network.model.NetworkAlbum
import com.quantumff.segue.core.network.model.NetworkArtist
import com.quantumff.segue.core.network.model.NetworkArtistRef
import com.quantumff.segue.core.network.model.NetworkChild
import com.quantumff.segue.core.network.model.NetworkItemGenre
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * An invented music library that is the same on every run, so a screenshot or a step in a script
 * means the same thing tomorrow. Besides ordinary albums it has the ones that break layouts: see
 * [SPECIAL_ALBUMS].
 */
internal object SampleLibrary {
    private val FIRST_ADDED: Instant = Instant.parse("2025-01-01T12:00:00Z")
    private const val ORDINARY_ALBUMS = 60
    private const val SHORTEST_SONG_SECONDS = 95
    private const val SONG_SECONDS_SPREAD = 200

    private val ARTISTS = listOf(
        "Amber Coast", "Birch & Vale", "Cold Harbour", "Delta Lanterns", "Echo Parade", "Fern Hollow",
        "Glass Atlas", "Hollow Tides", "Iris Monroe", "Juniper Static", "Kestrel Line", "Low Orchard",
        "Mira Solano", "Night Ferry", "Oskar Lund Trio", "Paper Comets", "Quiet Engines", "Rosa Kvist",
        "Silver Thicket", "The Understudies",
    )
    private val GENRES = listOf("Ambient", "Electronic", "Folk", "Jazz", "Rock", "Classical", "Hip-Hop", "Soul")
    private val ADJECTIVES = listOf(
        "Second", "Distant", "Golden", "Quiet", "Broken", "Northern", "Paper", "Slow", "Hidden", "Bright",
        "Hollow", "Early",
    )
    private val NOUNS = listOf(
        "Light", "Harbour", "Letters", "Weather", "Rooms", "Signals", "Gardens", "Machines", "Rivers",
        "Maps", "Winter", "Satellites", "Bridges",
    )

    private class Plan(
        val title: String,
        val artist: String,
        val songs: Int,
        val discs: Int = 1,
        val year: Int? = null,
        val genre: String? = null,
        val hasCover: Boolean = true,
        val isCompilation: Boolean = false,
        val songTitle: ((Int) -> String)? = null,
    )

    /** Each is here for one thing a screen can get wrong. */
    private val SPECIAL_ALBUMS = listOf(
        Plan(
            title = "A Title Long Enough to Wrap Onto a Third Line on Any Phone, and Then Be Cut Off (Deluxe Edition)",
            artist = "The Orchestra of Unreasonably Long and Complicated Names",
            songs = 4,
            year = 1998,
            genre = "Classical",
            songTitle = { "Movement $it, Which Also Has a Title That Does Not Fit Beside Its Duration" },
        ),
        Plan("夜の図書館", "青い灯台", songs = 6, year = 2019, genre = "Electronic", songTitle = { "第${it}章" }),
        Plan("موسيقى الليل", "نجوم الصحراء", songs = 5, year = 2015, genre = "Folk", songTitle = { "أغنية $it" }),
        Plan("Three Discs", "Kestrel Line", songs = 36, discs = 3, year = 2008, genre = "Rock"),
        Plan("Various Shores", "Various Artists", songs = 12, year = 2021, genre = "Soul", isCompilation = true),
        Plan("No Cover", "Low Orchard", songs = 7, year = 2003, genre = "Jazz", hasCover = false),
        Plan("No Year or Genre", "Echo Parade", songs = 5),
        Plan("One Song", "Mira Solano", songs = 1, year = 2024, genre = "Ambient"),
        Plan("Sixty Songs", "Paper Comets", songs = 60, year = 2011, genre = "Hip-Hop"),
    )

    val albums: List<NetworkAlbum> = (ordinaryAlbums() + SPECIAL_ALBUMS).mapIndexed(::album)
    val songs: List<NetworkChild> = albums.flatMap { it.song }
    val artists: List<NetworkArtist> = albums.groupBy { it.artistId }.map { (id, theirs) ->
        val albumsNewestFirst = theirs.sortedByDescending { it.year }.map { it.copy(song = emptyList()) }
        NetworkArtist(
            id = requireNotNull(id),
            name = requireNotNull(theirs.first().artist),
            coverArt = id,
            albumCount = theirs.size,
            album = albumsNewestFirst,
        )
    }.sortedBy { it.name }

    private fun ordinaryAlbums() = List(ORDINARY_ALBUMS) { i ->
        Plan(
            title = "${ADJECTIVES[i % ADJECTIVES.size]} ${NOUNS[i % NOUNS.size]}",
            artist = ARTISTS[i % ARTISTS.size],
            songs = 7 + i % 6,
            year = 1975 + i * 7 % 50,
            genre = GENRES[i % GENRES.size],
        )
    }

    private fun album(index: Int, plan: Plan): NetworkAlbum {
        val id = "al-$index"
        val cover = id.takeIf { plan.hasCover }
        val artistId = artistId(plan.artist)
        val genres = listOfNotNull(plan.genre?.let(::NetworkItemGenre))
        val created = FIRST_ADDED.plus(index.toLong(), ChronoUnit.DAYS).toString()
        val perDisc = plan.songs / plan.discs
        val songs = List(plan.songs) { i ->
            val number = i + 1
            // A compilation's songs are by different artists than the album.
            val artist = if (plan.isCompilation) ARTISTS[i % ARTISTS.size] else plan.artist
            val seconds = SHORTEST_SONG_SECONDS + (index * 31 + i * 53) % SONG_SECONDS_SPREAD
            NetworkChild(
                id = "so-$index-$i",
                parent = id,
                title = plan.songTitle?.invoke(number) ?: songTitle(index, i),
                album = plan.title,
                albumId = id,
                artist = artist,
                artistId = artistId(artist),
                displayArtist = artist,
                artists = listOf(NetworkArtistRef(artistId(artist), artist)),
                albumArtists = listOf(NetworkArtistRef(artistId, plan.artist)),
                displayAlbumArtist = plan.artist,
                track = i % perDisc + 1,
                discNumber = i / perDisc + 1,
                year = plan.year,
                genre = plan.genre,
                genres = genres,
                coverArt = cover,
                duration = seconds,
                size = SampleAudio.sizeBytes(seconds),
                contentType = SampleAudio.CONTENT_TYPE,
                suffix = "wav",
                bitRate = SampleAudio.BIT_RATE_KBPS,
                samplingRate = SampleAudio.SAMPLE_RATE,
                bitDepth = SampleAudio.BIT_DEPTH,
                channelCount = 1,
                created = created,
                type = "music",
                mediaType = "song",
            )
        }
        return NetworkAlbum(
            id = id,
            name = plan.title,
            artist = plan.artist,
            artistId = artistId,
            displayArtist = plan.artist,
            artists = listOf(NetworkArtistRef(artistId, plan.artist)),
            coverArt = cover,
            songCount = songs.size,
            duration = songs.sumOf { it.duration },
            created = created,
            year = plan.year,
            genre = plan.genre,
            genres = genres,
            isCompilation = plan.isCompilation,
            song = songs,
        )
    }

    private fun songTitle(album: Int, song: Int): String {
        val noun = NOUNS[(album + song * 5) % NOUNS.size]
        return if (song % 3 == 0) noun else "${ADJECTIVES[(album * 5 + song) % ADJECTIVES.size]} $noun"
    }

    private fun artistId(name: String) = "ar-" + name.hashCode().toUInt().toString(radix = 36)
}
