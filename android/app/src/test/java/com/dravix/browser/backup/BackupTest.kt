package com.dravix.browser.backup

import com.dravix.browser.data.AppSettings
import com.dravix.browser.data.CookiePolicy
import com.dravix.browser.data.PopupPolicy
import com.dravix.browser.data.PrivacySettings
import com.dravix.browser.data.ProtectionMode
import com.dravix.browser.data.ProtectionSettings
import com.dravix.browser.data.SearchEngine
import com.dravix.browser.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private fun sample() = BackupData(
    createdAt = 1700000000000,
    appVersion = "0.5.0",
    settings = AppSettings(SearchEngine.BRAVE, "https://example.com", ThemeMode.DARK),
    privacy = PrivacySettings(CookiePolicy.BLOCK_ALL, false, PopupPolicy.BLOCK_ALL, true),
    protection = ProtectionSettings(ProtectionMode.STRICT, false, true, setOf("example.org"), "||ads.x.com^\n##.banner", 999, false),
    bookmarks = listOf(BackupBookmark("Example <b>", "https://example.com/a?b=1&c=2", 5)),
    lists = listOf(BackupList("EasyList", "https://easylist.to/easylist/easylist.txt", true, true), BackupList("Mine", "https://x.test/l.txt", false, false)),
    permissions = listOf(BackupPermission("https://meet.example.com", "CAMERA", true)),
)

class BackupFormatTest {
    @Test fun roundTrip() {
        val back = BackupFormat.fromJson(BackupFormat.toJson(sample()))
        assertEquals(sample().copy(protection = sample().protection.copy(totalBlocked = 0)), back)
    }

    @Test fun neverContainsHistoryOrCounters() {
        val json = BackupFormat.toJson(sample())
        assertFalse(json.contains("history", ignoreCase = true))
        assertFalse(json.contains("totalBlocked"))
    }

    @Test fun rejectsForeignAndNewerFiles() {
        assertThrows { BackupFormat.fromJson("not json") }
        assertThrows { BackupFormat.fromJson("""{"format":"other","version":1}""") }
        assertThrows { BackupFormat.fromJson("""{"format":"dravix-backup","version":99}""") }
    }

    @Test fun hostileValuesAreDroppedOrDefaulted() {
        val json = """{"format":"dravix-backup","version":1,
          "settings":{"searchEngine":"EVIL","homeUrl":"javascript:alert(1)","theme":"NOPE"},
          "protection":{"mode":"???","allowlist":["good.com","bad host!","../x"]},
          "bookmarks":[{"title":"x","url":"javascript:alert(1)"},{"title":"ok","url":"https://ok.com"},{"url":"file:///etc/passwd"}],
          "filterLists":[{"name":"a","url":"http://insecure.test/l"},{"name":"b","url":"https://secure.test/l"}],
          "sitePermissions":[{"origin":"http://a.com","feature":"CAMERA"},{"origin":"https://a.com","feature":"ROOT"},{"origin":"https://a.com","feature":"LOCATION","allowed":true}]}"""
        val d = BackupFormat.fromJson(json)
        assertEquals(SearchEngine.DUCKDUCKGO, d.settings.searchEngine)
        assertEquals("", d.settings.homeUrl)
        assertEquals(ThemeMode.SYSTEM, d.settings.theme)
        assertEquals(ProtectionMode.STANDARD, d.protection.mode)
        assertEquals(setOf("good.com"), d.protection.allowlist)
        assertEquals(listOf("https://ok.com"), d.bookmarks.map { it.url })
        assertEquals(listOf("https://secure.test/l"), d.lists.map { it.url })
        assertEquals(listOf("LOCATION"), d.permissions.map { it.feature })
    }

    private fun assertThrows(block: () -> Unit) {
        try { block(); fail("expected BackupException") } catch (e: BackupException) { assertTrue(e.message!!.isNotEmpty()) }
    }
}

class BackupCryptoTest {
    private val fast = 100_000 // the minimum accepted; keeps the tests quick
    private val pw = "correct horse battery".toCharArray()

    @Test fun roundTrip() {
        val plain = "secret bookmarks".toByteArray()
        assertTrue(plain.contentEquals(BackupCrypto.decrypt(BackupCrypto.encrypt(plain, pw, fast), pw)))
    }

    @Test fun wrongPasswordIsRejected() {
        val enc = BackupCrypto.encrypt("x".toByteArray(), pw, fast)
        try { BackupCrypto.decrypt(enc, "wrong password!".toCharArray()); fail() } catch (e: BackupException) { /* expected */ }
    }

    @Test fun anyChangedByteIsDetected() {
        val enc = BackupCrypto.encrypt("hello world".toByteArray(), pw, fast)
        for (i in listOf(0, 8, 24, enc.size - 1, enc.size / 2 + 20)) {
            val bad = enc.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            try { BackupCrypto.decrypt(bad, pw); fail("tamper at $i not detected") } catch (e: BackupException) { /* expected */ }
        }
    }

    @Test fun twoBackupsOfTheSameDataDiffer() {
        assertFalse(BackupCrypto.encrypt("same".toByteArray(), pw, fast).contentEquals(BackupCrypto.encrypt("same".toByteArray(), pw, fast)))
    }

    @Test fun rejectsTinyOrForeignFiles() {
        for (data in listOf(ByteArray(0), ByteArray(10), ByteArray(200) { 1 })) {
            try { BackupCrypto.decrypt(data, pw); fail() } catch (e: BackupException) { /* expected */ }
        }
    }

    @Test fun absurdIterationCountsAreRefusedBeforeAnyWork() {
        val enc = BackupCrypto.encrypt("x".toByteArray(), pw, fast)
        val off = "DRVBK1".length + 16 + 12
        java.nio.ByteBuffer.wrap(enc).putInt(off, Int.MAX_VALUE)
        try { BackupCrypto.decrypt(enc, pw); fail() } catch (e: BackupException) { /* expected */ }
    }
}

class BookmarkHtmlTest {
    @Test fun exportThenParse() {
        val items = listOf(ImportedBookmark("A & <B>", "https://a.com/?x=1&y=2", 100), ImportedBookmark("C", "http://c.org/"))
        val parsed = BookmarkHtml.parse(BookmarkHtml.export(items))
        assertEquals(listOf("A & <B>", "C"), parsed.map { it.title })
        assertEquals(listOf("https://a.com/?x=1&y=2", "http://c.org/"), parsed.map { it.url })
    }

    @Test fun parsesBrowserExportsAndSkipsUnsafeLinks() {
        val html = """<DL><p><DT><H3>Folder</H3><DL><p>
          <DT><A HREF="https://one.com" ADD_DATE="1">One</A>
          <DT><a href='https://two.com'>Two <i>x</i></a>
          <DT><A HREF="javascript:alert(1)">Bad</A>
          <DT><A HREF="data:text/html,hi">Bad2</A>
          <DT><A HREF="https://one.com">Duplicate</A>
          </DL><p></DL><p>"""
        val parsed = BookmarkHtml.parse(html)
        assertEquals(listOf("https://one.com", "https://two.com"), parsed.map { it.url })
        assertEquals("Two x", parsed[1].title)
    }

    @Test fun unescapesEntities() = assertEquals("a & b < c \" ' A", BookmarkHtml.unescape("a &amp; b &lt; c &quot; &#39; &#x41;"))
}
