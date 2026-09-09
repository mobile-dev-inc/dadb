package dadb.adbserver

import com.google.common.truth.Truth.assertThat
import kotlin.test.Test
import kotlin.test.assertFailsWith

internal class AdbServerPortTest {

    @Test
    fun unsetFallsBackToStandardPort() {
        assertThat(AdbServer.resolveAdbServerPort(null)).isEqualTo(5037)
    }

    @Test
    fun emptyFallsBackToStandardPort() {
        assertThat(AdbServer.resolveAdbServerPort("")).isEqualTo(5037)
    }

    @Test
    fun blankFallsBackToStandardPort() {
        assertThat(AdbServer.resolveAdbServerPort("   ")).isEqualTo(5037)
    }

    @Test
    fun portIsParsed() {
        assertThat(AdbServer.resolveAdbServerPort("5039")).isEqualTo(5039)
    }

    @Test
    fun surroundingWhitespaceIsIgnored() {
        assertThat(AdbServer.resolveAdbServerPort(" 5039 ")).isEqualTo(5039)
        assertThat(AdbServer.resolveAdbServerPort("\t5039\n")).isEqualTo(5039)
    }

    @Test
    fun boundaryPortsAreAccepted() {
        assertThat(AdbServer.resolveAdbServerPort("1")).isEqualTo(1)
        assertThat(AdbServer.resolveAdbServerPort("65535")).isEqualTo(65535)
    }

    @Test
    fun nonNumericIsRejected() {
        assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort("not-a-port") }
        assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort("5039abc") }
    }

    @Test
    fun outOfRangeIsRejected() {
        assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort("0") }
        assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort("-1") }
        assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort("65536") }
        assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort("99999") }
    }

    @Test
    fun rejectionMessageIncludesTheRawValue() {
        val error = assertFailsWith<IllegalArgumentException> { AdbServer.resolveAdbServerPort(" 99999 ") }
        assertThat(error).hasMessageThat().contains("ANDROID_ADB_SERVER_PORT")
        assertThat(error).hasMessageThat().contains(" 99999 ")
    }
}
