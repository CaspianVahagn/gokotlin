// P-289 (spec 08 section 0.5): `zeroValue<T>()` of a type whose Go zero value is no Kotlin value of it is a diagnostic at the call
import go.net.http.Header

class User(var name: String = "none")

interface Shape

enum class Color { RED, GREEN }

object Registry

fun main() {
    // a class of the program, also nullable: Go would make the object (`new(User)`) without its defaults
    val u = decode<User>("""{"name":"x"}""")
    val n = decode<User?>("null")
    // through a second inline function: reported at this call
    val pair = decodeTwice<User>("{}")
    val s = zeroValue<Shape>()
    val c = decode<Color>("0")
    val o = zeroValue<Registry>()
    // a mutable collection: a nil `*[]E` / a nil map
    val list = decode<MutableList<String>>("[]")
    val map = decode<MutableMap<String, Int>>("{}")
    // nil for a non-null type: Any, a function type, a named Go map type, an array (a Go interface is the frontend's error: an external interface is no reified type argument)
    val a = decode<Any>("1")
    val f = zeroValue<() -> Unit>()
    val h = decode<Header>("{}")
    val bytes = decode<IntArray>("[1]")
    println("$u $n $pair $s $c $o $list $map $a ${bytes.size}")
    println(h.get("a"))
    f()
}

// a reference to the inline function: its Go function has a type parameter, whose zero value is not known
fun reference(): Int {
    val read: (String) -> Int = ::decode
    return read("1")
}
