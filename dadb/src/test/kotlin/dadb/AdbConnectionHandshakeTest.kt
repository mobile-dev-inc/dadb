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

import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class AdbConnectionHandshakeTest {

    @Test
    fun nonCnxnResponseThrowsConnectException() {
        // Device replies with an unexpected OKAY instead of CNXN.
        val device = Buffer()
        AdbWriter(device).writeOkay(0, 0)
        assertFailsWith<AdbConnectException> {
            AdbConnection.connect(device, Buffer(), null)
        }
    }

    @Test
    fun authRequiredWithoutKeyPairThrowsAuthException() {
        // Device demands auth; we have no key pair.
        val device = Buffer()
        AdbWriter(device).writeAuth(Constants.AUTH_TYPE_TOKEN, ByteArray(20))
        assertFailsWith<AdbAuthException> {
            AdbConnection.connect(device, Buffer(), null)
        }
    }

    @Test
    fun truncatedHandshakeThrowsConnectException() {
        // Empty device stream: the first readMessage hits EOF.
        assertFailsWith<AdbConnectException> {
            AdbConnection.connect(Buffer(), Buffer(), null)
        }
    }

    @Test
    fun cnxnWithoutFeaturesFieldConnectsWithNoFeatures() {
        // adbd on Android 6.0 and older sends no features field. This banner is what an
        // Android 4.4.4 (RK3188) device sends, with protocol 0x01000000 and a 4 KiB max payload.
        val device = Buffer()
        val banner = "device::ro.product.name=rk3188;ro.product.model=rk3188;ro.product.device=rk3188;\u0000".toByteArray()
        AdbWriter(device).write(Constants.CMD_CNXN, 0x01000000, 4096, banner, 0, banner.size)

        val connection = AdbConnection.connect(device, Buffer(), null)
        try {
            assertFalse(connection.supportsFeature("shell_v2"))
            assertFalse(connection.supportsFeature("cmd"))
        } finally {
            connection.close()
        }
    }

    @Test
    fun cnxnWithFeaturesFieldKeepsThem() {
        val device = Buffer()
        val banner = "device::ro.product.name=sdk_gphone_x86;features=stat_v2,cmd,shell_v2".toByteArray()
        AdbWriter(device).write(Constants.CMD_CNXN, 0x01000001, 1024 * 1024, banner, 0, banner.size)

        val connection = AdbConnection.connect(device, Buffer(), null)
        try {
            assertTrue(connection.supportsFeature("shell_v2"))
            assertTrue(connection.supportsFeature("cmd"))
            assertFalse(connection.supportsFeature("abb_exec"))
        } finally {
            connection.close()
        }
    }
}
