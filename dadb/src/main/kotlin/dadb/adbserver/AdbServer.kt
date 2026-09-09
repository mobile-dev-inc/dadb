package dadb.adbserver

import dadb.AdbConnection
import dadb.AdbStream
import dadb.Dadb
import okio.buffer
import okio.sink
import okio.source
import java.io.*
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets


object AdbServer {

    /**
     * The adb server port used when ANDROID_ADB_SERVER_PORT is not set.
     */
    const val STANDARD_ADB_SERVER_PORT = 5037

    /**
     * Default adb server port, honouring ANDROID_ADB_SERVER_PORT like the adb CLI does.
     *
     * Throws [IllegalArgumentException] if the variable holds something that is not a valid port,
     * rather than silently falling back to [STANDARD_ADB_SERVER_PORT].
     */
    @JvmStatic
    val DEFAULT_ADB_SERVER_PORT: Int
        get() = resolveAdbServerPort(System.getenv("ANDROID_ADB_SERVER_PORT"))

    internal fun resolveAdbServerPort(raw: String?): Int {
        val trimmed = raw?.trim()
        if (trimmed.isNullOrEmpty()) return STANDARD_ADB_SERVER_PORT
        val port = trimmed.toIntOrNull()
        require(port != null && port in 1..65535) {
            "ANDROID_ADB_SERVER_PORT must be a port in 1..65535: got \"$raw\""
        }
        return port
    }

    /**
     * Experimental API
     *
     * Possible deviceQuery values:
     *
     * host:transport:<serial-number>
     *     Ask to switch the connection to the device/emulator identified by
     *     <serial-number>. After the OKAY response, every client request will
     *     be sent directly to the adbd daemon running on the device.
     *     (Used to implement the -s option)
     *
     * host:transport-usb
     *     Ask to switch the connection to one device connected through USB
     *     to the host machine. This will fail if there are more than one such
     *     devices. (Used to implement the -d convenience option)
     *
     * host:transport-local
     *     Ask to switch the connection to one emulator connected through TCP.
     *     This will fail if there is more than one such emulator instance
     *     running. (Used to implement the -e convenience option)
     *
     * host:transport-any
     *     Another host:transport variant. Ask to switch the connection to
     *     either the device or emulator connect to/running on the host.
     *     Will fail if there is more than one such device/emulator available.
     *     (Used when neither -s, -d or -e are provided)
     */
    @JvmStatic
    @JvmOverloads
    fun createDadb(
        adbServerHost: String = "localhost",
        adbServerPort: Int = DEFAULT_ADB_SERVER_PORT,
        deviceQuery: String = "host:transport-any",
        connectTimeout: Int = 0,
        socketTimeout: Int = 0
    ): Dadb {
        val name = deviceQuery
            .removePrefix("host:") // Use the device query without the host: prefix
            .removePrefix("transport:") // If it's a serial-number, just show that
        return AdbServerDadb(adbServerHost, adbServerPort, deviceQuery, name, connectTimeout, socketTimeout)
    }

    /**
     * Returns a list of serial numbers of connected devices.
     */
    @JvmStatic
    @JvmOverloads
    fun listDadbs(
        adbServerHost: String = "localhost",
        adbServerPort: Int = DEFAULT_ADB_SERVER_PORT,
    ): List<Dadb> {
        if (!AdbBinary.tryStartServer(adbServerHost, adbServerPort)) {
            return emptyList()
        }
        val output = Socket(adbServerHost, adbServerPort).use { socket ->
            send(socket, "host:devices")
            readString(DataInputStream(socket.getInputStream()))
        }
        return output.lines()
            .filter { it.isNotBlank() }
            .mapNotNull {
                val parts = it.split("\t")
                if (parts.size != 2) {
                    null
                } else {
                    parts[0]
                }
            }
            .map { createDadb(adbServerHost, adbServerPort, "host:transport:${it}") }
    }

    internal fun readString(inputStream: DataInputStream): String {
        val encodedLength = readString(inputStream, 4)
        val length = encodedLength.toInt(16)
        return readString(inputStream, length)
    }

    internal fun send(socket: Socket, command: String) {
        val inputStream = DataInputStream(socket.getInputStream())
        val outputStream = DataOutputStream(socket.getOutputStream())

        writeString(outputStream, command)

        val response = readString(inputStream, 4)
        if (response != "OKAY") {
            val error = readString(inputStream)
            throw IOException("Command failed ($command): $error")
        }
    }

    private fun writeString(outputStream: DataOutputStream, string: String) {
        OutputStreamWriter(outputStream, StandardCharsets.UTF_8).apply {
            write(String.format("%04x", string.toByteArray().size))
            write(string)
            flush()
        }
    }

    private fun readString(inputStream: DataInputStream, length: Int): String {
        val responseBuffer = ByteArray(length)
        inputStream.readFully(responseBuffer)
        return String(responseBuffer, StandardCharsets.UTF_8)
    }
}

private class AdbServerDadb constructor(
    private val host: String,
    private val port: Int,
    private val deviceQuery: String,
    private val name: String,
    private val connectTimeout: Int = 0,
    private val socketTimeout: Int = 0,
) : Dadb {

    private val supportedFeatures: Set<String>

    init {
        supportedFeatures = open("host:features").use {
            val features = AdbServer.readString(DataInputStream(it.source.inputStream()))
            features.split(",").toSet()
        }
    }

    override fun open(destination: String): AdbStream {
        AdbBinary.ensureServerRunning(host, port)

        val socketAddress = InetSocketAddress(host, port)
        val socket = Socket()
        socket.soTimeout = socketTimeout
        socket.connect(socketAddress, connectTimeout)

        AdbServer.send(socket, deviceQuery)
        AdbServer.send(socket, destination)
        return object : AdbStream {

            override val source = socket.source().buffer()

            override val sink = socket.sink().buffer()

            override fun close() = socket.close()
        }
    }

    override fun supportsFeature(feature: String): Boolean {
        return feature in supportedFeatures
    }

    override fun close() {}

    override fun toString(): String {
        return name
    }
}
