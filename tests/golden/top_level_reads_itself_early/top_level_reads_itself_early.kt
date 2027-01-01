// P-879: initialisers that really read themselves, or each other, while they run: the value is 0, false or null then, as on the JVM.
val x: Int = f() + 1
fun f() = x

val first: Int = viaSecond() + 1
val second: Int = viaFirst() + 1
fun viaSecond() = second
fun viaFirst() = first

val names: List<String>? = load()
fun load(): List<String>? = if (names == null) listOf("a") else names

val flag: Boolean = !seen()
fun seen() = flag


class Route(val path: String, val run: (String) -> String)
class Router {
    val routes = mutableListOf<Route>()
    fun get(path: String, run: (String) -> String) { routes.add(Route(path, run)) }
    fun handle(path: String): String = routes.first { it.path == path }.run(path)
}
fun router(block: Router.() -> Unit): Router { val r = Router(); r.block(); return r }
val app: Router = router {
    get("/") { path -> "home " + links() + path }
    get("/n") { _ -> app.routes.size.toString() }
}
fun links() = app.routes.joinToString(",") { it.path }
val rendered = app.handle("/")

fun main() {
    println("$x $first $second $names $flag")
    println(rendered + app.handle("/n"))
}
