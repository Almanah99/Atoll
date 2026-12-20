package com.atoll.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageUploadPolicyTest {
    @Test
    fun normalizesJpgAliasAndWhitespace() {
        assertEquals("image/jpeg", ImageUploadPolicy.normalizeMimeType(" IMAGE/JPG "))
    }

    @Test
    fun rejectsMissingAndUnsupportedMimeTypes() {
        assertFalse(ImageUploadPolicy.isAllowedMimeType(null))
        assertFalse(ImageUploadPolicy.isAllowedMimeType("application/pdf"))
        assertFalse(ImageUploadPolicy.isAllowedMimeType("image/svg+xml"))
    }

    @Test
    fun acceptsOnlySupportedImageTypes() {
        listOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")
            .forEach { assertTrue("Expected $it to be accepted", ImageUploadPolicy.isAllowedMimeType(it)) }
    }

    @Test
    fun enforcesStrictTenMegabyteLimitAndAllowsUnknownLength() {
        assertTrue(ImageUploadPolicy.isAllowedSize(1L))
        assertTrue(ImageUploadPolicy.isAllowedSize(ImageUploadPolicy.MAX_BYTES - 1L))
        assertFalse(ImageUploadPolicy.isAllowedSize(ImageUploadPolicy.MAX_BYTES))
        assertFalse(ImageUploadPolicy.isAllowedSize(ImageUploadPolicy.MAX_BYTES + 1L))
        assertTrue(ImageUploadPolicy.isAllowedSize(-1L))
        assertFalse(ImageUploadPolicy.isAllowedSize(-2L))
    }
}
