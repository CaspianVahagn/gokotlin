// a value class is a named Go type of its property: no struct, no pointer
value class UserId(val raw: String) {
    init { println("make " + raw) }
    fun shout(): String = raw + "!"
}

// a value class that implements an interface passes as an interface value
interface Labeled {
    fun label(): String
}

value class Tag(val s: String) : Labeled {
    override fun label() = "#" + s
}

value class Meters(val v: Int)

fun describe(u: UserId): String = "user " + u.shout()

fun describe(s: String): String = "text " + s

fun main() {
    val u = UserId("ann")
    println(u.raw)
    println(describe(u))
    println(describe("plain"))
    println(u == UserId("ann"))
    println(u == UserId("bo"))
    println(u)
    val byId = mapOf(UserId("a") to 1, UserId("b") to 2)
    println(byId[UserId("b")])
    println(byId[UserId("c")])
    val l: Labeled = Tag("x")
    println(l.label())
    val m = Meters(5)
    println(m.v + 1)
    val maybe: UserId? = null
    println(maybe == null)
    val some: UserId? = UserId("zed")
    println(some == UserId("zed"))
}
