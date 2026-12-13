import go.net.http.Request
import go.net.http.httptest.newRequest
import gokotlin.http.query

// P-262 (GK-101): an entry of a map literal whose value is an inline call with a local (a block in IR) keeps the entries before it `a to b` literals: their keys and
// values are spilled one by one where Kotlin's order needs it (key before value, left to right), never as a Pair; constants and pure reads need no temporary

// the three functions of GK-101: gokotlin.http's Request.query is an inline extension whose body has a local (`val q = url.query()`)
fun map2(r: Request): Map<String, String?> = mapOf("a" to "x", "env" to r.query("env"))
fun map2b(r: Request): Map<String, String?> = mapOf("env" to r.query("env"), "a" to "x")
fun map1(r: Request): Map<String, String?> = mapOf("env" to r.query("env"))

@Suppress("NOTHING_TO_INLINE")
inline fun q(s: String): String {
    val t = s.trim()
    return t + "!"
}

fun first(r: String) = mapOf("q" to q(r), "b" to "y", "c" to "z")
fun middle(r: String) = mapOf("a" to "x", "q" to q(r), "c" to "z")
fun last(r: String) = mapOf("a" to "x", "b" to "y", "q" to q(r))

// the inline call as the key of a later entry
fun inlineKey(r: String) = mapOf("a" to "x", q(r) to "y")

fun log(s: String): String {
    println("eval $s")
    return s
}

// entries with side effects before the inline call: the order of the output is Kotlin's (k1, v1, k2, then q's body, then v3)
fun ordered(r: String) = mapOf(log("k1") to log("v1"), log("k2") to q(r), "k3" to log("v3"))

// the same for a MutableMap
fun mutable(r: String): MutableMap<String, String> {
    val m = mutableMapOf("a" to log("x"), "q" to q(r))
    m["z"] = "w"
    return m
}

inline fun <T> twice(f: () -> T): T {
    val first = f()
    println("first $first")
    return f()
}

// a `var` that a later entry's inline block assigns is read before it: the value of the first entry is 0
fun counted(): Map<String, Int> {
    var n = 0
    return mapOf("before" to n, "after" to twice { n++; n })
}

data class Key(val id: Int)

// a data class key (the map's key struct) before the inline call
fun keyed(r: String): Map<Key, String> = mapOf(Key(1) to "one", Key(2) to q(r))

fun <V> show(m: Map<String, V>, vararg keys: String) {
    val parts = mutableListOf<String>()
    for (k in keys) parts.add("$k=${m[k]}")
    println("${m.size} ${parts.joinToString(", ")}")
}

fun main() {
    val r = newRequest("GET", "/run?env=prod&x=1", null)
    show(map2(r), "a", "env")
    show(map2b(r), "a", "env")
    show(map1(r), "env")
    show(map2(newRequest("GET", "/run", null)), "a", "env")
    show(first(" hi "), "q", "b", "c")
    show(middle(" hi "), "a", "q", "c")
    show(last(" hi "), "a", "b", "q")
    show(inlineKey(" k "), "a", "k!")
    show(ordered(" v2 "), "k1", "k2", "k3")
    show(mutable(" m "), "a", "q", "z")
    val c = counted()
    println("${c["before"]} ${c["after"]}")
    val k = keyed(" two ")
    println("${k.size} ${k[Key(1)]} ${k[Key(2)]}")
}
