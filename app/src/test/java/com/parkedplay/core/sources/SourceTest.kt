package com.parkedplay.core.sources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceTest {

    @Test
    fun `direct media urls go to ExoPlayer`() {
        for (url in listOf(
            "https://example.com/a.mp4",
            "https://example.com/live/master.m3u8?token=x",
            "http://example.com/manifest.mpd",
            "https://example.com/clip.WEBM",
            "https://example.com/movie.mkv#t=10",
        )) {
            assertEquals(url, Source.MediaUrl(url), Source.fromUserInput(url))
        }
    }

    @Test
    fun `youtube links become mobile web pages`() {
        assertEquals(
            Source.WebPage("https://m.youtube.com/watch?v=abc123"),
            Source.fromUserInput("https://youtu.be/abc123"),
        )
        assertEquals(
            Source.WebPage("https://m.youtube.com/watch?v=abc123&t=5"),
            Source.fromUserInput("https://www.youtube.com/watch?v=abc123&t=5"),
        )
        assertEquals(
            Source.WebPage("https://m.youtube.com/"),
            Source.fromUserInput("youtube.com"),
        )
    }

    @Test
    fun `other pages are web pages and a scheme is added when missing`() {
        assertEquals(Source.WebPage("https://vimeo.com/123"), Source.fromUserInput("  vimeo.com/123 "))
        assertEquals(Source.WebPage("http://192.168.1.5:8080/"), Source.fromUserInput("http://192.168.1.5:8080/"))
    }

    @Test
    fun `blank or unsupported input is rejected`() {
        assertNull(Source.fromUserInput("   "))
        assertNull(Source.fromUserInput("javascript:alert(1)"))
        assertNull(Source.fromUserInput("file:///sdcard/x.mp4"))
    }

    @Test
    fun `encode and decode round trip`() {
        val sources = listOf(
            Source.MediaUrl("https://example.com/a.mp4"),
            Source.WebPage("https://m.youtube.com/watch?v=x"),
            Source.LocalFile("content://media/external/video/12", "Trip\tvideo.mp4"),
        )
        for (s in sources) {
            val decoded = Source.decode(s.encode())
            if (s is Source.LocalFile) {
                assertEquals(Source.LocalFile(s.uri, "Trip video.mp4"), decoded)
            } else {
                assertEquals(s, decoded)
            }
        }
        assertNull(Source.decode("garbage"))
        assertNull(Source.decode("mirror\t\t"))
    }
}
