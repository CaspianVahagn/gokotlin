// P-340 (Q793): a Go function, field or variable may hand over a nil slice or map where its binding says a non-null ByteArray / List / Map (ADR-0048), and a
// nullable array or collection is the slice or map with nil as null (ADR-0019). Where such a Go value may reach a nullable place (an assignment, an argument, a
// return, an element, through a local, a parameter or a property), it is made non-nil at the read (`rt.OrEmpty`, `rt.OrEmptyMap`); a read that only uses it
// (its size, a loop, a Go call, decodeToString) stays the plain Go call.
import go.bytes.trimSpace
import go.encoding.pem.Block
import go.maps.clone
import go.maps.keys
import go.os.exec.Cmd
import go.path.filepath.glob
import go.slices.sorted
import go.strings.fields
import go.unicode.categoryAliases

// a property initializer: of a class and of the package
class Initialized {
    val bytes: ByteArray? = trimSpace(blank())
}

val topBytes: ByteArray? = trimSpace(blank())

class Holder {
    var bytes: ByteArray? = null
    var names: List<String>? = null
    var table: Map<String, String>? = null
    var raw: ByteArray = ByteArray(0)
}

fun describe(label: String, b: ByteArray?) = println("$label: null=${b == null} size=${b?.size} or=${(b ?: byteArrayOf(1, 2, 3)).size}")

fun describe(label: String, xs: List<String>?) = println("$label: null=${xs == null} size=${xs?.size} or=${(xs ?: listOf("x")).size}")

fun describeMap(label: String, m: Map<String, String>?) = println("$label: null=${m == null} size=${m?.size} or=${(m ?: mapOf("k" to "v")).size}")

fun blank(): ByteArray = "   ".toByteArray()

// returned as nullable
fun trimmed(): ByteArray? = trimSpace(blank())

fun noFields(): List<String>? = fields("")

fun noKeys(): List<String>? = sorted(keys(Block().headers))

fun cloned(): Map<String, String>? = clone(Block().headers)

fun field(): ByteArray? = Block().bytes

fun listField(): List<String>? = Cmd().env

// returned as a non-null value: the caller widens it
fun trimmedPlain(): ByteArray = trimSpace(blank())

// private: each call decides; `privateUsed()` is only measured (the plain call), `privateWidened()` is widened by its caller
private fun privateUsed(): ByteArray = trimSpace(blank())

private fun privateWidened(): ByteArray = trimSpace(blank())

// a private function named by a reference: its calls are not all seen
private fun referenced(): ByteArray = trimSpace(blank())

// a non-null parameter that the body widens
fun keep(h: Holder, b: ByteArray) {
    h.bytes = b
}

// a non-null parameter that the body only reads: the argument stays the plain call
fun count(b: ByteArray): Int = b.size

fun spread(vararg xs: Byte): Int = xs.size

// a default value
fun withDefault(b: ByteArray? = trimSpace(blank())) = describe("default", b)

fun main() {
    // assignment to a nullable local
    val t: ByteArray? = trimSpace(blank())
    describe("trimSpace local", t)
    val f: List<String>? = fields("")
    describe("fields local", f)
    val s: List<String>? = sorted(keys(Block().headers))
    describe("sorted local", s)
    val c: Map<String, String>? = clone(Block().headers)
    describeMap("clone local", c)
    val b = Block()
    val fb: ByteArray? = b.bytes
    describe("field local", fb)
    val fh: Map<String, String>? = b.headers
    describeMap("field map local", fh)
    val v: Map<String, String>? = categoryAliases
    println("variable local: null=${v == null} empty=${v?.isEmpty()}")

    // a Go slice field that Kotlin holds as a MutableList (the address `&cmd.Env`): its slice, read as a list
    val cmd = Cmd()
    val env: List<String>? = cmd.env
    describe("list field local", env)
    describe("list field argument", cmd.env)
    describe("list field return", listField())
    println("list field elements: ${listOf<List<String>?>(cmd.env).map { it == null }}")
    val boxed: MutableList<String>? = cmd.env
    println("list field box: null=${boxed == null}")
    println("list field size ${cmd.env.size}")
    cmd.env.add("A=1")
    println("list field written ${cmd.env} $env")

    // assignment to a nullable property
    val h = Holder()
    h.bytes = trimSpace(blank())
    describe("trimSpace property", h.bytes)
    h.names = sorted(keys(b.headers))
    describe("sorted property", h.names)
    h.table = b.headers
    describeMap("field map property", h.table)

    // argument of a nullable parameter
    describe("trimSpace argument", trimSpace(blank()))
    describe("fields argument", fields(""))
    describe("sorted argument", sorted(keys(b.headers)))
    describeMap("clone argument", clone(b.headers))
    describe("field argument", b.bytes)

    // returned as nullable
    describe("trimSpace return", trimmed())
    describe("fields return", noFields())
    describe("sorted return", noKeys())
    describeMap("clone return", cloned())
    describe("field return", field())

    // element of a collection with nullable elements
    val arrays = listOf<ByteArray?>(trimSpace(blank()), b.bytes)
    println("elements: ${arrays.map { it == null }}")
    val lists = mutableListOf<List<String>?>()
    lists.add(sorted(keys(b.headers)))
    lists.add(fields(""))
    println("list elements: ${lists.map { it == null }}")
    val maps = mapOf<String, Map<String, String>?>("clone" to clone(b.headers), "field" to b.headers)
    println("map values: ${maps.values.map { it == null }}")

    // through a local, a parameter, a property and a function result of a non-null type
    val alias = trimSpace(blank())
    val wide: ByteArray? = alias
    describe("alias", wide)
    keep(h, trimSpace(blank()))
    describe("parameter", h.bytes)
    h.raw = b.bytes
    val later: ByteArray? = h.raw
    describe("property", later)
    describe("result", trimmedPlain())
    describe("private result", privateWidened())
    println("private used ${privateUsed().size}")
    val ref: () -> ByteArray? = ::referenced
    describe("reference", ref())
    fun localUsed(): ByteArray = trimSpace(blank())
    println("local used ${localUsed().size}")
    var reassigned = byteArrayOf(9)
    reassigned = trimSpace(blank())
    describe("reassigned", reassigned)
    describe("class initializer", Initialized().bytes)
    describe("package initializer", topBytes)
    withDefault()

    // widened elements: a copy of the list (rt.WidenList, rt.PtrList), of the non-nil list
    val anys: List<Any>? = sorted(keys(b.headers))
    println("widened: null=${anys == null} ${anys?.size}")
    val boxes: List<Int?>? = sorted(keys(mapOf<Int, String>()))
    println("boxed: null=${boxes == null} ${boxes?.size}")

    // the value of a `try` (the Go error is checked without a closure)
    val found: List<String>? = try { glob("/gokotlin-p340-no-such-dir/*") } catch (e: Exception) { null }
    describe("try", found)

    val captured = { trimSpace(blank()) }
    describe("lambda", captured())
    val pick: ByteArray? = if (fields("").isEmpty()) trimSpace(blank()) else b.bytes
    describe("branch", pick)

    // elvis and safe call after the widening, `!!` and a null test of the non-null value itself
    val e: ByteArray? = trimSpace(blank())
    println("elvis ${(e ?: byteArrayOf(1)).size} safe ${e?.size} bang ${e!!.size}")
    println("bang plain ${trimSpace(blank())!!.size}")

    // only used: no conversion
    println("size ${trimSpace(blank()).size} count ${count(trimSpace(blank()))} text '${trimSpace(blank()).decodeToString()}'")
    for (x in trimSpace(blank())) println(x)
    for ((k, x) in b.headers) println("$k $x")
    println(sorted(keys(b.headers)).isEmpty())
    val used = fields("a b")
    println("${used.size} ${used[0]} ${used.joinToString()}")
    println(trimSpace(trimSpace(blank())).size)
    println(sorted(keys(b.headers)))
    println("${clone(b.headers)} ${spread(*trimSpace(blank()))}")
}
