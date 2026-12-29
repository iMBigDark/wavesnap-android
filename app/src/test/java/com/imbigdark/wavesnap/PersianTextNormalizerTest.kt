package com.imbigdark.wavesnap

import com.imbigdark.wavesnap.ml.PersianTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersianTextNormalizerTest {

    @Test
    fun normalizesArabicYehAndKafToPersian() {
        assertEquals("کتاب ایرانی", PersianTextNormalizer.normalize("كتاب ايراني"))
    }

    @Test
    fun convertsPersianAndArabicDigitsToAscii() {
        assertEquals("09123456789", PersianTextNormalizer.toAsciiDigits("۰۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("2026", PersianTextNormalizer.toAsciiDigits("٢٠٢٦"))
    }

    @Test
    fun detectsPersianScript() {
        assertTrue(PersianTextNormalizer.containsPersian("سلام دنیا"))
        assertFalse(PersianTextNormalizer.containsPersian("https://example.com"))
    }
}
