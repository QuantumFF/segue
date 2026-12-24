package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Menu orders from DESIGN.md §5.7. */
class MediaActionsTest {
    @Test
    fun `a playlist you do not own offers the queue, Add to playlist and Download, but not Rename or Delete`() {
        assertThat(MediaActions.playlist(editable = false)).containsExactly(
            MediaAction.Play,
            MediaAction.Shuffle,
            MediaAction.ShuffleAlbums,
            MediaAction.PlayNext,
            MediaAction.AddToQueue,
            MediaAction.AddToPlaylist,
            MediaAction.Download,
        ).inOrder()
    }

    @Test
    fun `an owned playlist adds Rename and Delete`() {
        assertThat(MediaActions.playlist(editable = true, isDownloaded = true)).containsExactly(
            MediaAction.Play,
            MediaAction.Shuffle,
            MediaAction.ShuffleAlbums,
            MediaAction.PlayNext,
            MediaAction.AddToQueue,
            MediaAction.AddToPlaylist,
            MediaAction.RemoveDownload,
            MediaAction.Rename,
            MediaAction.Delete,
        ).inOrder()
    }
}
