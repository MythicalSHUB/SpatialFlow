package com.codetrio.spatialflow.service.dac

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDacManagerMixerTest {

    private class FakeMixerProvider(
        private val supported: List<MixerAttribute>,
        private var preferred: MixerAttribute? = null,
        private val acceptSet: Boolean = true
    ) : MixerAttributesProvider {
        var clearedCount = 0
        var lastSet: MixerAttribute? = null

        override fun getSupported(device: AudioDeviceInfo?): List<MixerAttribute> = supported

        override fun getPreferred(attributes: AudioAttributes?, device: AudioDeviceInfo?): MixerAttribute? = preferred

        override fun set(
            attributes: AudioAttributes?,
            device: AudioDeviceInfo?,
            mixerAttribute: MixerAttribute
        ): Boolean {
            if (!acceptSet) return false
            lastSet = mixerAttribute
            preferred = mixerAttribute
            return true
        }

        override fun clear(attributes: AudioAttributes?, device: AudioDeviceInfo?): Boolean {
            clearedCount++
            preferred = null
            return true
        }
    }

    @Test
    fun applyBitPerfectMixer_clearsStalePreferenceWhenRateDoesNotMatch() {
        val stale = MixerAttribute(
            mixerBehavior = MixerAttribute.BEHAVIOR_BIT_PERFECT,
            sampleRate = 48000,
            encoding = AudioFormat.ENCODING_PCM_24BIT_PACKED
        )
        val provider = FakeMixerProvider(supported = listOf(stale), preferred = stale)

        val result = UsbDacManager.applyBitPerfectMixer(
            device = null,
            sampleRateHz = 96000,
            bitDepth = 24,
            apiLevel = 34,
            provider = provider
        )

        assertTrue(result is BitPerfectResult.Fallback)
        assertEquals(1, provider.clearedCount)
        assertEquals(null, provider.getPreferred(null, null))
    }

    @Test
    fun applyBitPerfectMixer_matchesFloatOrFallsBackTo32BitAndVerifiesReadback() {
        val bitPerfectFloat = MixerAttribute(
            mixerBehavior = MixerAttribute.BEHAVIOR_BIT_PERFECT,
            sampleRate = 192000,
            encoding = AudioFormat.ENCODING_PCM_FLOAT
        )
        val provider = FakeMixerProvider(supported = listOf(bitPerfectFloat))

        val result = UsbDacManager.applyBitPerfectMixer(
            device = null,
            sampleRateHz = 192000,
            bitDepth = 32,
            apiLevel = 34,
            provider = provider,
            preferFloat = true
        )

        assertEquals(BitPerfectResult.Verified(192000, 32), result)
        assertEquals(AudioFormat.ENCODING_PCM_FLOAT, provider.lastSet?.encoding)
    }
}
