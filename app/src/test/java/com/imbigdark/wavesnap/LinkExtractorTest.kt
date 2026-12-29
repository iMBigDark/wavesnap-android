package com.imbigdark.wavesnap

import com.imbigdark.wavesnap.ml.LinkExtractor
import com.imbigdark.wavesnap.ml.LinkExtractor.LinkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkExtractorTest {

    @Test
    fun extractsHttpsUrlAndTrimsTrailingPunctuation() {
        val links = LinkExtractor.extract("ببینید https://example.com/path?a=1، عالیه!")
        assertEquals(1, links.size)
        assertEquals(LinkType.URL, links[0].type)
        assertEquals("https://example.com/path?a=1", links[0].launchUri)
    }

    @Test
    fun extractsEmailWithoutDuplicatingDomainAsUrl() {
        val links = LinkExtractor.extract("ایمیل: hello@wavesnap.dev.")
        assertEquals(1, links.size)
        assertEquals(LinkType.EMAIL, links[0].type)
        assertEquals("mailto:hello@wavesnap.dev", links[0].launchUri)
    }

    @Test
    fun extractsPersianDigitPhoneNumber() {
        val links = LinkExtractor.extract("شماره تماس: ۰۹۱۲-۳۴۵-۶۷۸۹")
        assertTrue(links.any { it.type == LinkType.PHONE && it.launchUri == "tel:09123456789" })
    }

    @Test
    fun extractsBareDomainWithHttpsScheme() {
        val links = LinkExtractor.extract("Visit github.com/iMBigDark/wavesnap-android")
        assertEquals(1, links.size)
        assertEquals("https://github.com/iMBigDark/wavesnap-android", links[0].launchUri)
    }
}
