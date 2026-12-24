package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PinActionsTest {
    @Test
    fun `a failed pin offers retry and remove`() {
        assertThat(DownloadStatus.Failed.pinActions).containsExactly(PinAction.Retry, PinAction.Remove).inOrder()
    }

    @Test
    fun `a paused pin offers resume and remove`() {
        assertThat(DownloadStatus.Paused.pinActions).containsExactly(PinAction.Resume, PinAction.Remove).inOrder()
    }

    @Test
    fun `a downloaded pin offers only remove`() {
        assertThat(DownloadStatus.Downloaded.pinActions).containsExactly(PinAction.Remove)
    }
}
