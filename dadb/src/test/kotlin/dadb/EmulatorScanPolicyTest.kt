package dadb

import com.google.common.truth.Truth.assertThat
import kotlin.test.Test

internal class EmulatorScanPolicyTest {

    @Test
    fun defaultServerStillScans() {
        assertThat(Dadb.shouldScanForEmulators("localhost", 5037)).isTrue()
    }

    @Test
    fun customLocalServerSkipsTheScan() {
        assertThat(Dadb.shouldScanForEmulators("localhost", 5039)).isFalse()
    }

    @Test
    fun loopbackSpellingsAreTreatedAsLocal() {
        assertThat(Dadb.shouldScanForEmulators("127.0.0.1", 5039)).isFalse()
        assertThat(Dadb.shouldScanForEmulators("::1", 5039)).isFalse()
    }

    @Test
    fun remoteHostsStillScanRegardlessOfTheConfiguredPort() {
        assertThat(Dadb.shouldScanForEmulators("10.0.0.5", 5039)).isTrue()
        assertThat(Dadb.shouldScanForEmulators("10.0.0.5", 5037)).isTrue()
    }
}
