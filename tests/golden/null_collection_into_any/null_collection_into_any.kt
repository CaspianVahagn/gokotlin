// P-343 (Q806): a nullable list, array, map or set is the Go slice or map with nil as null (ADR-0019). Where such a value goes into an `Any` / `Any?`
// (a local, an argument, a result, an element, a property, a map value, a lambda result, a vararg, a Pair component, a widened list), a null one is the
// nil interface (`rt.SliceOrNil`, `rt.MapOrNil`; `rt.IfaceOrNil` for the `*[]T` of a MutableList, `rt.BytesOrNil` for a ByteArray), not the nil slice in an
// `any`, which Go sees as != nil. Only a nullable static type converts: a non-null list that is a nil slice (from Go) is an empty list and stays a value.
import go.bytes.trimSpace
import go.encoding.pem.Block
import go.fmt.sprintf
import go.maps.keys
import go.slices.sorted
import go.text.template.FuncMap

fun isNull(x: Any?): Boolean = x == null

fun report(label: String, local: Any?, argument: Boolean, result: Any?, element: Any?) =
    println("$label: local=${local == null} argument=$argument result=${result == null} element=${element == null}")

// each type: a local, an argument, a function result and a list element of `Any?`
fun listAny(x: List<Int>?): Any? = x
fun list(label: String, x: List<Int>?) {
    val local: Any? = x
    report(label, local, isNull(x), listAny(x), listOf<Any?>(x)[0])
}

fun mutableListAny(x: MutableList<Int>?): Any? = x
fun mutableList(label: String, x: MutableList<Int>?) {
    val local: Any? = x
    report(label, local, isNull(x), mutableListAny(x), listOf<Any?>(x)[0])
}

fun mapAny(x: Map<String, Int>?): Any? = x
fun map(label: String, x: Map<String, Int>?) {
    val local: Any? = x
    report(label, local, isNull(x), mapAny(x), listOf<Any?>(x)[0])
}

fun mutableMapAny(x: MutableMap<String, Int>?): Any? = x
fun mutableMap(label: String, x: MutableMap<String, Int>?) {
    val local: Any? = x
    report(label, local, isNull(x), mutableMapAny(x), listOf<Any?>(x)[0])
}

fun setAny(x: Set<String>?): Any? = x
fun set(label: String, x: Set<String>?) {
    val local: Any? = x
    report(label, local, isNull(x), setAny(x), listOf<Any?>(x)[0])
}

fun mutableSetAny(x: MutableSet<String>?): Any? = x
fun mutableSet(label: String, x: MutableSet<String>?) {
    val local: Any? = x
    report(label, local, isNull(x), mutableSetAny(x), listOf<Any?>(x)[0])
}

fun bytesAny(x: ByteArray?): Any? = x
fun bytes(label: String, x: ByteArray?) {
    val local: Any? = x
    report(label, local, isNull(x), bytesAny(x), listOf<Any?>(x)[0])
}

fun intsAny(x: IntArray?): Any? = x
fun ints(label: String, x: IntArray?) {
    val local: Any? = x
    report(label, local, isNull(x), intsAny(x), listOf<Any?>(x)[0])
}

fun longsAny(x: LongArray?): Any? = x
fun longs(label: String, x: LongArray?) {
    val local: Any? = x
    report(label, local, isNull(x), longsAny(x), listOf<Any?>(x)[0])
}

fun doublesAny(x: DoubleArray?): Any? = x
fun doubles(label: String, x: DoubleArray?) {
    val local: Any? = x
    report(label, local, isNull(x), doublesAny(x), listOf<Any?>(x)[0])
}

fun booleansAny(x: BooleanArray?): Any? = x
fun booleans(label: String, x: BooleanArray?) {
    val local: Any? = x
    report(label, local, isNull(x), booleansAny(x), listOf<Any?>(x)[0])
}

fun charsAny(x: CharArray?): Any? = x
fun chars(label: String, x: CharArray?) {
    val local: Any? = x
    report(label, local, isNull(x), charsAny(x), listOf<Any?>(x)[0])
}

fun stringsAny(x: Array<String>?): Any? = x
fun strings(label: String, x: Array<String>?) {
    val local: Any? = x
    report(label, local, isNull(x), stringsAny(x), listOf<Any?>(x)[0])
}

class Holder(var value: Any?)

fun <T> isNullT(x: T): Boolean = x == null
fun <T> toAnyT(x: T): Any? = x
fun <T> optIsNull(x: T?): Boolean = x == null
fun countNulls(xs: List<Any?>): Int = xs.count { it == null }
fun countNullArgs(vararg xs: Any?): Int = xs.count { it == null }
fun firstIsNull(p: Pair<Any?, Int>): Boolean = p.first == null

fun noList(): List<Int>? = null

fun noFuncs(): FuncMap? = null

fun main() {
    list("List null", null)
    list("List empty", listOf())
    mutableList("MutableList null", null)
    mutableList("MutableList empty", mutableListOf())
    map("Map null", null)
    map("Map empty", mapOf())
    mutableMap("MutableMap null", null)
    mutableMap("MutableMap empty", mutableMapOf())
    set("Set null", null)
    set("Set empty", setOf())
    mutableSet("MutableSet null", null)
    mutableSet("MutableSet empty", mutableSetOf())
    bytes("ByteArray null", null)
    bytes("ByteArray empty", ByteArray(0))
    ints("IntArray null", null)
    ints("IntArray empty", IntArray(0))
    longs("LongArray null", null)
    longs("LongArray empty", LongArray(0))
    doubles("DoubleArray null", null)
    doubles("DoubleArray empty", DoubleArray(0))
    booleans("BooleanArray null", null)
    booleans("BooleanArray empty", BooleanArray(0))
    chars("CharArray null", null)
    chars("CharArray empty", CharArray(0))
    strings("Array<String> null", null)
    strings("Array<String> empty", arrayOf())

    // `?:`, printing and a string template of the `Any?`
    val l: List<Int>? = noList()
    val a: Any? = l
    println(a ?: "elvis")
    println(a)
    println("a=$a l=$l")
    val full: Any? = listOf(1, 2)
    println(full ?: "elvis")

    // the casts back: `as List<Int>?` is null, `as List<Int>` the NullPointerException
    val c: Any? = noList()
    println(c as List<Int>?)
    val d: Any? = noList()
    try {
        println(d as List<Int>)
    } catch (e: NullPointerException) {
        println("List: NullPointerException")
    }
    val m: Map<String, Int>? = null
    val e: Any? = m
    println(e as Map<String, Int>?)
    val f: Any? = m
    try {
        println(f as Map<String, Int>)
    } catch (e: NullPointerException) {
        println("Map: NullPointerException")
    }
    val ml: MutableList<Int>? = null
    val g: Any? = ml
    println(g as MutableList<Int>?)
    val h: Any? = ml
    println(h as? Set<String>)

    // other places of an `Any?`: an assignment, a property, a map value, a lambda result, a vararg, a Pair component, a widened list or array
    var r: Any? = 1
    r = l
    println("assigned: ${r == null}")
    val holder = Holder(l)
    println("property: ${holder.value == null}")
    holder.value = m
    println("property set: ${holder.value == null}")
    val values = HashMap<String, Any?>()
    values["k"] = l
    println("map value: ${values["k"] == null}")
    val anyList = mutableListOf<Any?>()
    anyList.add(m)
    println("added: ${anyList[0] == null}")
    val lambda: () -> Any? = { l }
    println("lambda: ${lambda() == null}")
    val reference: () -> Any? = ::noList
    println("reference: ${reference() == null}")
    println("vararg: ${countNullArgs(l, m, 1)}")
    val pair: Pair<List<Int>?, Int> = Pair(l, 1)
    println("pair: ${firstIsNull(pair)}")
    val lists: List<List<Int>?> = listOf(null, listOf(1), emptyList())
    println("widened list: ${countNulls(lists)}")
    val maps: List<Map<String, Int>?> = listOf(mapOf(), null)
    println("widened maps: ${countNulls(maps)}")
    val array: Array<List<Int>?> = arrayOf(null, listOf())
    println("spread: ${countNullArgs(*array)}")

    // a type parameter instantiated by `List<Int>?`
    println("T == null: ${isNullT(l)} ${isNullT(listOf<Int>())}")
    println("T as Any?: ${toAnyT(l) == null} ${toAnyT(listOf<Int>()) == null}")
    println("T? == null: ${optIsNull(l)} ${optIsNull(listOf<Int>())}")

    // a Go `any` parameter; a nullable alias of a named Go map type keeps its Go type in the `any` (`rt.MapOrNil(template.FuncMap(fs))`)
    println(sprintf("%T %T %v", l, listOf(1), l))
    val funcs: FuncMap? = noFuncs()
    val someFuncs: FuncMap? = mapOf("a" to 1)
    println(sprintf("%T %T", funcs, someFuncs))

    // a non-null list or array from Go that is a nil slice is an empty one, not null, also as an `Any`
    val trimmed: Any = trimSpace(" ".toByteArray())
    println("trimSpace: ${isNull(trimmed)}")
    val sortedKeys: Any = sorted(keys(Block().headers))
    println("sorted keys: ${isNull(sortedKeys)} $sortedKeys")
}
