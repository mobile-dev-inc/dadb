/*
 * Copyright (c) 2021 mobile.dev inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package dadb

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class DadbListScanTest {

    @Test
    fun silentListenerInScanRangeDoesNotBlockList() {
        // A service that accepts the connection but never writes anything, like the one in #111.
        val server = ServerSocket()
        server.reuseAddress = true
        var port = 5555
        while (port <= 5683) {
            try {
                server.bind(java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
                break
            } catch (e: Exception) {
                port++
            }
        }
        assertTrue(server.isBound, "no free port in the emulator scan range")
        val accepted = java.util.concurrent.CountDownLatch(1)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val acceptor = thread(isDaemon = true) {
            try {
                server.accept().use {
                    accepted.countDown()
                    while (!stop.get()) Thread.sleep(20)
                }
            } catch (ignore: Exception) {
            }
        }

        val start = System.nanoTime()
        val dadbs = try {
            Dadb.list("localhost", keyPair = null)
        } finally {
            stop.set(true)
            server.close()
            acceptor.join(1000)
        }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        assertFalse(dadbs.any { it.toString() == "localhost:$port" }, "silent port reported as a device")
        assertTrue(elapsedMs < 10_000, "Dadb.list() took ${elapsedMs}ms with a silent listener on port $port")
    }
}
