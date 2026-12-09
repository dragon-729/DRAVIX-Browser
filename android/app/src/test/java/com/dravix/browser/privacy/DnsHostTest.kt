package com.dravix.browser.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsHostTest {
    @Test fun normalizesCaseAndSpaces() = assertEquals("dns.example.com", DnsHost.normalize("  DNS.Example.com. "))
    @Test fun rejectsIpAddress() = assertNull(DnsHost.normalize("1.1.1.1"))
    @Test fun rejectsSingleLabel() = assertNull(DnsHost.normalize("localhost"))
    @Test fun rejectsSpacesAndSymbols() { assertNull(DnsHost.normalize("a b.com")); assertNull(DnsHost.normalize("a_b.com")); assertNull(DnsHost.normalize("-a.com")) }
    @Test fun rejectsEmpty() = assertNull(DnsHost.normalize(""))
}
