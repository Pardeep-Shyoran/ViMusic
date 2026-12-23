package com.pardeepshyoran.vimusic.extractor

import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod

class AudioQualitySelectionTest {

    private fun audioStream(
        itag: Int,
        format: MediaFormat,
        averageBitrate: Int,
    ): AudioStream = AudioStream.Builder()
        .setId("test-$itag")
        .setItagItem(ItagItem.getItag(itag))
        .setContent("https://rr1---sn-test.googlevideo.com/videoplayback?itag=$itag", true)
        .setMediaFormat(format)
        .setAverageBitrate(averageBitrate)
        .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
        .build()

    private val sampleStreams = listOf(
        audioStream(itag = 249, format = MediaFormat.WEBMA_OPUS, averageBitrate = 50),
        audioStream(itag = 250, format = MediaFormat.WEBMA_OPUS, averageBitrate = 70),
        audioStream(itag = 251, format = MediaFormat.WEBMA_OPUS, averageBitrate = 160),
        audioStream(itag = 140, format = MediaFormat.M4A, averageBitrate = 128),
    )

    @Test
    fun `empty or null streams returns null`() {
        assertNull(NewPipeExtractorClient.selectAudioStream(null, AudioStreamPreference()))
        assertNull(NewPipeExtractorClient.selectAudioStream(emptyList(), AudioStreamPreference()))
    }

    @Test
    fun `High Auto prefers M4A at highest bitrate matching default`() {
        val selected = NewPipeExtractorClient.selectAudioStream(
            sampleStreams,
            AudioStreamPreference(quality = AudioQuality.High, codec = AudioCodec.Auto)
        )
        assertEquals(140, selected?.itag)
    }

    @Test
    fun `High Opus picks highest bitrate opus stream`() {
        val selected = NewPipeExtractorClient.selectAudioStream(
            sampleStreams,
            AudioStreamPreference(quality = AudioQuality.High, codec = AudioCodec.Opus)
        )
        assertEquals(251, selected?.itag)
    }

    @Test
    fun `Medium picks highest stream under cap`() {
        val selected = NewPipeExtractorClient.selectAudioStream(
            sampleStreams,
            AudioStreamPreference(quality = AudioQuality.Medium, codec = AudioCodec.Auto)
        )
        assertEquals(140, selected?.itag)

        val opusMedium = NewPipeExtractorClient.selectAudioStream(
            sampleStreams,
            AudioStreamPreference(quality = AudioQuality.Medium, codec = AudioCodec.Opus)
        )
        assertEquals(250, opusMedium?.itag)
    }

    @Test
    fun `Low picks stream under 72 kbps cap`() {
        val selected = NewPipeExtractorClient.selectAudioStream(
            sampleStreams,
            AudioStreamPreference(quality = AudioQuality.Low, codec = AudioCodec.Opus)
        )
        assertEquals(250, selected?.itag)
    }

    @Test
    fun `Low M4A falls back to lowest available M4A when all exceed cap`() {
        val selected = NewPipeExtractorClient.selectAudioStream(
            sampleStreams,
            AudioStreamPreference(quality = AudioQuality.Low, codec = AudioCodec.M4A)
        )
        assertEquals(140, selected?.itag)
    }
}
