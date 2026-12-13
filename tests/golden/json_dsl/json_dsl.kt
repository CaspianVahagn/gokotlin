import go.bytes.newBufferString
import gokotlin.GoTag
import gokotlin.GoTags
import gokotlin.json.*

@GoTags("json")
class Order(
    var id: Int = 0,
    var item: String = "none",
    @GoTag.Json(omitEmpty = true) var note: String = "",
)

fun parseSeen(text: String): Map<String, String> {
    if (text == "") return mapOf()
    return try { text.decodeJson(mapOf<String, String>()) } catch (e: GoError) { mapOf() }
}

fun encodeBody(o: Order): String = o.toJson()

fun pretty(o: Order): String = o.toJsonIndented()

fun decodeOrder(line: String): Order = line.decodeJson(Order())

fun names(text: String): List<String> = text.decodeJson(listOf<String>())

// P-290: reified, no target: a Go zero value of a collection or scalar type
fun nameList(text: String): List<String> = text.decodeJson<List<String>>()

fun counts(text: String): Map<String, Long> = text.decodeJson<Map<String, Long>>()

fun fromBytes(b: ByteArray): Order = b.decodeJson(Order())

fun readOrders(r: go.io.Reader, sink: (Order) -> Unit) = r.forEachJson({ Order() }) { sink(it) }

fun writeOrder(w: go.io.Writer, o: Order) = w.jsonEncoder { setEscapeHTML(false) }.encode(o)

fun strict(r: go.io.Reader): Order {
    val dec = r.jsonDecoder { disallowUnknownFields() }
    val o = Order()
    dec.decode(o)
    return o
}

fun main() {
    println(parseSeen("""{"a":"1","b":"2"}""").size)
    println(parseSeen("not json").size)
    val o = decodeOrder("""{"id":7}""")
    println(o.item + " " + o.id)
    println(encodeBody(o))
    println(pretty(Order(1, "pen", "x")))
    println(names("""["a","b","c"]"""))
    println(fromBytes("""{"id":3,"item":"cup"}""".toByteArray()).item)
    println(nameList("""["x","y"]"""))
    println(counts("""{"a":1,"b":2}""").size)
    val n = "42".decodeJson<Int>()
    val maybe = "null".decodeJson<Long?>()
    val some = "7".toByteArray().decodeJson<Long?>()
    println("$n $maybe $some")
    try {
        "{".decodeJson<List<String>>()
    } catch (e: GoError) {
        println("typed invalid")
    }
    println("""{"a":1}""".isValidJson())
    println("{".isValidJson())
    readOrders(newBufferString("{\"id\":1}\n{\"id\":2,\"item\":\"x\"}\n")) { println(it.toJson()) }
    val buf = go.bytes.Buffer()
    writeOrder(buf, Order(5, "<b>", ""))
    print(buf.string())
    println(strict(newBufferString("{\"id\":9}")).id)
    try {
        strict(newBufferString("{\"zzz\":9}"))
    } catch (e: GoError) {
        println("unknown field")
    }
    try {
        "{\"id\":".decodeJson(Order())
    } catch (e: GoError) {
        println("invalid: " + (e.jsonSyntaxOffset ?: -1L))
    }
    try {
        "[1,".decodeJson(listOf<Int>())
    } catch (e: GoError) {
        println("list invalid")
    }
}
