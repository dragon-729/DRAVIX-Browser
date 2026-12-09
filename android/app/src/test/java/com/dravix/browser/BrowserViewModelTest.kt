package com.dravix.browser

import com.dravix.browser.browser.BrowserViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserViewModelTest {
    @Test fun startsWithOneHomeTab() {
        val s = BrowserViewModel().state.value
        assertEquals(1, s.tabs.size)
        assertTrue(s.activeTab.isHome)
    }

    @Test fun navigateLeavesHome() {
        val vm = BrowserViewModel()
        vm.navigate(vm.state.value.activeTabId, "example.com")
        assertFalse(vm.state.value.activeTab.isHome)
        assertEquals("https://example.com", vm.state.value.activeTab.requestedUrl)
    }

    @Test fun navigateUsesGivenSearchEngine() {
        val vm = BrowserViewModel()
        vm.navigate(vm.state.value.activeTabId, "hello world", "https://search.brave.com/search?q=")
        assertEquals("https://search.brave.com/search?q=hello+world", vm.state.value.activeTab.requestedUrl)
    }

    @Test fun closingLastTabKeepsOneFreshTab() {
        val vm = BrowserViewModel()
        val old = vm.state.value.activeTabId
        vm.closeTab(old)
        assertEquals(1, vm.state.value.tabs.size)
        assertTrue(vm.state.value.activeTabId != old)
    }

    @Test fun closingActiveTabSelectsNeighbour() {
        val vm = BrowserViewModel()
        vm.newTab(); vm.newTab()
        val ids = vm.state.value.tabs.map { it.id }
        vm.closeTab(ids[2])
        assertEquals(ids[1], vm.state.value.activeTabId)
    }

    @Test fun duplicateInsertsCopyAfterSourceAndSelectsIt() {
        val vm = BrowserViewModel()
        val first = vm.state.value.activeTabId
        vm.navigate(first, "example.com")
        vm.newTab()
        vm.duplicateTab(first)
        val tabs = vm.state.value.tabs
        assertEquals(3, tabs.size)
        assertEquals(first, tabs[0].id)
        assertEquals("https://example.com", tabs[1].requestedUrl)
        assertEquals(tabs[1].id, vm.state.value.activeTabId)
    }

    @Test fun reopenRestoresMostRecentlyClosedTab() {
        val vm = BrowserViewModel()
        vm.newTab()
        val second = vm.state.value.activeTabId
        vm.navigate(second, "example.com")
        vm.closeTab(second)
        assertEquals(1, vm.closedTabs.value.size)
        assertTrue(vm.reopenClosedTab())
        assertEquals("https://example.com", vm.state.value.activeTab.requestedUrl)
        assertFalse(vm.reopenClosedTab())
    }

    @Test fun closingHomeTabIsNotRemembered() {
        val vm = BrowserViewModel()
        vm.newTab()
        vm.closeTab(vm.state.value.activeTabId)
        assertTrue(vm.closedTabs.value.isEmpty())
    }

    @Test fun closeAllLeavesOneHomeTab() {
        val vm = BrowserViewModel()
        vm.navigate(vm.state.value.activeTabId, "a.com")
        vm.newTab(); vm.navigate(vm.state.value.activeTabId, "b.com")
        vm.closeAllTabs()
        assertEquals(1, vm.state.value.tabs.size)
        assertTrue(vm.state.value.activeTab.isHome)
        assertEquals(2, vm.closedTabs.value.size)
    }

    @Test fun restoreAndSnapshotRoundTrip() {
        val vm = BrowserViewModel()
        assertTrue(vm.isPristine())
        vm.restore(listOf("https://a.com", "https://b.com"), 1)
        assertEquals(2, vm.state.value.tabs.size)
        assertEquals("https://b.com", vm.state.value.activeTab.requestedUrl)
        assertEquals(listOf("https://a.com", "https://b.com") to 1, vm.sessionSnapshot())
        assertFalse(vm.isPristine())
    }

    @Test fun snapshotSkipsHomeTabs() {
        val vm = BrowserViewModel()
        vm.navigate(vm.state.value.activeTabId, "a.com")
        vm.newTab()
        assertEquals(listOf("https://a.com") to 0, vm.sessionSnapshot())
    }

    @Test fun privateTabsAreNotRemembered() {
        val vm = BrowserViewModel()
        vm.newTab(isPrivate = true)
        val id = vm.state.value.activeTabId
        vm.navigate(id, "example.com")
        vm.closeTab(id)
        assertTrue(vm.closedTabs.value.isEmpty())
    }

    @Test fun privateTabsAreNotInSessionSnapshot() {
        val vm = BrowserViewModel()
        vm.navigate(vm.state.value.activeTabId, "a.com")
        vm.newTab(isPrivate = true)
        vm.navigate(vm.state.value.activeTabId, "secret.com")
        assertEquals(listOf("https://a.com") to 0, vm.sessionSnapshot())
        assertTrue(vm.hasPrivateTabs())
    }

    @Test fun duplicateAndHomeKeepPrivacy() {
        val vm = BrowserViewModel()
        vm.newTab(isPrivate = true)
        val id = vm.state.value.activeTabId
        vm.navigate(id, "example.com")
        vm.duplicateTab(id)
        assertTrue(vm.state.value.activeTab.isPrivate)
        vm.goHome(vm.state.value.activeTabId)
        assertTrue(vm.state.value.activeTab.isPrivate && vm.state.value.activeTab.isHome)
    }

    @Test fun popupTabStartsLoadedWithToken() {
        val vm = BrowserViewModel()
        val id = vm.openPopupTab(false)
        val tab = vm.state.value.tabs.first { it.id == id }
        assertEquals(1, tab.loadToken)
        assertFalse(tab.isHome)
        assertEquals(id, vm.state.value.activeTabId)
    }

    @Test fun navigatingClearsCrashState() {
        val vm = BrowserViewModel()
        val id = vm.state.value.activeTabId
        vm.navigate(id, "example.com")
        vm.update(id) { it.copy(crashed = true, crashLowMemory = true) }
        assertTrue(vm.state.value.activeTab.crashed)
        vm.navigate(id, "example.com")
        assertFalse(vm.state.value.activeTab.crashed)
    }
}
