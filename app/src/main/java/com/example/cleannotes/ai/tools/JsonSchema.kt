package com.example.cleannotes.ai.tools

import kotlinx.serialization.json.*

/**
 * The small JSON Schema subset used for tool parameters and structured answers. The same schema is
 * sent to the model and used to validate what comes back, which is never trusted.
 */
object JsonSchema {
	fun obj(vararg properties: Pair<String, JsonObject>, required: List<String> = emptyList()) =
		buildJsonObject {
			put("type", "object")
			put("properties", JsonObject(properties.toMap()))
			put("required", JsonArray(required.map(::JsonPrimitive)))
			put("additionalProperties", false)
		}

	fun string(description: String, maxLength: Int = 200, options: List<String> = emptyList()) =
		buildJsonObject {
			put("type", "string")
			put("description", description)
			if (options.isEmpty()) put("maxLength", maxLength)
			else put("enum", JsonArray(options.map(::JsonPrimitive)))
		}

	fun integer(description: String, minimum: Int = 0, maximum: Int = Int.MAX_VALUE) =
		buildJsonObject {
			put("type", "integer")
			put("description", description)
			put("minimum", minimum)
			put("maximum", maximum)
		}

	fun boolean(description: String) = buildJsonObject {
		put("type", "boolean")
		put("description", description)
	}

	fun array(description: String, items: JsonObject, maxItems: Int) = buildJsonObject {
		put("type", "array")
		put("description", description)
		put("items", items)
		put("maxItems", maxItems)
	}

	/**
	 * Shortens strings over their limit. For structured answers, where there is no second turn to
	 * ask for a correction and a long sentence should not discard everything else.
	 */
	fun clip(schema: JsonObject, value: JsonElement): JsonElement {
		val limit = schema["maxLength"]?.jsonPrimitive?.int
		return when {
			value is JsonObject ->
				JsonObject(
					value.mapValues { (key, child) ->
						val childSchema = schema["properties"]?.jsonObject?.get(key)?.jsonObject
						if (childSchema == null) child else clip(childSchema, child)
					}
				)
			value is JsonArray && "items" in schema ->
				JsonArray(value.map { clip(schema.getValue("items").jsonObject, it) })
			limit != null && value is JsonPrimitive && value.isString ->
				JsonPrimitive(value.content.take(limit))
			else -> value
		}
	}

	/** Returns a description of the first violation, or null when [value] is valid. */
	fun validate(schema: JsonObject, value: JsonElement, path: String = "argumentos"): String? {
		val primitive = value as? JsonPrimitive
		return when (schema.getValue("type").jsonPrimitive.content) {
			"object" -> {
				val target = value as? JsonObject ?: return "$path debe ser un objeto"
				val properties = schema.getValue("properties").jsonObject
				target.keys
					.firstOrNull { it !in properties }
					?.let {
						return "$path.${it.take(40)} no está permitido"
					}
				schema
					.getValue("required")
					.jsonArray
					.map { it.jsonPrimitive.content }
					.firstOrNull { target[it] == null || target[it] is JsonNull }
					?.let {
						return "$path.$it es obligatorio"
					}
				target.entries
					.filter { it.value !is JsonNull }
					.firstNotNullOfOrNull {
						validate(properties.getValue(it.key).jsonObject, it.value, "$path.${it.key}")
					}
			}
			"array" -> {
				val target = value as? JsonArray ?: return "$path debe ser una lista"
				if (target.size > schema.getValue("maxItems").jsonPrimitive.int)
					return "$path tiene demasiados elementos"
				target.firstNotNullOfOrNull {
					validate(schema.getValue("items").jsonObject, it, "$path[]")
				}
			}
			"string" -> {
				if (primitive == null || !primitive.isString) return "$path debe ser texto"
				val options = schema["enum"]?.jsonArray?.map { it.jsonPrimitive.content }
				val limit = schema["maxLength"]?.jsonPrimitive?.int
				when {
					options != null && primitive.content !in options ->
						"$path no es un valor permitido"
					limit != null && primitive.content.length > limit ->
						"$path supera $limit caracteres"
					else -> null
				}
			}
			"integer" -> {
				val number =
					primitive?.takeUnless { it.isString }?.longOrNull
						?: return "$path debe ser un entero"
				if (
					number < schema.getValue("minimum").jsonPrimitive.long ||
						number > schema.getValue("maximum").jsonPrimitive.long
				)
					"$path está fuera de rango"
				else null
			}
			"boolean" ->
				if (primitive == null || primitive.isString || primitive.booleanOrNull == null)
					"$path debe ser verdadero o falso"
				else null
			else -> "$path usa un tipo no admitido"
		}
	}
}

/** Typed reads of arguments that already passed [JsonSchema.validate]. */
class ToolArgs(private val values: JsonObject) {
	private fun primitive(name: String) =
		(values[name] as? JsonPrimitive)?.takeUnless { it is JsonNull }

	/** Trimmed text, or null when absent or blank. */
	fun text(name: String) = primitive(name)?.content?.trim()?.takeIf { it.isNotEmpty() }

	fun has(name: String) = primitive(name) != null

	/** Trimmed text that may be empty, for fields that blank text clears. Null when absent. */
	fun raw(name: String) = primitive(name)?.content?.trim()

	fun int(name: String) = primitive(name)?.intOrNull

	fun flag(name: String) = primitive(name)?.booleanOrNull

	fun texts(name: String) =
		(values[name] as? JsonArray)
			.orEmpty()
			.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
			.filter { it.isNotEmpty() }

	/** Like [texts], but null when the list is absent, as an empty one may clear something. */
	fun textsOrNull(name: String) = if (values[name] is JsonArray) texts(name) else null

	fun objects(name: String) =
		(values[name] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map(::ToolArgs)
}
