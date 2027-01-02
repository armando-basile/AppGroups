package it.armando.appgroups

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class AppRef(
    val pkg: String,
    val cls: String,
    val user: Long,
    /** Non-null for web apps: the entry points to a URL instead of an installed activity. */
    val url: String? = null,
    val label: String = "",
    val symbol: String = "",
    val color: Int = 0,
) {
    val isWeb get() = url != null

    /** Stable string used for list keys and dedup; [encode] is only the legacy serialization of an app entry. */
    val stableKey get() = if (isWeb) "web|$url" else encode()

    fun encode() = "$pkg|$cls|$user"

    /** The value stored in a group's apps array: the legacy string for apps, a JSON object for web apps. */
    fun toEntryValue(): Any =
        if (isWeb) {
            JSONObject()
                .put("url", url)
                .put("label", label)
                .put("symbol", symbol)
                .put("color", color)
        } else {
            encode()
        }

    companion object {
        fun decode(value: String): AppRef? {
            val parts = value.split("|")
            if (parts.size != 3) return null
            return AppRef(parts[0], parts[1], parts[2].toLongOrNull() ?: return null)
        }

        /** Reads one entry of a group's apps array: the legacy string or a web-app object; unknown shapes are dropped. */
        fun fromEntryValue(value: Any?): AppRef? = when (value) {
            is String -> decode(value)
            is JSONObject -> runCatching {
                AppRef(
                    pkg = "",
                    cls = "",
                    user = 0,
                    url = value.getString("url"),
                    label = value.optString("label"),
                    symbol = value.optString("symbol"),
                    color = value.optInt("color", 0),
                )
            }.getOrNull()
            else -> null
        }
    }
}

enum class IconKind { APP, SYMBOL }

data class Group(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val iconKind: IconKind = IconKind.SYMBOL,
    val iconApp: AppRef? = null,
    val symbol: String = SymbolIcons.default,
    val color: Int = SymbolIcons.colors.first(),
    val apps: List<AppRef> = emptyList(),
) {
    val shortcutId get() = "group_$id"

    fun toJson() = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("iconKind", iconKind.name)
        put("iconApp", iconApp?.encode())
        put("symbol", symbol)
        put("color", color)
        put("apps", JSONArray(apps.map { it.toEntryValue() }))
    }

    companion object {
        fun fromJson(o: JSONObject): Group {
            val apps = o.getJSONArray("apps")
            return Group(
                id = o.getString("id"),
                label = o.getString("label"),
                iconKind = IconKind.valueOf(o.getString("iconKind")),
                iconApp = o.optString("iconApp").takeIf { it.isNotEmpty() }?.let(AppRef::decode),
                symbol = o.getString("symbol"),
                color = o.getInt("color"),
                apps = (0 until apps.length()).mapNotNull { AppRef.fromEntryValue(apps.get(it)) },
            )
        }
    }
}

data class WidgetStyle(
    val iconDp: Int = 56,
    val textSp: Float = 14.5f,
    val lightText: Boolean = true,
    /** Sizes the label in dp instead of sp, so it does not follow the system font size (like launcher labels). */
    val ignoreFontScale: Boolean = true,
)

data class PopupSettings(val columns: Int = 4, val rows: Int = 4) {
    companion object {
        val options = listOf(3, 4, 5)
    }
}

class GroupRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("groups", Context.MODE_PRIVATE)
    private val iconDir = File(context.applicationContext.filesDir, "icons").apply { mkdirs() }
    // Kept separate from [iconDir]: replaceAll deletes every file there that is not a group id.
    private val webIconDir = File(context.applicationContext.filesDir, "webicons").apply { mkdirs() }
    private val widgetPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun all(): List<Group> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull {
            runCatching { Group.fromJson(array.getJSONObject(it)) }.getOrNull()
        }
    }

    fun get(id: String) = all().firstOrNull { it.id == id }

    fun save(group: Group, icon: Bitmap) {
        val groups = all().toMutableList()
        val index = groups.indexOfFirst { it.id == group.id }
        if (index >= 0) groups[index] = group else groups.add(group)
        iconFile(group.id).outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
        write(groups)
    }

    fun delete(id: String) {
        write(all().filterNot { it.id == id })
        iconFile(id).delete()
    }

    fun iconBitmap(id: String): Bitmap? =
        iconFile(id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    fun iconPng(id: String): ByteArray? = iconFile(id).takeIf { it.exists() }?.readBytes()

    /** Icons of the web apps in the groups, keyed by URL hash. */
    fun saveWebIcon(url: String, png: ByteArray) = webIconFile(url).writeBytes(png)

    fun webIconPng(url: String): ByteArray? = webIconFile(url).takeIf { it.exists() }?.readBytes()

    fun webIconBitmap(url: String): Bitmap? =
        webIconPng(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    /** Replaces every group and icon with the given ones. Callers must validate ids and PNG data beforehand. */
    fun replaceAll(groups: List<Group>, icons: Map<String, ByteArray>, webIcons: Map<String, ByteArray> = emptyMap()) {
        icons.forEach { (id, png) -> iconFile(id).writeBytes(png) }
        webIcons.forEach { (hash, png) -> File(webIconDir, "$hash.png").writeBytes(png) }
        val keep = groups.map { it.id }.toSet()
        iconDir.listFiles()?.filter { it.nameWithoutExtension !in keep }?.forEach { it.delete() }
        write(groups)
    }

    fun widgetGroupId(widgetId: Int): String? = widgetPrefs.getString("w_$widgetId", null)

    fun setWidgetGroup(widgetId: Int, groupId: String) {
        widgetPrefs.edit().putString("w_$widgetId", groupId).apply()
    }

    fun removeWidgets(widgetIds: IntArray) {
        widgetPrefs.edit().apply { widgetIds.forEach { remove("w_$it") } }.apply()
    }

    fun widgetStyle() = WidgetStyle(
        iconDp = widgetPrefs.getInt("style_icon_dp", WidgetStyle().iconDp),
        textSp = widgetPrefs.getFloat("style_text_sp", WidgetStyle().textSp),
        lightText = widgetPrefs.getBoolean("style_light_text", WidgetStyle().lightText),
        ignoreFontScale = widgetPrefs.getBoolean("style_ignore_font_scale", WidgetStyle().ignoreFontScale),
    )

    fun popupSettings() = PopupSettings(
        columns = widgetPrefs.getInt("popup_columns", PopupSettings().columns),
        rows = widgetPrefs.getInt("popup_rows", PopupSettings().rows),
    )

    fun savePopupSettings(settings: PopupSettings) {
        widgetPrefs.edit()
            .putInt("popup_columns", settings.columns)
            .putInt("popup_rows", settings.rows)
            .apply()
    }

    fun saveWidgetStyle(style: WidgetStyle) {
        widgetPrefs.edit()
            .putInt("style_icon_dp", style.iconDp)
            .putFloat("style_text_sp", style.textSp)
            .putBoolean("style_light_text", style.lightText)
            .putBoolean("style_ignore_font_scale", style.ignoreFontScale)
            .apply()
    }

    private fun iconFile(id: String) = File(iconDir, "$id.png")

    private fun webIconFile(url: String) = File(webIconDir, "${WebAppFetcher.webIconHash(url)}.png")

    private fun write(groups: List<Group>) {
        val array = JSONArray(groups.map { it.toJson() })
        prefs.edit().putString(KEY, array.toString()).apply()
        // Sweep icons of web apps that are no longer in any group.
        val referenced = groups.flatMap { g -> g.apps.filter { it.isWeb }.mapNotNull { it.url?.let(WebAppFetcher::webIconHash) } }.toSet()
        webIconDir.listFiles()?.filter { it.nameWithoutExtension !in referenced }?.forEach { it.delete() }
    }

    private companion object {
        const val KEY = "groups_json"
    }
}
