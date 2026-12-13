// P-285: gokotlin.testing `t.subtest` (rt.Subtest: a failing or panicking subtest fails only itself), a table test as a `for`, and gokotlin.httptest `t.testServer` (closed by t.Cleanup)
import go.net.http.Handler
import go.net.http.defaultClient
import go.testing.T
import gokotlin.http.*
import gokotlin.httptest.*
import gokotlin.testing.*
import kotlin.test.*

data class Case(val name: String, val input: Int, val want: Int)

@Test
fun table(t: T) {
    for (c in listOf(Case("two", 2, 4), Case("wrong", 3, 7), Case("boom", 4, 8))) {
        t.subtest(c.name) { st ->
            if (c.name == "boom") error("exploded")
            assertEquals(c.want, double(c.input))
        }
    }
}

fun app(): Handler = newServeMux {
    get("/hello/{name}") { w, r -> w.text("Hello ${r.pathValue("name")}") }
}

@Test
fun server(t: T) {
    val srv = t.testServer(app())
    val resp = defaultClient!!.get(srv.url + "/hello/Test")
    assertEquals("Hello Test", resp.bodyText())
}
