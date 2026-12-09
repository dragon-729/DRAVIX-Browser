package com.dravix.browser.backup

import com.dravix.browser.data.AppSettings
import com.dravix.browser.data.CookiePolicy
import com.dravix.browser.data.PopupPolicy
import com.dravix.browser.data.PrivacySettings
import com.dravix.browser.data.ProtectionMode
import com.dravix.browser.data.ProtectionSettings
import com.dravix.browser.data.SearchEngine
import com.dravix.browser.data.ThemeMode
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** JSON form of a backup. Reading is strict: a backup file is untrusted input, so every field is validated, bounded and defaulted. */
object BackupFormat {
    const val FORMAT = "dravix-backup"
    const val VERSION = 1
    private const val MAX_ITEMS = 50_000
    private const val MAX_STR = 4096
    private const val MAX_RULES_CHARS = 200_000
    private val hostRegex = Regex("^[a-z0-9]([a-z0-9.-]{0,251}[a-z0-9])?$")
    private val features = setOf("CAMERA", "MICROPHONE", "LOCATION")

    fun toJson(d: BackupData): String {
        val o = JSONObject()
        o.put("format", FORMAT).put("version", VERSION).put("createdAt", d.createdAt).put("appVersion", d.appVersion)
        o.put("settings", JSONObject()
            .put("searchEngine", d.settings.searchEngine.name)
            .put("homeUrl", d.settings.homeUrl)
            .put("theme", d.settings.theme.name))
        o.put("privacy", JSONObject()
            .put("cookiePolicy", d.privacy.cookiePolicy.name)
            .put("httpsFirst", d.privacy.httpsFirst)
            .put("popupPolicy", d.privacy.popupPolicy.name)
            .put("blockPermissionRequests", d.privacy.blockPermissionRequests))
        o.put("protection", JSONObject()
            .put("mode", d.protection.mode.name)
            .put("customCosmetic", d.protection.customCosmetic)
            .put("customGenericCosmetic", d.protection.customGenericCosmetic)
            .put("allowlist", JSONArray(d.protection.allowlist.toList()))
            .put("userRules", d.protection.userRules)
            .put("autoUpdateLists", d.protection.autoUpdateLists))
        o.put("bookmarks", JSONArray().also { a ->
            d.bookmarks.forEach { a.put(JSONObject().put("title", it.title).put("url", it.url).put("createdAt", it.createdAt)) }
        })
        o.put("filterLists", JSONArray().also { a ->
            d.lists.forEach { a.put(JSONObject().put("name", it.name).put("url", it.url).put("enabled", it.enabled).put("builtIn", it.builtIn)) }
        })
        o.put("sitePermissions", JSONArray().also { a ->
            d.permissions.forEach { a.put(JSONObject().put("origin", it.origin).put("feature", it.feature).put("allowed", it.allowed)) }
        })
        return o.toString()
    }

    fun fromJson(text: String): BackupData {
        val o = try { JSONObject(text) } catch (e: JSONException) { throw BackupException("The backup file is damaged.") }
        if (o.optString("format") != FORMAT) throw BackupException("This is not a DRAVIX backup.")
        val version = o.optInt("version", -1)
        if (version > VERSION) throw BackupException("This backup was made by a newer version of DRAVIX. Update the app first.")
        if (version != VERSION) throw BackupException("Unsupported backup version.")

        val s = o.optJSONObject("settings") ?: JSONObject()
        val pr = o.optJSONObject("privacy") ?: JSONObject()
        val pt = o.optJSONObject("protection") ?: JSONObject()
        val home = s.str("homeUrl")

        val allow = LinkedHashSet<String>()
        pt.optJSONArray("allowlist")?.let { a ->
            for (i in 0 until minOf(a.length(), MAX_ITEMS)) {
                val h = a.optString(i, "").trim().lowercase()
                if (hostRegex.matches(h)) allow.add(h)
            }
        }
        return BackupData(
            createdAt = o.optLong("createdAt", 0),
            appVersion = o.str("appVersion").take(40),
            settings = AppSettings(
                searchEngine = enumOr(s.str("searchEngine"), SearchEngine.DUCKDUCKGO),
                homeUrl = if (isWebUrl(home)) home else "",
                theme = enumOr(s.str("theme"), ThemeMode.SYSTEM),
            ),
            privacy = PrivacySettings(
                cookiePolicy = enumOr(pr.str("cookiePolicy"), CookiePolicy.BLOCK_THIRD_PARTY),
                httpsFirst = pr.optBoolean("httpsFirst", true),
                popupPolicy = enumOr(pr.str("popupPolicy"), PopupPolicy.BLOCK_UNSOLICITED),
                blockPermissionRequests = pr.optBoolean("blockPermissionRequests", false),
            ),
            protection = ProtectionSettings(
                mode = enumOr(pt.str("mode"), ProtectionMode.STANDARD),
                customCosmetic = pt.optBoolean("customCosmetic", true),
                customGenericCosmetic = pt.optBoolean("customGenericCosmetic", false),
                allowlist = allow,
                userRules = pt.optString("userRules", "").take(MAX_RULES_CHARS),
                totalBlocked = 0,
                autoUpdateLists = pt.optBoolean("autoUpdateLists", true),
            ),
            bookmarks = o.optJSONArray("bookmarks").objects().mapNotNull {
                val url = it.str("url")
                if (!isWebUrl(url)) null else BackupBookmark(it.str("title").take(300).ifEmpty { url }, url, it.optLong("createdAt", 0))
            },
            lists = o.optJSONArray("filterLists").objects().mapNotNull {
                val url = it.str("url")
                if (!url.startsWith("https://", true)) null
                else BackupList(it.str("name").take(100).ifEmpty { url }, url, it.optBoolean("enabled", true), it.optBoolean("builtIn", false))
            },
            permissions = o.optJSONArray("sitePermissions").objects().mapNotNull {
                val origin = it.str("origin").lowercase()
                val feature = it.str("feature")
                if (!origin.startsWith("https://") || origin.length > 300 || feature !in features) null
                else BackupPermission(origin, feature, it.optBoolean("allowed", false))
            },
        )
    }

    private fun JSONObject.str(key: String): String = optString(key, "").take(MAX_STR)

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        val out = ArrayList<JSONObject>()
        for (i in 0 until minOf(length(), MAX_ITEMS)) optJSONObject(i)?.let { out.add(it) }
        return out
    }

    private fun isWebUrl(u: String) = u.length <= 4096 && (u.startsWith("https://", true) || u.startsWith("http://", true))

    private inline fun <reified T : Enum<T>> enumOr(name: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
