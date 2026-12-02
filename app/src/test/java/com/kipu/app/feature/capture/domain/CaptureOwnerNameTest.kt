package com.kipu.app.feature.capture.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureOwnerNameTest {
    @Test fun `full and masked names match independent of case accents and token order`() {
        val profile = "José Alonso Núñez Díaz"
        assertTrue(matchesCaptureOwner(profile, "JOSE ALONSO NUNEZ DIAZ"))
        assertTrue(matchesCaptureOwner(profile, "Núñ* José"))
        assertTrue(matchesCaptureOwner("José Núñez", "JOSE ALONSO NUNEZ DIAZ"))
        assertFalse(matchesCaptureOwner(profile, "José Muñ*"))
        assertFalse(matchesCaptureOwner(profile, "José Núñ"))
        assertFalse(matchesCaptureOwner(profile, "*"))
    }
}
