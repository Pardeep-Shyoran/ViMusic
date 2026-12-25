package com.pardeepshyoran.vimusic.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAudioExporterTest {

    @Test
    fun `detectAudioFormat identifies mp4 ftyp header`() {
        val header = byteArrayOf(0x00, 0x00, 0x00, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        val detected = DeviceAudioExporter.detectAudioFormat(header)
        assertEquals("audio/mp4", detected.mimeType)
        assertEquals("m4a", detected.extension)
    }

    @Test
    fun `detectAudioFormat identifies webm ebml header`() {
        val header = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x01, 0x00)
        val detected = DeviceAudioExporter.detectAudioFormat(header)
        assertEquals("audio/webm", detected.mimeType)
        assertEquals("webm", detected.extension)
    }

    @Test
    fun `detectAudioFormat identifies ogg header`() {
        val header = "OggS\u0000\u0002".toByteArray(Charsets.US_ASCII)
        val detected = DeviceAudioExporter.detectAudioFormat(header)
        assertEquals("audio/ogg", detected.mimeType)
        assertEquals("ogg", detected.extension)
    }

    @Test
    fun `detectAudioFormat identifies mp3 id3 and sync headers`() {
        val id3 = DeviceAudioExporter.detectAudioFormat("ID3\u0003\u0000".toByteArray(Charsets.US_ASCII))
        assertEquals("audio/mpeg", id3.mimeType)
        assertEquals("mp3", id3.extension)

        val sync = DeviceAudioExporter.detectAudioFormat(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte()))
        assertEquals("audio/mpeg", sync.mimeType)
        assertEquals("mp3", sync.extension)
    }

    @Test
    fun `detectAudioFormat defaults to m4a for unknown header`() {
        val detected = DeviceAudioExporter.detectAudioFormat(byteArrayOf(0x01, 0x02))
        assertEquals("audio/mp4", detected.mimeType)
        assertEquals("m4a", detected.extension)
    }

    @Test
    fun `buildExportFileName formats and sanitizes artist and title`() {
        val name = DeviceAudioExporter.buildExportFileName(
            title = "My: Song/Name?*",
            artist = "Artist<1>|Name",
            fallbackId = "abc12345678",
            extension = ".M4A",
        )
        assertEquals("Artist 1 Name - My Song Name.m4a", name)
    }

    @Test
    fun `buildExportFileName omits blank artist and uses fallback id`() {
        assertEquals(
            "Only Title.webm",
            DeviceAudioExporter.buildExportFileName("Only Title", "   ", "abc12345678", "webm"),
        )
        assertEquals(
            "ViMusic - abc12345678.m4a",
            DeviceAudioExporter.buildExportFileName("", null, "abc12345678", "m4a"),
        )
    }

    @Test
    fun `buildExportFileName caps long stems cleanly`() {
        val longTitle = "A".repeat(200)
        val name = DeviceAudioExporter.buildExportFileName(longTitle, "Artist", "abc12345678", "m4a")
        assertTrue(name.endsWith(".m4a"))
        assertTrue(name.removeSuffix(".m4a").length <= 120)
    }
}
