package com.swiftbrowser.download

import android.os.Handler
import android.os.HandlerThread
import com.swiftbrowser.engine.Engine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resumeWithException

/**
 * 3.0: waiting for the engine's answer to a request (GeckoWebExecutor) in a way a stop can cut
 * short. GeckoResult.poll() waits through interrupts, so Pause or Cancel used to wait up to 45
 * seconds for a download's request to come back (and a new run of the download started meanwhile).
 * The engine can't take a request back, so the answer to one let go of is closed the moment it
 * comes, which ends its transfer.
 */
object GeckoFetch {
    /** Where the engine's answers are handed over (each callback only passes one on). */
    private val callbacks by lazy { Handler(HandlerThread("gecko-fetch").apply { start() }.looper) }

    /** For downloads (coroutines): suspends until the answer; a cancel lets the request go. */
    suspend fun fetch(request: WebRequest, flags: Int, timeoutMs: Long): WebResponse =
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<WebResponse> { cont ->
                val waiting = AtomicReference<WebResponse?>()
                val gone = AtomicBoolean(false)
                cont.invokeOnCancellation {
                    gone.set(true)
                    waiting.getAndSet(null)?.let { close(it) }
                }
                start(request, flags, { r ->
                    if (r == null) {
                        cont.resumeWithException(IOException("No response"))
                        return@start
                    }
                    waiting.set(r)
                    if (gone.get()) waiting.getAndSet(null)?.let { close(it) } else cont.resume(r) { _, value, _ -> close(value) }
                }, { e -> cont.resumeWithException(asIo(e)) })
            }
        } ?: throw SocketTimeoutException("No answer from the site")


    /**
     * Asks the engine for [request]; [onAnswer] or [onError] runs on the callbacks thread. 3.0.1:
     * the request is made on that thread, which has a Looper. A GeckoResult made on a thread without
     * one (the player's loading threads, the downloads' coroutines) has nobody to hand its answer to:
     * with a listener added (withHandler did), the engine stopped the whole app when it answered
     * (AssertionError "Shouldn't have listeners with null dispatcher", a "JNI exception" crash).
     */
    private fun start(request: WebRequest, flags: Int, onAnswer: (WebResponse?) -> Unit, onError: (Throwable?) -> Unit) {
        callbacks.post {
            try {
                Engine.executor.fetch(request, flags).accept({ onAnswer(it) }, { onError(it) })
            } catch (e: Throwable) {
                onError(e)
            }
        }
    }

    private fun asIo(e: Throwable?): IOException = e as? IOException ?: IOException("Network error: ${e?.message ?: e?.javaClass?.simpleName ?: "unknown"}", e)

    /** Ends [r]'s transfer (the engine stops fetching its body). */
    fun close(r: WebResponse) {
        runCatching { r.body?.close() }
    }
}
