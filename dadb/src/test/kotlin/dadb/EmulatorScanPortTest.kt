package dadb

import com.google.common.truth.Truth.assertThat
import kotlin.test.Test

internal class EmulatorScanPortTest {

    @Test
    fun unsetKeepsDefaultBound() {
        assertThat(Dadb.resolveMaxEmulatorPort(null)).isEqualTo(5683)
    }

    @Test
    fun emptyKeepsDefaultBound() {
        assertThat(Dadb.resolveMaxEmulatorPort("")).isEqualTo(5683)
        assertThat(Dadb.resolveMaxEmulatorPort("   ")).isEqualTo(5683)
    }

    @Test
    fun boundIsParsed() {
        assertThat(Dadb.resolveMaxEmulatorPort("5565")).isEqualTo(5565)
    }

    @Test
    fun surroundingWhitespaceIsIgnored() {
        assertThat(Dadb.resolveMaxEmulatorPort(" 5565 ")).isEqualTo(5565)
        assertThat(Dadb.resolveMaxEmulatorPort("\t5565\n")).isEqualTo(5565)
    }

    @Test
    fun invalidValuesAreIgnoredRatherThanRejected() {
        assertThat(Dadb.resolveMaxEmulatorPort("not-a-port")).isEqualTo(5683)
        assertThat(Dadb.resolveMaxEmulatorPort("5565abc")).isEqualTo(5683)
        assertThat(Dadb.resolveMaxEmulatorPort("-1")).isEqualTo(5683)
        assertThat(Dadb.resolveMaxEmulatorPort("65536")).isEqualTo(5683)
    }

    @Test
    fun boundaryValuesAreAccepted() {
        assertThat(Dadb.resolveMaxEmulatorPort("0")).isEqualTo(0)
        assertThat(Dadb.resolveMaxEmulatorPort("65535")).isEqualTo(65535)
    }

    @Test
    fun boundBelowFirstEmulatorPortYieldsAnEmptyScan() {
        listOf("0", "1", "5554").forEach { raw ->
            val range = 5555..Dadb.resolveMaxEmulatorPort(raw)
            assertThat(range.isEmpty()).isTrue()
        }
    }

    @Test
    fun boundNarrowsTheScanRange() {
        val range = 5555..Dadb.resolveMaxEmulatorPort("5565")
        assertThat(range.toList()).hasSize(11)
        assertThat(range.last).isEqualTo(5565)
    }
}
