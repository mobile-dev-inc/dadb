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

import org.jetbrains.annotations.TestOnly
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.jvm.Throws


internal class DadbImpl @Throws(IllegalArgumentException::class) constructor(
        private val host: String,
        private val port: Int,
        private val keyPair: AdbKeyPair? = null,
        private val connectTimeout: Int = 0,
        private val socketTimeout: Int = 0,
        private val keepAlive: Boolean = false,
        // Internal-only: tests inject a short write timeout. Not exposed on the public Dadb.create API.
        private val writeTimeoutMillis: Long = AdbConnection.WRITE_TIMEOUT_MILLIS,
        // Client features declared to adbd in the CNXN handshake (e.g. delayed_ack).
        private val clientFeatures: Set<String> = emptySet(),
        // Maximum payload declared in the CNXN handshake (a conservative value may be used for USB).
        private val connectMaxData: Int = Constants.CONNECT_MAXDATA,
) : Dadb {

    init {

        if (port < 0) {
            throw IllegalArgumentException("port must be >= 0")
        }

        if (connectTimeout < 0) {
            throw IllegalArgumentException("connectTimeout must be >= 0")
        }

        if (socketTimeout < 0) {
            throw IllegalArgumentException("socketTimeout must be >= 0")
        }

        if (writeTimeoutMillis < 0) {
            throw IllegalArgumentException("writeTimeoutMillis must be >= 0")
        }

    }


    private var connection: Pair<AdbConnection, Socket>? = null

    override fun open(destination: String) = connection().open(destination)

    override fun supportsFeature(feature: String): Boolean {
        return connection().supportsFeature(feature)
    }

    override fun close() {
        connection?.first?.close()
    }
    override fun toString() = "$host:$port"

    @TestOnly
    fun closeConnection() {
        connection?.second?.close()
    }

    @Synchronized
    private fun connection(): AdbConnection {
        var connection = connection
        if (connection == null || connection.second.isClosed) {
            connection = newConnection()
            this.connection = connection
        }
        return connection.first
    }

    private fun newConnection(): Pair<AdbConnection, Socket> {
        val socketAddress = InetSocketAddress(host, port)
        val socket = Socket()
        socket.soTimeout = socketTimeout
        try {
            socket.connect(socketAddress, connectTimeout)
        } catch (e: IOException) {
            // A failed TCP connect (refused / unreachable / connect timeout) means nothing was
            // established. Surface it as a typed AdbException, not a raw java.net exception.
            throw AdbConnectException("Failed to connect to $host:$port", e)
        }
        if (keepAlive) {
            socket.keepAlive = true
        }
        val adbConnection = AdbConnection.connect(socket, keyPair, writeTimeoutMillis, clientFeatures, connectMaxData)
        return adbConnection to socket
    }
}
