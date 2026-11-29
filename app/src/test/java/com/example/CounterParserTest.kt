package com.example

import com.example.data.ExtractionMethod
import com.example.data.FetchResult
import com.example.engine.CounterParser
import com.example.engine.VodafoneCounterFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CounterParserTest {

    @Test
    fun `extracts total from English pagination range text`() {
        assertEquals(482, CounterParser.extractFromCounterText("Showing 1 - 12 of 482 numbers"))
        assertEquals(1245, CounterParser.extractFromCounterText("1-10 of 1,245"))
        assertEquals(89, CounterParser.extractFromCounterText("Showing 1 to 12 of 89"))
    }

    @Test
    fun `extracts total from Arabic counter text and Arabic digits`() {
        assertEquals(875, CounterParser.extractFromCounterText("عرض 1 - 12 من أصل ٨٧٥ رقم"))
        assertEquals(312, CounterParser.extractFromCounterText("إجمالي الأرقام: ٣١٢"))
    }

    @Test
    fun `ignores Egyptian mobile numbers and prices`() {
        assertNull(CounterParser.extractFromCounterText("01012345678"))
        assertNull(CounterParser.extractFromCounterText("0100 555 4433 - 500 EGP"))
        assertNull(CounterParser.extractFromCounterText("Page 1 of 12"))
    }

    @Test
    fun `extracts count from pinned selector even when text is plain digits`() {
        assertEquals(540, CounterParser.extractFromPinnedText("540"))
        assertEquals(540, CounterParser.extractFromPinnedText("of 540"))
        assertNull(CounterParser.extractFromPinnedText("01099887766"))
    }

    @Test
    fun `parses extraction JSON payload preferring pinned selector over bottom counter`() {
        val json = """
            {
              "title": "Vodafone RED Numbers",
              "pinnedText": "Showing 1-12 of 495",
              "hasPhoneNumbers": true,
              "candidates": [
                { "text": "Showing 1-12 of 490", "score": 110 }
              ],
              "apiTotals": [
                { "key": "totalCount", "value": 488 }
              ]
            }
        """.trimIndent()

        val result = VodafoneCounterFetcher.parseExtractionPayload(json, "#counter-total")
        assertTrue(result is FetchResult.Success)
        val success = result as FetchResult.Success
        assertEquals(495, success.count)
        assertEquals(ExtractionMethod.PINNED_SELECTOR, success.method)
    }

    @Test
    fun `parses extraction JSON payload using bottom counter when unpinned`() {
        val json = """
            {
              "title": "Vodafone RED Numbers",
              "pinnedText": "",
              "hasPhoneNumbers": true,
              "candidates": [
                { "text": "1 - 12 of 614 numbers", "score": 140 },
                { "text": "Page 1 of 52", "score": 80 }
              ],
              "apiTotals": []
            }
        """.trimIndent()

        val result = VodafoneCounterFetcher.parseExtractionPayload(json, "")
        assertTrue(result is FetchResult.Success)
        val success = result as FetchResult.Success
        assertEquals(614, success.count)
        assertEquals(ExtractionMethod.BOTTOM_COUNTER, success.method)
    }
}
