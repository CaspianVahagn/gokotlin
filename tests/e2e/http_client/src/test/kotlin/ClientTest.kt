package api

import gokotlin.concurrent.*
import gokotlin.http.*
import gokotlin.httptest.*
import go.testing.T
import kotlin.test.*

// P-292: the client of gokotlin.http against an httptest server (P-277, P-285).
class ClientTest {
    @Test
    fun textGet(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        assertEquals("hello", c.get("/hello"))
    }

    @Test
    fun postText(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        assertEquals("text/plain; charset=utf-8|ping", c.post("/echo", "ping"))
        assertEquals("application/x-custom|ping", c.post("/echo", "ping", "application/x-custom"))
    }

    @Test
    fun jsonIntoClass(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        val u = c.get("/users/7", User())
        assertEquals(7, u.id)
        assertEquals("user-7", u.name)
        // a property that the JSON does not mention keeps the default of the target
        assertEquals("anonymous", c.get("/partial", User()).name)
    }

    @Test
    fun jsonIntoMapAndList(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        val m = c.get("/stats", mapOf<String, Any?>())
        assertEquals(true, m["ok"])
        assertEquals(2, c.get("/users", listOf<User>()).size)
    }

    @Test
    fun postJson(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        val u = c.postJson("/users", User(9, "nine"), User())
        assertEquals("nine", u.name)
        assertEquals("""{"id":9,"name":"nine"}""", c.postJson("/users", User(9, "nine")).trim())
    }

    @Test
    fun statusErrors(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        try {
            c.get("/missing")
            fail("expected a 404")
        } catch (e: GoError) {
            assertEquals(404, e.httpStatus)
            assertTrue(e.message!!.contains("404"))
        }
        val failing = t.testServer(server { routes { get("/boom") { w, _ -> w.text("kaput", 500) } } }.handler!!)
        try {
            client { baseUrl = failing.url }.get("/boom", User())
            fail("expected a 500")
        } catch (e: GoError) {
            assertEquals(500, e.httpStatus)
            assertEquals("kaput", e.httpBody)
        }
    }

    @Test
    fun baseUrlJoining(t: T) {
        val url = t.testServer(backend()).url
        assertEquals("hello", client { baseUrl = url }.get("/hello"))
        assertEquals("hello", client { baseUrl = url + "/" }.get("/hello"))
        assertEquals("hello", client { baseUrl = url + "/" }.get("hello"))
        assertEquals("hello", client { }.get(url + "/hello"))
    }

    @Test
    fun timeoutIsNotAStatus(t: T) {
        val c = client {
            baseUrl = t.testServer(backend()).url
            timeout = 50.milliseconds
        }
        try {
            c.get("/slow")
            fail("expected a timeout")
        } catch (e: GoError) {
            assertNull(e.httpStatus)
        }
    }

    @Test
    fun contextForm(t: T) {
        val c = client { baseUrl = t.testServer(backend()).url }
        val (ctx, cancel) = go.context.background().withTimeout(50.milliseconds)
        try {
            c.get(ctx, "/slow")
            fail("expected the context to end the request")
        } catch (e: GoError) {
            assertNull(e.httpStatus)
        } finally {
            cancel()
        }
        assertEquals("hello", c.get(go.context.background(), "/hello"))
    }
}
