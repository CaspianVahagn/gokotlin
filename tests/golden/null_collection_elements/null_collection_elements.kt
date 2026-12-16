// P-346 (Q809): a nullable list, array, map or set is the Go slice or map with nil as null (ADR-0019); inside another collection (`List<List<Int>?>`, the
// values of a `Map<String, List<Int>?>`) rt's equality, hash and lookups cannot tell a null element from an empty one by the Go value, so the generated code
// passes the depths that the static type makes nullable (`rt.EqualsNulls(xs, ys, 0b10, 0b10)`, `rt.ListContainsNulls`, `rt.HashCodeNulls`). A non-null element
// type keeps the plain forms, where a nil Go slice is the empty list (the negative cases at the end: `[][]string` and `map[string][]string` from Go). A
// component of a Pair / Triple of a nullable collection type is null for a nil slice or map as well.
// `distinct()` / `toSet()` of such a list is reported (a list is no Set key, Q11).
import go.encoding.json.unmarshal
import gokotlin.GoTags

data class Row(val cells: List<List<Int>?>)

@GoTags("json")
class Groups(var groups: Map<String, List<String>> = emptyMap(), var rows: List<List<String>> = emptyList())

fun lookups(label: String, xs: List<List<Int>?>, e: List<Int>?) {
    println("$label: contains(null)=${xs.contains(null)} in=${null in xs} indexOf(null)=${xs.indexOf(null)} lastIndexOf(null)=${xs.lastIndexOf(null)}")
    println("$label: indexOf([])=${xs.indexOf(emptyList())} indexOf([1])=${xs.indexOf(listOf(1))} contains(e)=${xs.contains(e)} indexOf(e)=${xs.indexOf(e)}")
}

fun equality(label: String, xs: List<List<Int>?>, ys: List<List<Int>?>) {
    println("$label: ==${xs == ys} !=${xs != ys} equals=${xs.equals(ys)} hash=${xs.hashCode() == ys.hashCode()}")
}

fun main() {
    val none: List<Int>? = null
    val xs: List<List<Int>?> = listOf(none, listOf(1), emptyList(), none)
    lookups("list", xs, none)
    lookups("list, e empty", xs, emptyList())
    equality("null vs null", listOf(none, listOf(1)), listOf(null, listOf(1)))
    equality("null vs empty", listOf(none, listOf(1)), listOf(emptyList(), listOf(1)))
    equality("empty vs null", listOf(emptyList(), listOf(1)), listOf(none, listOf(1)))
    // an `Any?` on the other side has the element depths of the receiver
    val other: Any? = listOf<List<Int>?>(null)
    println("any: ${listOf(none).equals(other)} ${listOf<List<Int>?>(emptyList()).equals(other)}")
    // Kotlin's hashCode: 31 * (31 * (31 * (31 + 0) + 32) + 1) + 0
    println("hash ${xs.hashCode()}")

    // a nullable list of nullable lists, a MutableList, the arrays
    val nx: List<List<Int>?>? = xs
    println("nullable: ${nx == listOf(null, listOf(1), emptyList(), null)} ${nx == listOf(emptyList(), listOf(1), emptyList(), null)}")
    val ms: MutableList<List<Int>?> = mutableListOf(none)
    ms.add(listOf(2))
    println("mutable: ${ms.contains(null)} ${ms.indexOf(emptyList())} ${ms == mutableListOf(null, listOf(2))}")
    val arr: Array<List<Int>?> = arrayOf(none, emptyList())
    println("array: ${arr.contains(null)} ${arr.indexOf(null)} ${arr.lastIndexOf(emptyList())} ${arr.contentEquals(arrayOf(emptyList(), emptyList()))} ${arr.contentEquals(arrayOf(null, emptyList()))}")
    val bytes: List<ByteArray?> = listOf(null, byteArrayOf())
    println("bytes: ${bytes.indexOf(null)} ${bytes.contains(null)}")
    val maps: List<Map<String, Int>?> = listOf(mapOf("a" to 1), null)
    println("maps: ${maps.indexOf(null)} ${maps == listOf(mapOf("a" to 1), emptyMap())} ${maps == listOf(mapOf("a" to 1), null)}")

    // two levels: List<List<List<Int>?>>
    val deep: List<List<List<Int>?>> = listOf(listOf(none), listOf(emptyList<Int>()))
    println("deep: ${deep == listOf(listOf(emptyList<Int>()), listOf(emptyList<Int>()))} ${deep == listOf(listOf<List<Int>?>(null), listOf(emptyList<Int>()))} ${deep.indexOf(listOf<List<Int>?>(null))} ${deep.indexOf(listOf<List<Int>?>(emptyList()))}")

    // the values of a map
    val m: Map<String, List<Int>?> = mapOf("a" to none, "b" to emptyList())
    println("map: ${m.values.contains(null)} ${m.toList().sortedBy { it.first }.map { it.second }.indexOf(emptyList())} ${m == mapOf("a" to emptyList<Int>(), "b" to emptyList())} ${m == mapOf<String, List<Int>?>("a" to null, "b" to emptyList())} ${m.hashCode() == mapOf("a" to emptyList<Int>(), "b" to emptyList()).hashCode()}")

    // a data class property: its generated equals and hashCode
    println("data: ${Row(listOf(none)) == Row(listOf(emptyList()))} ${Row(listOf(none)) == Row(listOf<List<Int>?>(null))} ${Row(listOf(none)).hashCode() == Row(listOf(emptyList())).hashCode()}")

    // a tuple component of a nullable collection type: rt.Pair / rt.Triple read a nil slice or map component as null (text, equality)
    val pair: Pair<List<Int>?, Int> = Pair(none, 1)
    val triple = Triple<List<Int>?, Map<String, Int>?, Int>(null, null, 1)
    println("pair: $pair ${pair == Pair(emptyList<Int>(), 1)} ${pair == Pair<List<Int>?, Int>(null, 1)} $triple ${triple == Triple<List<Int>?, Map<String, Int>?, Int>(emptyList(), null, 1)}")
    val pairs: List<Pair<List<Int>?, Int>> = listOf(pair, Pair(emptyList(), 2))
    println("pairs: $pairs ${pairs.indexOf(Pair(emptyList<Int>(), 1))} ${pairs.indexOf(Pair<List<Int>?, Int>(null, 1))}")

    // printing, unchanged: a nil element prints `null`
    println("$xs $m")

    // the negative cases: a non-null element type, nil from Go is the empty list
    val g = Groups()
    unmarshal("""{"groups": {"a": null, "b": []}, "rows": [null, ["x"]]}""".toByteArray(), g)
    println("go map: ${g.groups == mapOf("a" to emptyList<String>(), "b" to emptyList())} ${g.groups.hashCode() == mapOf("a" to emptyList<String>(), "b" to emptyList()).hashCode()}")
    println("go list: ${g.rows == listOf(emptyList(), listOf("x"))} ${g.rows.indexOf(emptyList())} ${g.rows.contains(emptyList())} ${g.rows.hashCode() == listOf(emptyList(), listOf("x")).hashCode()}")
}
