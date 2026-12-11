// P-235 (GK-073): a ByteArray is the Go []int8 in Kotlin code (P-166) and the []byte view of the same memory wherever it becomes an `any`: a value of
// type Any / Any?, an argument of a Go `any` or `...any` parameter, `bytes as Any`, an element of a MutableList<Any>, the result of a `() -> Any`. So fmt
// prints []uint8, encoding/json writes base64, and `ptr(bytes)` given to json.Unmarshal is the *[]byte of the Kotlin variable. The way back
// (`a is ByteArray`, `a as ByteArray`, `as?`, a `when` branch, a smart cast, an unchecked `a as T` with T = ByteArray) reads a Go []byte as the []int8 view.
import go.encoding.json.marshal
import go.encoding.json.unmarshal
import go.fmt.sprintf

fun describe(a: Any?): String = when (a) {
    null -> "null"
    is ByteArray -> "bytes " + a.size + " " + a[0]
    is String -> "string " + a
    else -> "other"
}

fun printKind(a: Any) {
    when (a) {
        is ByteArray -> println("ByteArray of " + a.size)
        is String -> println("String " + a)
        else -> println("other")
    }
}

fun describeBytes(n: ByteArray?): String = when (n) {
    null -> "no bytes"
    is ByteArray -> "bytes " + n.size
    else -> "unreachable"
}

@Suppress("UNCHECKED_CAST")
fun <T> unchecked(a: Any?): T = a as T

@Suppress("UNCHECKED_CAST")
fun <T> uncheckedOrNull(a: Any?): T? = a as? T

fun supplier(f: () -> Any): String = sprintf("%T", f())

fun main() {
    val bytes = "x".toByteArray()

    // to Go: the []byte view
    val b: Any = bytes
    println(sprintf("%T", b))
    println(sprintf("%T %v", bytes, bytes))
    println(marshal(bytes as Any).decodeToString())
    println(marshal(bytes).decodeToString())
    println(marshal(listOf("x".toByteArray(), "yz".toByteArray())).decodeToString())
    println(marshal(mapOf("k" to bytes)).decodeToString())
    val items = mutableListOf<Any>()
    items.add(bytes)
    items.add(1)
    println(marshal(items).decodeToString())
    println(supplier { bytes })

    // a ByteArray? is the nil interface for null
    val none: ByteArray? = null
    val some: ByteArray? = bytes
    val noneAny: Any? = none
    println(noneAny == null)
    println(sprintf("%T %T", none, some))

    // ptr(bytes): Go assigns the Kotlin variable
    var target = ByteArray(0)
    unmarshal("\"eHk=\"".toByteArray(), ptr(target))
    println(target.decodeToString())

    // the way back: the same memory
    val back = b as ByteArray
    back[0] = 65
    println(bytes.decodeToString())
    println(b is ByteArray)
    println((b as? ByteArray)?.size)
    println(("s" as Any as? ByteArray)?.size)
    println(describe(b))
    println(describe(bytes))
    println(describe(none))
    println(describe(some))
    println(describe("s"))
    printKind(b)
    printKind("s")
    printKind(1)
    println(describeBytes(none))
    println(describeBytes(some))
    val fromGo: Any = "abc".toByteArray()
    if (fromGo is ByteArray) println(fromGo.size)
    if (fromGo !is ByteArray) return
    println(fromGo[2])
    val u: ByteArray = unchecked(b)
    println(u.size)
    val maybe: ByteArray? = uncheckedOrNull<ByteArray>(b)
    println(maybe != null)

    // the static types decide
    println(bytes is ByteArray)
    println(some is ByteArray)
    println(none is ByteArray)
    println(none as? ByteArray)
    val only = "q".toByteArray()
    println(only is Any)

    // Kotlin reads the view as its own array: text, equality
    println(b)
    println(b == bytes)
}
