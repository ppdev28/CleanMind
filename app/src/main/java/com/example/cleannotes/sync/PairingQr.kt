package com.example.cleannotes.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PairingQr(
    val type: String,
    val v: Int,
    val urls: List<String>,
    val code: String,
    val expires: Long,
)

internal fun decodePairingQr(raw: String, now: Long = System.currentTimeMillis()): PairingQr {
    val invalid = "El QR de vinculación de Clean Mind no es válido."
    require(raw.length <= 4096) { invalid }
    val pairing =
        try {
            Json.decodeFromString<PairingQr>(raw)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException(invalid)
        }
    require(
        pairing.type == "cleanmind-pair" &&
            pairing.v == 1 &&
            pairing.code.matches(Regex("[0-9]{8}")) &&
            pairing.urls.isNotEmpty(),
    ) { invalid }
    require(pairing.expires > now) { "El QR ha caducado. Genera otro en Clean Mind Web." }
    val urls =
        try {
            pairing.urls.map { SyncEngine.serverUri(it).toString() }.distinct()
        } catch (_: Exception) {
            throw IllegalArgumentException("El QR contiene una dirección de servidor no válida.")
        }
    return pairing.copy(urls = urls)
}
