package com.quantumff.segue.core.playback.service

import android.content.Context
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.quantumff.segue.core.common.ApplicationScope
import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.download.DownloadRepository
import com.quantumff.segue.core.data.download.OfflineModeRepository
import com.quantumff.segue.core.data.download.downloadedWhileOffline
import com.quantumff.segue.core.data.image.KeptCovers
import com.quantumff.segue.core.data.repository.AlbumShuffleRepository
import com.quantumff.segue.core.data.repository.LibraryRepository
import com.quantumff.segue.core.data.repository.MediaBrowseRepository
import com.quantumff.segue.core.data.repository.QueueSnapshotRepository
import com.quantumff.segue.core.data.repository.ScrobbleRepository
import com.quantumff.segue.core.data.repository.SearchRepository
import com.quantumff.segue.core.data.repository.StarRatingRepository
import com.quantumff.segue.core.data.repository.UserPreferencesRepository
import com.quantumff.segue.core.data.session.ServerCallFactory
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.model.DownloadedLibrary
import com.quantumff.segue.core.playback.album.AlbumPlays
import com.quantumff.segue.core.playback.browse.SessionLibrary
import com.quantumff.segue.core.playback.cache.AdjustableLruCacheEvictor
import com.quantumff.segue.core.playback.cache.NetworkMonitor
import com.quantumff.segue.core.playback.cache.NextTrackPrefetcher
import com.quantumff.segue.core.playback.cache.SegueUriResolver
import com.quantumff.segue.core.playback.cache.StreamRequest
import com.quantumff.segue.core.playback.cache.playbackDataSourceFactory
import com.quantumff.segue.core.playback.media.ARTWORK_SIZE
import com.quantumff.segue.core.playback.nowplaying.NowPlayingPublisher
import com.quantumff.segue.core.playback.replaygain.ReplayGainProcessor
import com.quantumff.segue.core.playback.scrobble.Scrobbler
import com.quantumff.segue.core.playback.sync.QueueSyncEngine
import com.quantumff.segue.core.playback.sync.SavedQueueLoader
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Everything the playback service needs, constructor-injected in one piece. The service gets the
 * modules it runs from the `create` functions, which supply their repositories, so it does not
 * handle the repositories itself.
 */
@Suppress("LongParameterList")
class PlaybackComponents @Inject constructor(
    val queueSync: QueueSyncEngine,
    val bridge: PlaybackServiceBridge,
    private val scrobbles: ScrobbleRepository,
    private val starRatings: StarRatingRepository,
    private val snackbars: Snackbars,
    private val library: LibraryRepository,
    private val snapshots: QueueSnapshotRepository,
    val preferences: UserPreferencesRepository,
    val cacheEvictor: AdjustableLruCacheEvictor,
    /** Android Auto browsing and search. */
    private val mediaBrowse: MediaBrowseRepository,
    private val albumShuffle: AlbumShuffleRepository,
    private val search: SearchRepository,
    private val offlineMode: OfflineModeRepository,
    private val downloads: DownloadRepository,
    /** Widgets. */
    val nowPlaying: NowPlayingPublisher,
    private val cacheDataSourceFactory: CacheDataSource.Factory,
    private val resolver: SegueUriResolver,
    private val network: NetworkMonitor,
    private val serverCalls: ServerCallFactory,
    private val keptCovers: KeptCovers,
    @ApplicationScope private val appScope: CoroutineScope,
    @Dispatcher(SegueDispatchers.Main) val mainDispatcher: CoroutineDispatcher,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    val networkType get() = network.networkType

    /** What the player last asked for when it opened [songId], or null if it has not. */
    internal fun streamRequest(songId: String): StreamRequest? = resolver.requests[songId]

    /**
     * Play pressed while no screen of the app is showing, online: queue sync checks the server for
     * a newer queue first. In the app the check ran when it came to the foreground. Offline the check is
     * put off until the next upload, so that one does not replace a newer queue unseen.
     */
    fun shouldSyncBeforePlay(): Boolean {
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return false
        if (!offlineMode.isOffline.value) return true
        queueSync.putOffCheck()
        return false
    }

    /** What is downloaded, while offline; null online. Everything the service queues is narrowed to it. */
    private suspend fun downloadedWhileOffline(): DownloadedLibrary? =
        offlineMode.downloadedWhileOffline(downloads).first()

    /** The IDs of the downloaded songs, while offline; null online. For moving past a song that fails. */
    val downloadedSongsWhileOffline: Flow<Set<String>?>
        get() = offlineMode.downloadedWhileOffline(downloads).map { it?.songIds }.distinctUntilChanged()

    /**
     * ExoPlayer for music: audio focus, pause on headphone unplug, a CPU wake lock while playing
     * (the service adds a Wi-Fi lock only while loading, see [LoadingWifiLock]), and media loaded
     * from `segue://` URIs through the stream cache. Gapless needs nothing extra: ExoPlayer
     * reads encoder delay and padding from the files.
     *
     * The load control buffers up to ten minutes (or its byte budget) and refills only below 30
     * seconds, so the current track arrives in a few long bursts rather than a steady trickle.
     * Dynamic scheduling lets the playback thread sleep between renders, which pays off most with
     * offload.
     *
     * [replayGain] runs in the audio sink for ReplayGain boost; it is skipped while offloaded.
     * [batches] gives the sink its output.
     */
    // Dynamic scheduling lets the playback thread sleep between renders (battery).
    @OptIn(ExperimentalApi::class)
    fun createExoPlayer(context: Context, replayGain: ReplayGainProcessor, batches: ScreenOffBatches): ExoPlayer {
        val dataSourceFactory = playbackDataSourceFactory(context, cacheDataSourceFactory, resolver)
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(replayGain))
                .setAudioOutputProvider(batches.outputProvider(context))
                .build()
        }
        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, START_BUFFER_MS, REBUFFER_MS)
                    .build(),
            )
            .experimentalSetDynamicSchedulingEnabled(true)
            .build()
    }

    /** Loads `segue://cover` artwork for the notification and lock screen. */
    fun createBitmapLoader(context: Context): BitmapLoader {
        val fromServer = ResolvingDataSource.Factory(OkHttpDataSource.Factory(serverCalls), resolver)
        return RetryingBitmapLoader(
            DataSourceBitmapLoader.Builder(context)
                .setDataSourceFactory { KeptCoverDataSource(fromServer.createDataSource(), keptCovers, offlineMode) }
                // A kept cover is larger than what is asked of the server.
                .setMaximumOutputDimension(ARTWORK_SIZE)
                .build(),
        )
    }

    fun createQueueEditor(player: SeguePlayer) = QueueEditor(player, offline = ::downloadedWhileOffline)

    fun createAlbumPlays(editor: QueueEditor) = AlbumPlays(editor, albumShuffle, offline = ::downloadedWhileOffline)

    fun createSavedQueueLoader(player: SeguePlayer, editor: QueueEditor) =
        SavedQueueLoader(player, queueSync, snapshots, library, editor)

    /** [scope] is the player's; the server call runs in the app's, so it outlives the service. */
    fun createFavoriteToggle(player: SeguePlayer, editor: QueueEditor, scope: CoroutineScope, onChanged: () -> Unit) =
        FavoriteToggle(player, editor, starRatings, snackbars, callScope = appScope, playerScope = scope, onChanged)

    internal fun createSavedRepeatMode(player: Player) = SavedRepeatMode(player, preferences, appScope)

    /** [scope] is the player's; submissions run in the app's, so they outlive the service. */
    fun createScrobbler(player: SeguePlayer, scope: CoroutineScope) = Scrobbler(player, scrobbles, scope, appScope)

    fun createSessionLibrary(context: Context, scope: CoroutineScope) =
        SessionLibrary(context, scope, mediaBrowse, search)

    fun createPrefetcher(scope: CoroutineScope) =
        NextTrackPrefetcher(scope, ioDispatcher, cacheDataSourceFactory, resolver, network)

    /** Keeps the CPU awake for a timed sleep timer. */
    fun createSleepWakeLock(context: Context): PowerManager.WakeLock =
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "segue:sleep-timer")
            .apply { setReferenceCounted(false) }

    private companion object {
        const val MIN_BUFFER_MS = 30_000
        const val MAX_BUFFER_MS = 10 * 60_000
        const val START_BUFFER_MS = 2_500
        const val REBUFFER_MS = 5_000
    }
}
