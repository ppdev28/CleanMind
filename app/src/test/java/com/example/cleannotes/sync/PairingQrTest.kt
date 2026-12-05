package com.example.cleannotes.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingQrTest {
    private val now = 1_800_000_000_000L
    private val payload =
        """{"type":"cleanmind-pair","v":1,"urls":["http://100.84.0.10:5174","http://192.168.1.10:8088/"],"code":"01234567","expires":1800000300000}"""

    @Test
    fun readsBothAddressesAndKeepsLeadingZeroes() {
        val pairing = decodePairingQr(payload, now)
        assertEquals(
            listOf("http://100.84.0.10:5174", "http://192.168.1.10:8088"),
            pairing.urls,
        )
        assertEquals("01234567", pairing.code)
    }

    @Test
    fun rejectsExpiredAndMalformedCodes() {
        for (invalid in listOf(
            payload.replace("1800000300000", now.toString()),
            payload.replace("01234567", "1234567"),
            payload.replace("\"v\":1", "\"v\":2"),
            payload.replace("cleanmind-pair", "another-app"),
            payload.replace("http://100.84.0.10:5174", "http://user:pass@100.84.0.10:5174"),
            payload.replace("http://100.84.0.10:5174", "http://100.84.0.10:5174/api"),
            "https://example.com/",
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                decodePairingQr(invalid, now)
            }
        }
    }
}
