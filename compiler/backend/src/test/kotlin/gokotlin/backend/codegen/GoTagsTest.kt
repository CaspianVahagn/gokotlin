package gokotlin.backend.codegen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GoTagsTest {
    private fun key(k: String, name: String = "", vararg o: String, naming: TagNaming = TagNaming.AsWritten, skip: Boolean = false, bare: Boolean = false) =
        KeySpec(k, name, o.toList(), naming, skip, bare)

    @Test
    fun `words split at case changes, acronyms, digits and separators`() {
        assertEquals(listOf("listen", "Addr"), GoTagText.words("listenAddr"))
        assertEquals(listOf("http", "URL"), GoTagText.words("httpURL"))
        assertEquals(listOf("HTTP", "Server"), GoTagText.words("HTTPServer"))
        assertEquals(listOf("utf8", "Name"), GoTagText.words("utf8Name"))
        assertEquals(listOf("user", "ID"), GoTagText.words("userID"))
        assertEquals(listOf("a", "b", "c"), GoTagText.words("a_b-c"))
        assertEquals(listOf("id"), GoTagText.words("id"))
    }

    @Test
    fun `naming policies`() {
        val cases = mapOf(
            "listenAddr" to listOf("listenAddr", "listen_addr", "listen-addr", "ListenAddr", "listenaddr"),
            "httpURL" to listOf("httpURL", "http_url", "http-url", "HttpUrl", "httpurl"),
            "id" to listOf("id", "id", "id", "Id", "id"),
            "HTTPServer" to listOf("HTTPServer", "http_server", "http-server", "HttpServer", "httpserver"),
        )
        for ((name, want) in cases) for ((i, n) in TagNaming.entries.withIndex()) assertEquals(want[i], GoTagText.convert(name, n), "$name as $n")
    }

    @Test
    fun `value is the name with the options, dash for skip, rules joined`() {
        assertEquals("id", GoTagText.value(key("json", "id"), "x"))
        assertEquals("x", GoTagText.value(key("json"), "x"))
        assertEquals("title,omitempty", GoTagText.value(key("json", "title", "omitempty"), "x"))
        assertEquals("-", GoTagText.value(key("json", "id", skip = true), "x"))
        assertEquals("required,min=1", GoTagText.value(key("binding", "", "required", "min=1", bare = true), "x"))
        assertEquals("my_prop,omitempty", GoTagText.value(key("json", "", "omitempty", naming = TagNaming.SnakeCase), "myProp"))
    }

    @Test
    fun `render escapes quotes and backslashes and keeps source order`() {
        val items = listOf(TagItem.Key(key("json", "a\"b\\c")), TagItem.Key(key("db", "x")), TagItem.Raw("custom:\"raw\""))
        assertEquals("json:\"a\\\"b\\\\c\" db:\"x\" custom:\"raw\"", GoTagText.render("p", emptyList(), items))
    }

    @Test
    fun `class keys come first, a property key overrides in place, property-only keys follow`() {
        val cls = listOf(key("json", naming = TagNaming.SnakeCase), key("yaml", naming = TagNaming.SnakeCase))
        val items = listOf(TagItem.Key(key("db", "d")), TagItem.Key(key("json", "port")))
        assertEquals("json:\"port\" yaml:\"port_number\" db:\"d\"", GoTagText.render("portNumber", cls, items))
        assertEquals("json:\"port_number\" yaml:\"port_number\"", GoTagText.render("portNumber", cls, emptyList()))
        assertEquals("", GoTagText.render("p", emptyList(), emptyList()))
    }

    @Test
    fun `a property tag without a name keeps the class's naming and brings its options (P-446, NG-007)`() {
        val cls = listOf(key("json", naming = TagNaming.SnakeCase))
        assertEquals("json:\"client_id,omitempty\"", GoTagText.render("clientId", cls, listOf(TagItem.Key(KeySpec("json", options = listOf("omitempty"))))))
        assertEquals("json:\"id\"", GoTagText.render("clientId", cls, listOf(TagItem.Key(key("json", "id")))))
        assertEquals("json:\"-\"", GoTagText.render("clientId", cls, listOf(TagItem.Key(KeySpec("json", skip = true)))))
    }

    @Test
    fun `tag keys`() {
        assertTrue(GoTagText.isValidKey("json"))
        assertFalse(GoTagText.isValidKey(""))
        assertFalse(GoTagText.isValidKey("json:\"id\""))
        assertFalse(GoTagText.isValidKey("a b"))
    }
}
