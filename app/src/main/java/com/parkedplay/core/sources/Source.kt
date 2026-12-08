package com.parkedplay.core.sources

import java.net.URI

/** Something ParkedPlay can show on the car screen. */
sealed interface Source {
    val title: String

    /** Direct media stream/file over http(s): played by Media3/ExoPlayer. */
    data class MediaUrl(val url: String) : Source {
        override val title: String get() = url.substringAfterLast('/').substringBefore('?').ifBlank { url }
    }

    /** A web page (YouTube, other sites): rendered by a WebView on the car surface. */
    data class WebPage(val url: String) : Source {
        override val title: String get() = runCatching { URI(url).host }.getOrNull() ?: url
    }

    /** A local file picked via the system file picker (persisted content:// grant). */
    data class LocalFile(val uri: String, val name: String) : Source {
        override val title: String get() = name
    }

    /** Phone screen mirroring via MediaProjection (experimental). */
    data object Mirror : Source {
        override val title: String get() = "Phone screen (mirror)"
    }

    fun encode(): String = when (this) {
        is MediaUrl -> "media\t$url\t"
        is WebPage -> "web\t$url\t"
        is LocalFile -> "file\t$uri\t${name.replace('\t', ' ')}"
        Mirror -> "mirror\t\t"
    }

    companion object {
        private val MEDIA_EXTENSIONS = setOf("mp4", "m4v", "m3u8", "mpd", "webm", "mkv", "mov", "ts", "mp3", "m4a")
        private val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")

        /** Mirror is a live session, not something we can restore later, so it is never decoded. */
        fun decode(line: String): Source? {
            val parts = line.split('\t')
            if (parts.size != 3) return null
            val (type, value, name) = parts
            if (value.isBlank()) return null
            return when (type) {
                "media" -> MediaUrl(value)
                "web" -> WebPage(value)
                "file" -> LocalFile(value, name)
                else -> null
            }
        }

        /** Classifies a URL typed or pasted by the user. Only http(s) is accepted. */
        fun fromUserInput(raw: String): Source? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val withScheme = when {
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.contains("://") || trimmed.contains(':') && !trimmed.contains('.') -> return null
                trimmed.startsWith("javascript:", ignoreCase = true) -> return null
                else -> "https://$trimmed"
            }
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null

            youtubeUrl(uri, host)?.let { return WebPage(it) }

            val ext = (uri.path ?: "").substringAfterLast('/').substringAfterLast('.', "").lowercase()
            return if (ext in MEDIA_EXTENSIONS) MediaUrl(withScheme) else WebPage(withScheme)
        }

        private fun youtubeUrl(uri: URI, host: String): String? {
            if (host == "youtu.be") {
                val id = uri.path?.trim('/')?.takeIf { it.isNotEmpty() } ?: return "https://m.youtube.com/"
                return "https://m.youtube.com/watch?v=$id"
            }
            if (host !in YOUTUBE_HOSTS) return null
            val path = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            return "https://m.youtube.com$path$query"
        }
    }
}
