import gokotlin.concurrent.background
import gokotlin.concurrent.group
import gokotlin.http.*

// P-162: the names that moved. `5.seconds` with gokotlin.http alone (the durations are gokotlin.concurrent's), and `background()` without go.context (gokotlin.concurrent
// has no copy any more), are unresolved, also in an import by name; the error names the import.
fun main() {
    val srv = server(":8080") { readTimeout = 5.seconds }
    val ctx = background()
    group(ctx) { }
    println(srv.addr)
}
