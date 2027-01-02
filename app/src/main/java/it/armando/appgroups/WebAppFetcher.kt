package it.armando.appgroups

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.security.MessageDigest
import kotlin.math.roundToInt

/** Site info and icon lookup for the web apps added to a group by URL. */
object WebAppFetcher {
    private const val MAX_PAGE_BYTES = 256L * 1024
    private const val MAX_ICON_BYTES = 1L * 1024 * 1024
    private const val TIMEOUT_MS = 10_000
    private const val USER_AGENT = "AppGroups"
    private const val MIN_ICON_SIDE = 48
    private const val STORED_ICON_SIDE = 192

    /** Stable file and backup key for a web app icon. */
    fun webIconHash(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
            .take(16)

    /** Accepts what the user typed: adds https:// when the scheme is missing, rejects anything but http(s). */
    fun normalizeUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(trimmed)
        if (hasScheme && !trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        val withScheme = if (hasScheme) trimmed else "https://$trimmed"
        val parsed = runCatching { URL(withScheme) }.getOrNull() ?: return null
        if (parsed.protocol !in setOf("http", "https")) return null
        if (parsed.host.isNullOrEmpty()) return null
        return parsed.toString()
    }

    class Fetched(val title: String?, val iconPng: ByteArray?)

    /** What could be learned from a page: its title and the manifest/icon links, resolved against [baseUrl]. */
    data class SiteInfo(val title: String?, val manifestUrl: String?, val iconUrls: List<String>)

    fun extractLinks(html: String, baseUrl: URL): SiteInfo {
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.let(::unescapeEntities)?.takeIf { it.isNotBlank() }
        var manifest: String? = null
        val icons = mutableListOf<String>()
        Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).forEach { match ->
            val attrs = match.value.attrMap()
            val rel = attrs["rel"]?.lowercase() ?: return@forEach
            val href = attrs["href"]?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            val resolved = runCatching { URL(baseUrl, href).toString() }.getOrNull() ?: return@forEach
            when {
                rel == "manifest" -> manifest = manifest ?: resolved
                rel.contains("icon") -> icons += resolved // "icon", "shortcut icon", "apple-touch-icon"
            }
        }
        return SiteInfo(title, manifest, icons.distinct())
    }

    /** Picks the icon of a web app manifest closest to a good tile size (192 or a bit more, huge icons last). */
    fun pickManifestIcon(manifest: JSONObject, manifestUrl: URL): String? {
        val icons = manifest.optJSONArray("icons") ?: return null
        var best: String? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until icons.length()) {
            val icon = icons.optJSONObject(i) ?: continue
            val src = icon.optString("src").trim().takeIf { it.isNotEmpty() } ?: continue
            val resolved = runCatching { URL(manifestUrl, src).toString() }.getOrNull() ?: continue
            val size = icon.optString("sizes").split(Regex("[\\sxX]+"))
                .mapNotNull { it.toIntOrNull() }
                .maxOrNull() ?: 0
            val score = if (size >= 192) 2000 - size else size
            if (score > bestScore) {
                bestScore = score
                best = resolved
            }
        }
        return best
    }

    /** Fetches a page by URL, returning the title and the best icon found (manifest, then link tags, then /favicon.ico). */
    suspend fun fetch(input: String): Fetched? = withContext(Dispatchers.IO) {
        runCatching {
            val start = URL(normalizeUrl(input) ?: throw IOException("invalid url"))
            val page = download(start, MAX_PAGE_BYTES)
            val info = extractLinks(String(page.bytes, charset(page.charset)), page.url)

            val iconCandidates = buildList {
                info.manifestUrl?.let { manifestUrl ->
                    add(manifestUrl)
                    // The manifest is only useful for its icon list; add the entries it declares, best first.
                    runCatching {
                        val body = download(URL(manifestUrl), MAX_ICON_BYTES)
                        val manifest = JSONObject(String(body.bytes, charset(body.charset)))
                        pickManifestIcon(manifest, URL(manifestUrl))
                    }.getOrNull()?.let { add(it) }
                }
                addAll(info.iconUrls)
                add(URL(page.url, "/favicon.ico").toString())
            }
            val bitmap = iconCandidates.firstNotNullOfOrNull { candidate ->
                runCatching { decodeIcon(download(URL(candidate), MAX_ICON_BYTES).bytes) }.getOrNull()
            }
            Fetched(info.title, bitmap?.let(::toStoredPng))
        }.getOrNull()
    }

    /** The bitmap shown for a web app entry: the stored PNG, or a letter tile when it is missing. */
    fun entryIcon(context: Context, ref: AppRef): ImageBitmap {
        val stored = ref.url?.let { GroupRepository(context.applicationContext).webIconBitmap(it) }
        if (stored != null) return stored.asImageBitmap()
        val color = if (ref.color == 0) SymbolIcons.colors.first() else ref.color
        return letterAvatar(ref.label.ifBlank { "W" }, color, STORED_ICON_SIDE).asImageBitmap()
    }

    /** Fallback shown when no icon file is available: the first letter of the label on the chosen colour. */
    fun letterAvatar(label: String, color: Int, sizePx: Int): Bitmap {
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        canvas.drawColor(color)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = android.graphics.Color.WHITE
            textSize = sizePx * 0.45f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val letter = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "#"
        canvas.drawText(letter, sizePx / 2f, sizePx / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
        return bitmap
    }

    /** Re-encodes an icon as a PNG capped at [STORED_ICON_SIDE]. */
    fun toStoredPng(bitmap: Bitmap): ByteArray {
        val scale = maxOf(bitmap.width, bitmap.height)
        val factor = if (scale > STORED_ICON_SIDE) STORED_ICON_SIDE.toFloat() / scale else 1f
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * factor).roundToInt().coerceAtLeast(1),
            (bitmap.height * factor).roundToInt().coerceAtLeast(1),
            true,
        )
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** Opens a web app with the system resolver: the installed web app if there is one, otherwise the browser. */
    fun openUrl(context: Context, url: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.isSuccess

    private class Response(val bytes: ByteArray, val charset: String?, val url: URL)

    private fun download(url: URL, limit: Long): Response {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            val charset = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE)
                .find(connection.contentType ?: "")?.groupValues?.get(1)
            val bytes = UpdateChecker.readLimited(connection.inputStream, limit)
            return Response(bytes, charset, connection.url)
        } finally {
            connection.disconnect()
        }
    }

    /** Skips anything unreadable (e.g. ICO) or too small to look good on a launcher icon. */
    private fun decodeIcon(bytes: ByteArray): Bitmap? {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return bitmap.takeIf { it.width >= MIN_ICON_SIDE && it.height >= MIN_ICON_SIDE }
    }

    private fun charset(name: String?): Charset =
        name?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8

    private fun unescapeEntities(value: String): String = value.trim()
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    private fun String.attrMap(): Map<String, String> =
        Regex("\\b(\\w+)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)").findAll(this)
            .map { match ->
                val key = match.groupValues[1].lowercase()
                val raw = match.groupValues[2]
                val value =
                    if (raw.length >= 2 && raw.first() == raw.last() && (raw.first() == '"' || raw.first() == '\'')) {
                        raw.substring(1, raw.length - 1)
                    } else {
                        raw
                    }
                key to value
            }
            .toMap()
}
