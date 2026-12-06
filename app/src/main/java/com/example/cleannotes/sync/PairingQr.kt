package com.example.cleannotes.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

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
            val json = Json.parseToJsonElement(raw)
            require(json is JsonObject)
            // kotlinx.serialization can coerce unquoted primitives to strings.
            require((json["code"] as? JsonPrimitive)?.isString == true)
            require((json["v"] as? JsonPrimitive)?.isString == false)
            require((json["expires"] as? JsonPrimitive)?.isString == false)
            Json.decodeFromJsonElement<PairingQr>(json)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException(invalid)
        }
    require(pairing.type == "cleanmind-pair") { invalid }
    require(pairing.v == 1) { "Esta versión del QR de Clean Mind no es compatible." }
    require(pairing.code.matches(Regex("[0-9]{8}")) && pairing.urls.isNotEmpty()) { invalid }
    require(pairing.expires > now) { "El QR ha caducado. Genera otro en Clean Mind Web." }
    val urls =
        try {
            pairing.urls.map { SyncEngine.privateUrl(it) }.distinct()
        } catch (_: Exception) {
            throw IllegalArgumentException("El QR contiene una dirección de servidor no válida.")
        }
    return pairing.copy(urls = urls)
}
