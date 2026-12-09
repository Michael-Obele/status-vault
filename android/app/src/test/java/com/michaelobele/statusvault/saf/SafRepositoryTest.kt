package com.michaelobele.statusvault.saf

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafRepositoryTest {
    @Test
    fun `whatsapp statuses path under Android media matches`() {
        assertTrue(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/com.whatsapp/WhatsApp/Media/.Statuses"))
    }

    @Test
    fun `whatsapp business statuses path under Android media matches`() {
        assertTrue(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"))
    }

    @Test
    fun `bare whatsapp statuses path matches`() {
        assertTrue(SafRepository.WHATSAPP_STATUS_PATH.matches("com.whatsapp/WhatsApp/Media/.Statuses"))
    }

    @Test
    fun `other app package does not match`() {
        assertFalse(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/com.example/WhatsApp/Media/.Statuses"))
    }

    @Test
    fun `non-Statuses folder does not match`() {
        assertFalse(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/com.whatsapp/WhatsApp/Media/.Other"))
    }

    @Test
    fun `package with whatsapp suffix does not match`() {
        assertFalse(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/xcom.whatsapp/WhatsApp/Media/.Statuses"))
    }

    @Test
    fun `whatsapp package with trailing component does not match`() {
        assertFalse(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/com.whatsapp.evil/WhatsApp/Media/.Statuses"))
    }

    @Test
    fun `whatsapp package fused with w4b suffix does not match`() {
        assertFalse(SafRepository.WHATSAPP_STATUS_PATH.matches("Android/media/com.whatsappw4b/WhatsApp/Media/.Statuses"))
    }
}
