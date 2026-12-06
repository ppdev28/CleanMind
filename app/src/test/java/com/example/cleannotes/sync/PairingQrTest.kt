package com.example.cleannotes.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingQrTest {
    private val now = 1_800_000_000_000L
    private val first = "http://100.84.0.10:5174"
    private val second = "http://192.168.1.10:8088/"
    private val payload =
        """{"type":"cleanmind-pair","v":1,"urls":["$first","$second"],"code":"00123456","expires":1800000300000}"""

    @Test
    fun readsBothAddressesInOrderAndKeepsLeadingZeroes() {
        val pairing = decodePairingQr(payload, now)
        assertEquals(listOf(first, second.removeSuffix("/")), pairing.urls)
        assertEquals("00123456", pairing.code)
    }

    @Test
    fun rejectsExpiredCodes() {
        assertTrue(reject(payload.replace("1800000300000", now.toString())).contains("caducado"))
    }

    @Test
    fun rejectsUnknownVersions() {
        assertTrue(reject(payload.replace("\"v\":1", "\"v\":2")).contains("no es compatible"))
    }

    @Test
    fun rejectsInvalidOrPublicUrlsEvenWithAnotherValidAddress() {
        for (url in listOf(
            "ftp://192.168.1.2", "http://user:pass@192.168.1.2", "http://192.168.1.2/api",
            "http://192.168.1.2/?a=1", "http://192.168.1.2/#fragment", "http://192.168.1.2//",
            "http://192.168.1.2:65536", "http://192.168.1.2:", "https://8.8.8.8/",
        )) {
            assertTrue(url, reject(payload.replace(first, url)).contains("dirección"))
        }
        reject(payload.replace("[\"$first\",\"$second\"]", "[]"))
    }

    @Test
    fun rejectsOtherQrTypesAndNonAsciiOrNumericCodes() {
        for (raw in listOf(
            payload.replace("cleanmind-pair", "another-app"),
            payload.replace("00123456", "1234567"),
            payload.replace("00123456", "００１２３４５６"),
            payload.replace("\"00123456\"", "12345678"),
            "https://example.com/",
        )) reject(raw)
    }

    private fun reject(raw: String) =
        assertThrows(IllegalArgumentException::class.java) { decodePairingQr(raw, now) }.message.orEmpty()
}
