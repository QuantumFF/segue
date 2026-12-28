package com.quantumff.segue.core.data.util

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Response

/** Runs the call, dropping its connection at once when the coroutine is cancelled. */
internal suspend fun <T> Call.executeCancellably(block: suspend (Response) -> T): T = coroutineScope {
    val done = AtomicBoolean(false)
    val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (!done.get()) cancel()
        }
    }
    try {
        execute().use { block(it) }
    } finally {
        done.set(true)
        canceller.cancel()
    }
}
