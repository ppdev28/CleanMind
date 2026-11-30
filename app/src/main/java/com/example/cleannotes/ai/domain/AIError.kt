package com.example.cleannotes.ai.domain

/**
 * Every failure the user can see. Messages are fixed texts: server responses are never echoed, as
 * they may repeat note content.
 */
enum class AIErrorKind(val message: String, val needsSettings: Boolean = false) {
	DISABLED("La IA está desactivada. Actívala en Ajustes.", true),
	NOT_CONFIGURED("Añade tu clave de API de Gemini en Ajustes.", true),
	INVALID_MODEL("El modelo elegido no es válido. Elige un modelo Flash en Ajustes.", true),
	PERMISSION_REQUIRED(
		"Esta petición necesita acceso a tus notas o tareas. Revisa los permisos en Ajustes.",
		true,
	),
	AUTHENTICATION("Gemini ha rechazado la clave de API. Revísala en Ajustes.", true),
	ACCESS_DENIED(
		"Tu clave, proyecto o región no permiten esta petición. Revisa tu cuenta de Google AI Studio.",
		true,
	),
	MODEL_UNAVAILABLE("Este modelo no está disponible. Elige otro en Ajustes.", true),
	RATE_LIMIT("Gemini ha recibido demasiadas peticiones. Espera un momento y reintenta."),
	QUOTA_EXHAUSTED(
		"Has agotado la cuota diaria de Gemini. El resto de Clean Mind sigue funcionando."
	),
	LOCAL_MINUTE_LIMIT("Has llegado a tu límite de peticiones por minuto. Espera un momento.", true),
	LOCAL_DAY_LIMIT("Has llegado a tu límite diario de peticiones. Puedes cambiarlo en Ajustes.", true),
	TOKEN_BUDGET("Has llegado a tu límite diario de tokens. Puedes cambiarlo en Ajustes.", true),
	NETWORK("Sin conexión con Gemini. Tus notas siguen disponibles."),
	TIMEOUT("Gemini ha tardado demasiado. Vuelve a intentarlo."),
	SERVER("Gemini no está disponible ahora. Inténtalo más tarde."),
	BAD_REQUEST("Gemini no pudo procesar la petición. Prueba con un texto distinto o más corto."),
	BLOCKED("Gemini ha bloqueado esta respuesta por sus políticas de contenido."),
	TRUNCATED("La respuesta superó el límite de salida. Pide algo más breve o amplía el límite."),
	INCOMPLETE("La respuesta llegó incompleta. Vuelve a intentarlo."),
	INVALID_OUTPUT("La respuesta no tenía un formato válido. Vuelve a intentarlo."),
	EMPTY_INPUT("Escribe qué necesitas."),
	INPUT_TOO_LONG("El texto es demasiado largo. Admite hasta 6.000 caracteres."),
	CONTENT_TOO_LONG(
		"El contenido es demasiado largo para la IA. Elige un bloque o un fragmento más corto."
	),
	STORAGE("No se pudo leer o guardar la configuración segura de la IA.", true),
}

class AIException(
	val kind: AIErrorKind,
	val retryable: Boolean = false,
	val retryAfterMillis: Long? = null,
	/** Tokens already spent by the failed request, so they are still counted. */
	val usage: AIUsage? = null,
) : Exception(kind.message)
