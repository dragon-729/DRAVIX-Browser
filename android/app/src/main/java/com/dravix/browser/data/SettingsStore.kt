package com.dravix.browser.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "dravix_settings")

enum class SearchEngine(val label: String, val searchUrl: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
    BRAVE("Brave Search", "https://search.brave.com/search?q="),
    GOOGLE("Google", "https://www.google.com/search?q="),
    BING("Bing", "https://www.bing.com/search?q="),
}

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }

data class AppSettings(
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    /** Empty means "show the DRAVIX home screen". */
    val homeUrl: String = "",
    val theme: ThemeMode = ThemeMode.SYSTEM,
)

enum class ProtectionMode(val label: String, val description: String) {
    STANDARD("Standard", "Blocks ads and trackers with your enabled filter lists and hides ad elements on sites the lists cover."),
    STRICT("Strict", "Standard plus generic element hiding on every site. May hide parts of some pages."),
    CUSTOM("Custom", "You choose which kinds of element hiding are used."),
}

data class ProtectionSettings(
    val mode: ProtectionMode = ProtectionMode.STANDARD,
    val customCosmetic: Boolean = true,
    val customGenericCosmetic: Boolean = false,
    /** Sites (without "www.") where protection is turned off. Subdomains are included. */
    val allowlist: Set<String> = emptySet(),
    val userRules: String = "",
    val totalBlocked: Long = 0,
    val autoUpdateLists: Boolean = true,
    /** Sites (without "www.") where all scripts are blocked, like Brave's "Block scripts". Subdomains are included. */
    val scriptBlockSites: Set<String> = emptySet(),
)

enum class CookiePolicy(val label: String, val description: String) {
    ALLOW_ALL("Allow all cookies", "Sites and the third parties embedded in them can store cookies."),
    BLOCK_THIRD_PARTY("Block third-party cookies", "Recommended. Stops cookies from other sites embedded in the page, the main way trackers follow you."),
    BLOCK_ALL("Block all cookies", "Strongest, but most sites will not remember your login."),
}

enum class PopupPolicy(val label: String) {
    ALLOW_ALL("Allow pop-ups"),
    BLOCK_UNSOLICITED("Block pop-ups not caused by a tap"),
    BLOCK_ALL("Block all pop-ups"),
}

data class PrivacySettings(
    val cookiePolicy: CookiePolicy = CookiePolicy.BLOCK_THIRD_PARTY,
    /** Open http:// addresses as https:// and warn when a site has no secure version. */
    val httpsFirst: Boolean = true,
    val popupPolicy: PopupPolicy = PopupPolicy.BLOCK_UNSOLICITED,
    /** When true, sites that ask for camera, microphone or location are blocked without asking. */
    val blockPermissionRequests: Boolean = false,
    val dnsProvider: com.dravix.browser.privacy.DnsProvider = com.dravix.browser.privacy.DnsProvider.SYSTEM,
    /** Host name used when [dnsProvider] is CUSTOM. */
    val dnsCustomHost: String = "",
)

/** Settings and the saved tab session, stored in Preferences DataStore (all access is asynchronous). */
class SettingsStore(private val context: Context) {
    private object Keys {
        val engine = stringPreferencesKey("search_engine")
        val home = stringPreferencesKey("home_url")
        val theme = stringPreferencesKey("theme")
        val session = stringPreferencesKey("session")
        val mode = stringPreferencesKey("protection_mode")
        val customCosmetic = booleanPreferencesKey("protection_custom_cosmetic")
        val customGeneric = booleanPreferencesKey("protection_custom_generic")
        val allowlist = stringSetPreferencesKey("protection_allowlist")
        val userRules = stringPreferencesKey("protection_user_rules")
        val totalBlocked = longPreferencesKey("protection_total_blocked")
        val autoUpdate = booleanPreferencesKey("protection_auto_update")
        val scriptBlockSites = stringSetPreferencesKey("protection_script_block_sites")
        val cookiePolicy = stringPreferencesKey("privacy_cookie_policy")
        val httpsFirst = booleanPreferencesKey("privacy_https_first")
        val popupPolicy = stringPreferencesKey("privacy_popup_policy")
        val blockPermissions = booleanPreferencesKey("privacy_block_permissions")
        val dnsProvider = stringPreferencesKey("privacy_dns_provider")
        val dnsCustomHost = stringPreferencesKey("privacy_dns_custom_host")
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            AppSettings(
                searchEngine = SearchEngine.entries.firstOrNull { it.name == p[Keys.engine] } ?: SearchEngine.DUCKDUCKGO,
                homeUrl = p[Keys.home] ?: "",
                theme = ThemeMode.entries.firstOrNull { it.name == p[Keys.theme] } ?: ThemeMode.SYSTEM,
            )
        }

    val protection: Flow<ProtectionSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            ProtectionSettings(
                mode = ProtectionMode.entries.firstOrNull { it.name == p[Keys.mode] } ?: ProtectionMode.STANDARD,
                customCosmetic = p[Keys.customCosmetic] ?: true,
                customGenericCosmetic = p[Keys.customGeneric] ?: false,
                allowlist = p[Keys.allowlist] ?: emptySet(),
                userRules = p[Keys.userRules] ?: "",
                totalBlocked = p[Keys.totalBlocked] ?: 0L,
                autoUpdateLists = p[Keys.autoUpdate] ?: true,
                scriptBlockSites = p[Keys.scriptBlockSites] ?: emptySet(),
            )
        }

    val privacy: Flow<PrivacySettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            PrivacySettings(
                cookiePolicy = CookiePolicy.entries.firstOrNull { it.name == p[Keys.cookiePolicy] } ?: CookiePolicy.BLOCK_THIRD_PARTY,
                httpsFirst = p[Keys.httpsFirst] ?: true,
                popupPolicy = PopupPolicy.entries.firstOrNull { it.name == p[Keys.popupPolicy] } ?: PopupPolicy.BLOCK_UNSOLICITED,
                blockPermissionRequests = p[Keys.blockPermissions] ?: false,
                dnsProvider = com.dravix.browser.privacy.DnsProvider.entries.firstOrNull { it.name == p[Keys.dnsProvider] } ?: com.dravix.browser.privacy.DnsProvider.SYSTEM,
                dnsCustomHost = p[Keys.dnsCustomHost] ?: "",
            )
        }

    suspend fun setSearchEngine(engine: SearchEngine) { context.dataStore.edit { it[Keys.engine] = engine.name } }
    suspend fun setHomeUrl(url: String) { context.dataStore.edit { it[Keys.home] = url } }
    suspend fun setTheme(mode: ThemeMode) { context.dataStore.edit { it[Keys.theme] = mode.name } }

    suspend fun setProtectionMode(mode: ProtectionMode) { context.dataStore.edit { it[Keys.mode] = mode.name } }
    suspend fun setCustomCosmetic(on: Boolean) { context.dataStore.edit { it[Keys.customCosmetic] = on } }
    suspend fun setCustomGeneric(on: Boolean) { context.dataStore.edit { it[Keys.customGeneric] = on } }
    suspend fun setAllowlist(sites: Set<String>) { context.dataStore.edit { it[Keys.allowlist] = sites } }
    suspend fun setUserRules(text: String) { context.dataStore.edit { it[Keys.userRules] = text } }
    suspend fun setTotalBlocked(total: Long) { context.dataStore.edit { it[Keys.totalBlocked] = total } }
    suspend fun setScriptBlockSites(sites: Set<String>) { context.dataStore.edit { it[Keys.scriptBlockSites] = sites } }
    suspend fun setAutoUpdate(on: Boolean) { context.dataStore.edit { it[Keys.autoUpdate] = on } }

    suspend fun setCookiePolicy(policy: CookiePolicy) { context.dataStore.edit { it[Keys.cookiePolicy] = policy.name } }
    suspend fun setHttpsFirst(on: Boolean) { context.dataStore.edit { it[Keys.httpsFirst] = on } }
    suspend fun setPopupPolicy(policy: PopupPolicy) { context.dataStore.edit { it[Keys.popupPolicy] = policy.name } }
    suspend fun setDnsProvider(provider: com.dravix.browser.privacy.DnsProvider) { context.dataStore.edit { it[Keys.dnsProvider] = provider.name } }
    suspend fun setDnsCustomHost(host: String) { context.dataStore.edit { it[Keys.dnsCustomHost] = host } }
    suspend fun setBlockPermissionRequests(on: Boolean) { context.dataStore.edit { it[Keys.blockPermissions] = on } }

    suspend fun loadSession(): String =
        try { context.dataStore.data.first()[Keys.session] ?: "" } catch (e: Exception) { "" }

    suspend fun saveSession(encoded: String) { context.dataStore.edit { it[Keys.session] = encoded } }
}
