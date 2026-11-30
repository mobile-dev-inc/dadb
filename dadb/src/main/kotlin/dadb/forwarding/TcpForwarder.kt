package dadb.forwarding

import dadb.Dadb
import dadb.log
import okio.BufferedSink
import okio.Source
import okio.buffer
import okio.sink
import okio.source
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

internal class TcpForwarder(
    private val dadb: Dadb,
    private val hostPort: Int,
    private val targetPort: Int,
) : AutoCloseable {

    private var state: State = State.STOPPED
    private var serverThread: Thread? = null
    private var server: ServerSocket? = null
    private var clientExecutor: ExecutorService? = null

    fun start() {
        check(state == State.STOPPED) { "Forwarder is already started at port $hostPort" }

        moveToState(State.STARTING)

        clientExecutor = Executors.newCachedThreadPool()
        serverThread = thread {
            try {
                handleForwarding()
            } catch (ignored: SocketException) {
                // Do nothing
            } catch (e: IOException) {
                log { "could not start TCP port forwarding: ${e.message}" }
            } finally {
                moveToState(State.STOPPED)
            }
        }

        waitFor(10, 5000) {
            state == State.STARTED
        }
    }

    private fun handleForwarding() {
        val serverRef = ServerSocket(hostPort)
        server = serverRef

        moveToState(State.STARTED)

        while (!Thread.interrupted()) {
            val client = serverRef.accept()

            // Read once into a local: close() nulls this field from another thread (there is a
            // window between shutdown() and the null write); a local avoids re-reading a changing value.
            val executor = clientExecutor
            if (executor == null) {
                // close() already took the executor: this connection has no owner thread, so close it
                runCatching { client.close() }
                return
            }
            try {
                executor.execute {
                    // The task must never throw: an exception escaping a clientExecutor thread is
                    // handled by the host process's global uncaught-exception handler (observed to
                    // kill the app). The common case is no listener on the target port; adbd answers
                    // A_CLSE ("refused to open stream: tcp:<port>") and closing the local connection
                    // is enough — the caller observes EOF and treats it as a link failure.
                    // Note: this class logs only when DADB_LOGGING=true (see Logging.kt).
                    try {
                        runForwarding(client)
                    } catch (e: Exception) {
                        log { "TCP forwarding failed for tcp:$targetPort: ${e.message}" }
                        runCatching { client.close() }
                    }
                }
            } catch (ignored: RejectedExecutionException) {
                // Race with close(): the executor is already shut down (the null check above cannot
                // cover this instant). Treat it like the null branch — close the connection. The
                // exception must not escape this thread: the server thread started by start() only
                // catches SocketException/IOException; anything else reaches the global handler.
                runCatching { client.close() }
                return
            }
        }
    }

    /** Forwarding task for a single inbound connection; exceptions are handled by the caller. */
    private fun runForwarding(client: Socket) {
        val adbStream = dadb.open("tcp:$targetPort")

        val readerThread = thread {
            // Likewise, the reader thread must not let exceptions escape (getInputStream throws
            // once the peer has closed the client).
            try {
                forward(
                    client.getInputStream().source(),
                    adbStream.sink
                )
            } catch (e: Exception) {
                log { "TCP forwarding reader failed for tcp:$targetPort: ${e.message}" }
            }
        }

        try {
            forward(
                adbStream.source,
                client.sink().buffer()
            )
        } finally {
            adbStream.close()
            client.close()

            readerThread.interrupt()
        }
    }

    override fun close() {
        if (state == State.STOPPED || state == State.STOPPING) {
            return
        }

        // Make sure that we are not stopping the server while it is in a transient state
        // to avoid surprises
        waitFor(10, 5000) {
            state == State.STARTED
        }

        moveToState(State.STOPPING)

        server?.close()
        server = null
        serverThread?.interrupt()
        serverThread = null
        clientExecutor?.shutdown()
        clientExecutor?.awaitTermination(5, TimeUnit.SECONDS)
        clientExecutor = null

        waitFor(10, 5000) {
            state == State.STOPPED
        }
    }

    private fun forward(source: Source, sink: BufferedSink) {
        try {
            while (!Thread.interrupted()) {
                try {
                    if (source.read(sink.buffer, 256) >= 0) {
                        sink.flush()
                    } else {
                        return
                    }
                } catch (ignored: IOException) {
                    // Do nothing
                }
            }
        } catch (ignored: InterruptedException) {
            // Do nothing
        } catch (ignored: InterruptedIOException) {
            // do nothing
        }
    }

    private fun moveToState(state: State) {
        this.state = state
    }

    private enum class State {
        STARTING,
        STARTED,
        STOPPING,
        STOPPED
    }

    private fun waitFor(intervalMs: Int, timeoutMs: Int, test: () -> Boolean) {
        val start = System.currentTimeMillis()
        var lastCheck = start
        while (!test()) {
            val now = System.currentTimeMillis()
            val timeSinceStart = now - start
            val timeSinceLastCheck = now - lastCheck
            if (timeoutMs in 0..timeSinceStart) {
                throw TimeoutException()
            }
            val sleepTime = intervalMs - timeSinceLastCheck
            if (sleepTime > 0) {
                Thread.sleep(sleepTime)
            }
            lastCheck = System.currentTimeMillis()
        }
    }

}
