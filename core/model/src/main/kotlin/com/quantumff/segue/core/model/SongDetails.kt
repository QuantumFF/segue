package com.quantumff.segue.core.model

import java.util.Locale

/**
 * A song's tags and file, for its details sheet (a song menu's Info). Missing values are null and their
 * rows are left out.
 */
data class SongDetails(
    val tags: SongTags,
    val format: String?,
    val bitRateKbps: Int?,
    val samplingRateHz: Int?,
    val bitDepth: Int?,
    val channelCount: Int?,
    val sizeBytes: Long?,
    val replayGain: ReplayGain?,
    val path: String?,
)

/** The tags the server read from the song's file, as the library keeps them. */
data class SongTags(
    val albumArtist: String? = null,
    val track: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val bpm: Int? = null,
)

/** What the library and, once it has answered, the server ([file]) say about this song. */
fun Song.details(file: SongFileInfo?) = SongDetails(
    tags = SongTags(
        albumArtist = displayAlbumArtist
            ?: albumArtists.joinToString { it.name }.takeIf { it.isNotBlank() },
        track = track,
        discNumber = discNumber,
        year = year,
        genre = genre,
        bpm = bpm,
    ),
    format = suffix?.uppercase(Locale.ROOT) ?: contentType,
    bitRateKbps = bitRate?.takeIf { it > 0 },
    samplingRateHz = file?.samplingRate,
    bitDepth = file?.bitDepth,
    channelCount = file?.channelCount,
    sizeBytes = sizeBytes?.takeIf { it > 0 },
    replayGain = replayGain,
    path = file?.path,
)
