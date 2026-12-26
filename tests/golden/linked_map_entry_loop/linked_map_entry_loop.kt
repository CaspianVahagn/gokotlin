// P-621: `count()`, `any()`, `none()` of a map without a predicate, and `for (e in map)` / `for (e in map.entries)`. `e.key` and `e.value` are the variables of the `range`; an entry is made only where `e` is
// used as a whole. Kotlin's entry is live: after a write in the body, `e.value` reads the map again.

data class K(val a: Int, val b: String)

class H { var last: Map.Entry<String, Int>? = null }

fun pick(m: Map<String, Int>): Map.Entry<String, Int>? {
    for (e in m) if (e.value > 1) return e
    return null
}
fun pickL(m: LinkedHashMap<String, Int>): Map.Entry<String, Int>? {
    for (e in m) if (e.value > 1) return e
    return null
}

fun total(m: Map<String, Int>): Int {
    var t = 0
    for (e in m) t += e.value
    return t
}
fun totalL(m: LinkedHashMap<String, Int>): Int {
    var t = 0
    for (e in m) t += e.value
    return t
}

fun bump(m: MutableMap<String, Int>) {
    for (e in m) {
        val before = e.value
        m[e.key] = e.value + 10
        println("$before ${e.value}")
        m[e.key] = e.value + 1
        val (k, v) = e
        println("$k $v ${e.component2()}")
    }
}
fun bumpL(m: LinkedHashMap<String, Int>) {
    for (e in m) {
        val before = e.value
        m[e.key] = e.value + 10
        println("$before ${e.value}")
        m[e.key] = e.value + 1
        val (k, v) = e
        println("$k $v ${e.component2()}")
    }
}

fun whole(m: MutableMap<String, Int>) {
    for (e in m.entries) {
        m[e.key] = e.value * 2
        println(e)
        println("${e.key}=${e.value}")
    }
}
fun wholeL(m: LinkedHashMap<String, Int>) {
    for (e in m.entries) {
        m[e.key] = e.value * 2
        println(e)
        println("${e.key}=${e.value}")
    }
}

fun touch(m: MutableMap<String, Int>, k: String) { m[k] = m.getValue(k) + 100 }
fun touchL(m: LinkedHashMap<String, Int>, k: String) { m[k] = m.getValue(k) + 100 }

fun main() {
    val empty = mapOf<String, Int>()
    val one = mapOf("a" to 1)
    println("${empty.count()} ${empty.any()} ${empty.none()} ${one.count()} ${one.any()} ${one.none()}")
    val linked = linkedMapOf("x" to 2, "y" to 3)
    println("${linked.count()} ${linked.any()} ${linked.none()} ${linked.entries.count()} ${linked.keys.any()}")
    val hashed = mutableMapOf(K(1, "q") to 2)
    println("${hashed.count()} ${hashed.any()} ${hashed.none()}")
    val n: Map<String, Int>? = if (one.size > 0) null else one
    println("${n?.count()} ${n?.entries?.count()} ${n?.any()}")
    for (e in empty) println("never ${e.key}")
    for (e in one) println("${e.key} ${e.value}")
    for (e in one.entries) println(e)
    for (e in linked) println("${e.key}${e.value}")
    for (e in linked.entries) println(e)
    for (e in hashed) println("${e.key} ${e.value}")
    for (e in hashed.entries) println(e)
    val list = mutableListOf<Map.Entry<String, Int>>()
    for (e in one) list.add(e)
    println(list)
    val h = H()
    for (e in one) h.last = e
    println(h.last?.value)
    println(pickL(linked))
    println(totalL(linked))
    val fs = mutableListOf<() -> Int>()
    for (e in linked) fs.add { e.value }
    println(fs.map { it() })
    outer@ for (e in linked) {
        for (i in 0 until 3) {
            if (i == 1) continue@outer
            println("${e.key} $i")
        }
    }
    bump(mutableMapOf("z" to 1))
    bumpL(linkedMapOf("z" to 1))
    whole(mutableMapOf("z" to 1))
    wholeL(linkedMapOf("z" to 1, "w" to 4))
    val mm = linkedMapOf("p" to 1)
    for (e in mm) {
        println(e.value)
        touchL(mm, e.key)
        println(e.value)
    }
    val hm = mutableMapOf(K(1, "q") to 2)
    for (e in hm) {
        hm[e.key] = e.value + 1
        println(e.value)
    }
    var cur = mutableMapOf("r" to 1)
    for (e in cur) {
        cur[e.key] = 9
        cur = mutableMapOf()
        println(e.value)
    }
    val lists = mapOf("a" to mutableListOf(1))
    for (e in lists) { e.value.add(2); println(e.value) }
}
