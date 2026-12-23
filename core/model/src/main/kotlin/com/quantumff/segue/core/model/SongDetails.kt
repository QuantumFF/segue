package com.quantumff.segue.core.model

import java.util.Locale

/** A song's file, for its details sheet (a song menu's Info). Missing values are null and their rows are left out. */
data class SongDetails(
    val format: String?,
    val bitRateKbps: Int?,
    val samplingRateHz: Int?,
    val bitDepth: Int?,
    val channelCount: Int?,
    val sizeBytes: Long?,
    val replayGain: ReplayGain?,
    val path: String?,
)

/** What the library and, once it has answered, the server ([file]) say about this song's file. */
fun Song.details(file: SongFileInfo?) = SongDetails(
    format = suffix?.uppercase(Locale.ROOT) ?: contentType,
    bitRateKbps = bitRate?.takeIf { it > 0 },
    samplingRateHz = file?.samplingRate,
    bitDepth = file?.bitDepth,
    channelCount = file?.channelCount,
    sizeBytes = sizeBytes?.takeIf { it > 0 },
    replayGain = replayGain,
    path = file?.path,
)
