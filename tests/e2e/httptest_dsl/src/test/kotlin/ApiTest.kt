package api

import go.net.http.defaultClient
import gokotlin.httptest.*
import kotlin.test.*

// P-277: the handler of Api.kt called in-process (serve, serveJson) and over a real loopback server (withTestServer).
class ApiTest {
    @Test
    fun getWithoutBody() {
        val rec = notes().serve("GET", "/notes/7") { header.set("Authorization", "Bearer t") }
        assertEquals(200, rec.code)
        assertEquals("note 7", rec.bodyText())
    }

    @Test
    fun middlewareRejects() {
        val rec = notes().serve("GET", "/notes/7")
        assertEquals(401, rec.code)
        assertEquals("unauthorized", rec.bodyText())
    }

    @Test
    fun serveJsonRoundTrip() {
        val rec = notes().serveJson("POST", "/notes", mapOf("text" to "hi")) { header.set("Authorization", "x") }
        assertEquals(201, rec.code)
        assertEquals("application/json", rec.header().get("Content-Type"))
        assertEquals("""{"text":"hi"}""", rec.bodyText().trim())
    }

    @Test
    fun serveWithBody() {
        val rec = notes().serve("POST", "/notes", """{"text":"raw"}""") { header.set("Authorization", "x") }
        assertEquals(201, rec.code)
        assertEquals("""{"text":"raw"}""", rec.bodyText().trim())
    }

    @Test
    fun testServer() {
        val text = withTestServer(notes()) { srv ->
            val req = go.net.http.newRequest("GET", srv.url + "/notes/9", null)
            req.header.set("Authorization", "x")
            defaultClient!!.`do`(req).bodyText()
        }
        assertEquals("note 9", text)
    }
}
