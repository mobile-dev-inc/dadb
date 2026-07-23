package dadb.adbserver

import com.google.common.truth.Truth.assertThat
import java.io.IOException
import kotlin.test.Test

internal class AdbServerDeviceListTest {

    @Test
    fun mixedStatesOnlyConnectOnlineDevices() {
        val output = """
            healthy-serial	device
            unauthorized-serial	unauthorized
            offline-serial	offline
        """.trimIndent()

        val devices = AdbServer.connectOnlineDevices(output) { it }

        assertThat(devices).containsExactly("healthy-serial")
    }

    @Test
    fun oneConnectionFailureDoesNotHideOtherOnlineDevices() {
        val output = """
            healthy-1	device
            raced-offline	device
            healthy-2	device
        """.trimIndent()

        val devices = AdbServer.connectOnlineDevices(output) { serial ->
            if (serial == "raced-offline") {
                throw IOException("transport changed")
            }
            serial
        }

        assertThat(devices).containsExactly("healthy-1", "healthy-2").inOrder()
    }
}
