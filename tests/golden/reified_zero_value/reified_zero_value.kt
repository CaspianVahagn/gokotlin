// P-289 (ADR-0050, spec 08 X5): `var v = zeroValue<T>()` in an inline function with a reified `T` is Go's `var v T` once inlined, a target that Go fills (`&v`)
import go.encoding.json.unmarshal
import go.image.Point
import go.time.Duration

inline fun <reified T> decode(text: String): T {
    var v = zeroValue<T>()
    unmarshal(text.toByteArray(), ptr(v))
    return v
}

// an inline helper on top of another one: the type argument goes through both
inline fun <reified T> decodeOr(text: String, fallback: T): T = if (text.isEmpty()) fallback else decode<T>(text)

// the zero value as an expression of a plain function: `*new(T)`, a Go struct `&T{}`
fun zeroInt(): Int = zeroValue<Int>()

fun origin(): Point = zeroValue<Point>()

// a top-level property: the inlined body is the property's initialisation
val limit = decode<Int>("8")

fun main() {
    val n: Int = decode("42")
    val big = decode<Long>("9007199254740993")
    val ratio = decode<Double>("0.25")
    val on = decode<Boolean>("true")
    val word = decode<String>("\"kotlin\"")
    println("$n $big $ratio $on $word")

    val names = decode<List<String>>("""["a","b"]""")
    println(names.size.toString() + " " + names)
    val counts = decode<Map<String, Long>>("""{"x":1,"y":2}""")
    println(counts["y"])
    val p = decode<Point>("""{"X":3,"Y":4}""")
    println(p.x + p.y)
    val d = decode<Duration>("1500")
    println(d.toLong())

    // nullable: JSON null keeps the nil, a value is boxed
    val none = decode<Long?>("null")
    val some = decode<Long?>("7")
    println("$none $some")
    val text = decode<String?>("null")
    println(text == null)
    val maybe = decode<List<Int>?>("null")
    println(maybe == null)
    val at = decode<Point?>("""{"X":1}""")
    println(at?.x)

    // the zero value itself: what Go writes for `null` or nothing
    val empty = decode<List<String>>("null")
    println(empty.isEmpty())
    println(decode<Int>("null"))
    println(decodeOr("", 5) + decodeOr("6", 0))

    // a variable of the caller named like the helper's: no capture
    var v = 100
    v += decode<Int>("1")
    println(v)

    // in a loop every iteration starts from the zero value
    for (s in listOf("[1]", "null", "[2,3]")) println(decode<List<Int>>(s).size)

    // inside `try`, a lambda, an elvis
    val bad = try { decode<Int>("x") } catch (e: GoError) { -1 }
    println(bad)
    println(listOf("1", "2").map { decode<Int>(it) * 10 })
    println(decode<Long?>("null") ?: 5L)
    println(limit)
    println(zeroValue<String>().isEmpty())

    println(zeroInt())
    println(origin().x)
}
