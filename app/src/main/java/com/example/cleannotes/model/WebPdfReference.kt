package com.example.cleannotes.model

internal class WebPdfReference private constructor(val id: String, val page: Int?) {
	companion object {
		private const val ID = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}"
		private val embed = Regex("""cleanmind:document/($ID)(?:\?([^\s#]{0,512}))?""")
		private val hash = Regex("""#document-($ID)(?:/page/(\d{1,6}))?(?:/annotation/$ID)?""")

		fun parse(url: String): WebPdfReference? {
			embed.matchEntire(url)?.let { match ->
				val query = match.groupValues[2]
				val page = query.split('&').firstOrNull { it.substringBefore('=') == "page" }
					?.substringAfter('=', "")
				return WebPdfReference(match.groupValues[1], pageNumber(page))
			}
			return hash.matchEntire(url)?.let { match ->
				WebPdfReference(match.groupValues[1], pageNumber(match.groupValues[2]))
			}
		}

		private fun pageNumber(value: String?) = value?.toIntOrNull()?.takeIf { it in 1..100_000 }
	}
}
