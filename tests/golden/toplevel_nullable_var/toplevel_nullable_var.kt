class Point(val x: Int, val y: Int)

private var cached: String? = null
private var count: Int? = null
private var origin: Point? = null
var label: String? = "start"
private var big: Long? = null

class Holder {
    companion object {
        var cached: String? = null
    }
}

object Cache {
    var hits: Int? = null
}

fun remember(s: String): String {
    val known = cached
    if (known != null) return known
    val id = s + "!"
    cached = id
    return id
}

fun bump(): Int {
    val n = count ?: 0
    val next = n + 1
    count = next
    return next
}

fun main() {
    println(remember("x"))
    println(remember("y"))
    println(cached)
    println(bump())
    println(bump())
    println(count)
    count = 41
    count = count!! + 1
    println(count)
    println(origin == null)
    val p = Point(1, 2)
    origin = p
    println(origin!!.x + origin!!.y)
    origin = Point(3, 4)
    println(origin?.y)
    label = null
    println(label)
    label = "end"
    println(label?.length)
    cached = null
    println(cached ?: "none")
    // an untyped constant keeps the property's Go type; a companion's and an object's property are stored the same way
    big = 5
    println(big)
    val n = 3
    Holder.cached = "h" + n
    println(Holder.cached)
    Cache.hits = n
    println(Cache.hits)
}
