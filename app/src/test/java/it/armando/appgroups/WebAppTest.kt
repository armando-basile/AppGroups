package it.armando.appgroups

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class WebAppTest {

    // --- Serialization ---

    @Test
    fun `group with a web app survives a toJson-fromJson round trip`() {
        val group = Group(
            id = "g1",
            label = "News",
            apps = listOf(
                AppRef("com.example.reader", "com.example.reader.MainActivity", 0),
                AppRef(pkg = "", cls = "", user = 0, url = "https://example.com/", label = "Example", symbol = "web", color = -10506888),
            ),
        )
        val parsed = Group.fromJson(group.toJson())
        assertEquals(group, parsed)
        assertTrue(parsed.apps[1].isWeb)
        assertEquals("Example", parsed.apps[1].label)
    }

    @Test
    fun `legacy groups with string entries still load`() {
        val legacy = JSONObject()
            .put("id", "g2")
            .put("label", "Work")
            .put("iconKind", "SYMBOL")
            .put("symbol", "apps")
            .put("color", -10506888)
            .put("apps", JSONArray().put("com.example.app|com.example.app.Main|0"))
        val group = Group.fromJson(legacy)
        assertEquals(1, group.apps.size)
        assertFalse(group.apps[0].isWeb)
        assertEquals("com.example.app", group.apps[0].pkg)
    }

    @Test
    fun `malformed web entries are dropped without breaking the group`() {
        val json = JSONObject()
            .put("id", "g3")
            .put("label", "x")
            .put("iconKind", "SYMBOL")
            .put("symbol", "apps")
            .put("color", 1)
            .put(
                "apps",
                JSONArray()
                    .put(JSONObject().put("url", "https://good.example/").put("label", "Good"))
                    .put(JSONObject().put("label", "no url"))
                    .put("not a url entry|at all"),
            )
        val group = Group.fromJson(json)
        assertEquals(1, group.apps.size)
        assertEquals("https://good.example/", group.apps[0].url)
    }

    @Test
    fun `stable keys separate web entries from app entries`() {
        val app = AppRef("a.b", "a.b.C", 0)
        val web = AppRef(pkg = "", cls = "", user = 0, url = "https://example.com/")
        assertEquals("a.b|a.b.C|0", app.stableKey)
        assertEquals("web|https://example.com/", web.stableKey)
    }

    // --- URL handling ---

    @Test
    fun `normalizeUrl adds the https scheme and rejects junk`() {
        assertEquals("https://example.com", WebAppFetcher.normalizeUrl(" example.com "))
        assertEquals("https://example.com/page", WebAppFetcher.normalizeUrl("https://example.com/page"))
        assertEquals("http://example.com", WebAppFetcher.normalizeUrl("http://example.com"))
        assertNull(WebAppFetcher.normalizeUrl(""))
        assertNull(WebAppFetcher.normalizeUrl("   "))
        assertNull(WebAppFetcher.normalizeUrl("https://"))
        assertNull(WebAppFetcher.normalizeUrl("ftp://example.com"))
    }

    @Test
    fun `web icon hash is a stable hex string`() {
        assertEquals(WebAppFetcher.webIconHash("https://example.com/"), WebAppFetcher.webIconHash("https://example.com/"))
        assertTrue(WebAppFetcher.webIconHash("https://example.com/").matches(Regex("[a-f0-9]{16}")))
        assertTrue(WebAppFetcher.webIconHash("https://other.example/") != WebAppFetcher.webIconHash("https://example.com/"))
    }

    // --- Page parsing ---

    @Test
    fun `extractLinks finds the title, manifest and icon links`() {
        val html = """
            <html><head>
              <title> Example Site &amp; more </title>
              <meta charset="utf-8">
              <link rel="manifest" href="/static/manifest.json">
              <link rel="apple-touch-icon" sizes="180x180" href='/static/apple-touch-icon.png'>
              <link rel="shortcut icon" href="favicon.ico">
            </head><body>hi</body></html>
        """.trimIndent()
        val base = URL("https://example.com/deep/page")
        val info = WebAppFetcher.extractLinks(html, base)

        assertEquals("Example Site & more", info.title)
        assertEquals("https://example.com/static/manifest.json", info.manifestUrl)
        assertEquals(
            listOf("https://example.com/static/apple-touch-icon.png", "https://example.com/deep/favicon.ico"),
            info.iconUrls,
        )
    }

    @Test
    fun `pickManifestIcon prefers a reasonable tile size and resolves relative paths`() {
        val manifest = JSONObject().put(
            "icons",
            JSONArray()
                .put(JSONObject().put("src", "tiny.png").put("sizes", "48x48"))
                .put(JSONObject().put("src", "big.png").put("sizes", "1024x1024"))
                .put(JSONObject().put("src", "right.png").put("sizes", "192x192"))
                .put(JSONObject().put("src", "vector.svg").put("sizes", "any")),
        )
        val picked = WebAppFetcher.pickManifestIcon(manifest, URL("https://example.com/static/manifest.json"))
        assertEquals("https://example.com/static/right.png", picked)
    }

    @Test
    fun `pickManifestIcon falls back to the largest small icon when nothing reaches 192`() {
        val manifest = JSONObject().put(
            "icons",
            JSONArray()
                .put(JSONObject().put("src", "a.png").put("sizes", "48x48"))
                .put(JSONObject().put("src", "b.png").put("sizes", "96x96")),
        )
        val picked = WebAppFetcher.pickManifestIcon(manifest, URL("https://example.com/manifest.json"))
        assertEquals("https://example.com/b.png", picked)
    }

    @Test
    fun `pickManifestIcon handles a manifest without icons`() {
        assertNull(WebAppFetcher.pickManifestIcon(JSONObject(), URL("https://example.com/manifest.json")))
    }

    // --- Badges ---

    @Test
    fun `web apps contribute nothing to the group badge count`() {
        val counts = mapOf(
            AppBadgeKey("com.a", 0L) to 3,
            AppBadgeKey("com.b", 0L) to 2,
        )
        val group = Group(
            id = "g4",
            label = "Mix",
            apps = listOf(
                AppRef("com.a", "com.a.Main", 0L),
                AppRef(pkg = "", cls = "", user = 0L, url = "https://example.com/", label = "Example"),
                AppRef("com.b", "com.b.Main", 0L),
            ),
        )
        assertEquals(5, groupBadgeCount(group, counts))
        assertEquals(0, groupBadgeCount(group, emptyMap()))
    }
}
