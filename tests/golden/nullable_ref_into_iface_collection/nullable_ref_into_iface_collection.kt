// P-225 (Q572): a nullable class reference (`t: Tag?`, not a type parameter) given to an element-taking operation of a collection whose element is an interface of
// the program (`MutableList<Named?>`, `MutableMap<String, Named?>`, an open class `Shape?`) is the nil interface for null, as a local, an
// argument and a list literal are: Go would store the typed nil `(*Tag)(nil)`, which is != nil (`rt.IfaceOrNil[Named](t)`). A non-null one is stored as it is.
interface Named {
    fun name(): String
}

class Tag(val s: String) : Named {
    override fun name(): String = s
}

open class Shape

class Sq : Shape()

fun takeNamed(n: Named?): String = if (n == null) "null" else "named"

fun takeShape(s: Shape?): String = if (s == null) "null" else if (s is Sq) "sq" else "shape"

fun listOps(t: Tag?): String {
    val xs = mutableListOf<Named?>()
    xs.add(t)
    xs.add(Tag("a"))
    val first = takeNamed(xs[0])
    xs[1] = t
    val second = takeNamed(xs[1])
    xs.set(1, Tag("b"))
    xs.set(0, t)
    xs.add(0, t)
    return first + " " + second + " " + takeNamed(xs[0]) + " " + takeNamed(xs[1]) + " " + takeNamed(xs[2]) + " " + xs.contains(t) + " " + xs.indexOf(t)
}

fun mapOps(t: Tag?): String {
    val m = mutableMapOf<String, Named?>()
    m["k"] = t
    m.put("j", t)
    return takeNamed(m["k"]) + " " + takeNamed(m["j"]) + " " + takeNamed(m.getOrDefault("x", t))
}

fun others(t: Tag?): String {
    val xs = mutableListOf<Named?>(Tag("a"), Tag("b"))
    xs.addAll(listOf(t))
    xs.remove(t)
    val m = mutableMapOf<String, Named?>()
    val g = m.getOrPut("k") { t }
    val arr = arrayOfNulls<Named>(2)
    arr[0] = t
    val filled = arrayOf<Named?>(Tag("x"), Tag("y"))
    filled.fill(t)
    filled.set(1, t)
    return takeNamed(xs[1]) + " " + xs.size + " " + xs.lastIndexOf(t) + " " + takeNamed(g) + " " + takeNamed(m["k"]) + " " + takeNamed(arr[0]) + " " + takeNamed(filled[0]) + " " + takeNamed(filled[1])
}

fun shapes(q: Sq?): String {
    val xs = mutableListOf<Shape?>()
    xs.add(q)
    val m = mutableMapOf<Int, Shape?>()
    m[1] = q
    return takeShape(xs[0]) + " " + takeShape(m[1])
}

fun main() {
    println(listOps(null))
    println(listOps(Tag("t")))
    println(mapOps(null))
    println(mapOps(Tag("t")))
    println(others(null))
    println(others(Tag("t")))
    println(shapes(null))
    println(shapes(Sq()))
}
