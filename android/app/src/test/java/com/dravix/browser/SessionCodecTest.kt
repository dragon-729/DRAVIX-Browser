package com.dravix.browser

import com.dravix.browser.browser.SessionCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionCodecTest {
    @Test fun roundTrip() {
        val raw = SessionCodec.encode(listOf("https://a.com", "http://b.com/x?y=1"), 1)
        assertEquals(listOf("https://a.com", "http://b.com/x?y=1") to 1, SessionCodec.decode(raw))
    }

    @Test fun clampsActiveIndex() = assertEquals(1, SessionCodec.decode("9\nhttps://a.com\nhttps://b.com")?.second)

    @Test fun dropsNonWebLines() =
        assertEquals(listOf("https://a.com"), SessionCodec.decode("0\nfile:///etc/passwd\nhttps://a.com")?.first)

    @Test fun rejectsEmptyOrGarbage() {
        assertNull(SessionCodec.decode(""))
        assertNull(SessionCodec.decode("x\nhttps://a.com"))
        assertNull(SessionCodec.decode("0\njavascript:alert(1)"))
    }
}
