import go.context.*
import go.net.http.newRequest
import go.net.http.proxyFromEnvironment
import go.net.url.parse
import go.net.url.parseResult
import go.os.open
import go.time.Second

// P-160 (GK-025, ADR-0048): the value of a Go `(T, error)` result is non-null (a failure is thrown) and the context constructors are non-null by default:
// no `!!`; the call checks the Go value of a `(T, error)` (`rt.NonNil`), so a nil would be a NullPointerException here, not later; the built-in context constructors are trusted (P-320). The fResult twin keeps `T?`.
fun main() {
    val u = parse("https://example.com/a?b=c")
    println(u.host + u.path)
    val req = newRequest("GET", "http://localhost/", null)
    println(req.method)
    val ctx = background()
    val (child, cancel) = withCancel(ctx)
    println(child.err() == null)
    cancel()
    println(child.err()?.message)
    val timed = withTimeout(ctx, Second)
    timed.second()
    println(timed.first.err()?.message)
    // the twin: Result<URL?>
    val bad = parseResult(":")
    println(bad.isFailure)
    println(parseResult("/x").getOrNull()?.path)
    // the doc of ProxyFromEnvironment says that the URL is nil without an error (localhost is never proxied): it stays nullable
    println(proxyFromEnvironment(req) == null)
    try {
        open("/nonexistent/gokotlin")
    } catch (e: GoError) {
        println("open failed")
    }
}
