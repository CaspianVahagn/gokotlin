// P-204: every copy the stdlib makes of an array or a list is non-nil, also of a nil Go slice that a non-null `Array` / `List` stands for (JSON `null` decoded into
// a field, `filepath.Glob` that finds nothing): `append([]T{}, xs...)`, not `slices.Clone`, which keeps nil (ADR-0019, as `toList()` of a list since P-197)
import go.encoding.json.marshal
import go.encoding.json.unmarshal
import go.path.filepath.glob
import gokotlin.GoTags

@GoTags("json")
class Doc(
    var names: Array<String> = arrayOf("x"),
    var ints: IntArray = intArrayOf(1),
    var longs: LongArray = longArrayOf(1L),
    var doubles: DoubleArray = doubleArrayOf(1.0),
    var floats: FloatArray = floatArrayOf(1.0f),
    var shorts: ShortArray = shortArrayOf(1),
    var bools: BooleanArray = booleanArrayOf(true),
    var chars: CharArray = charArrayOf('a'),
    var bytes: ByteArray = byteArrayOf(1),
)

fun json(x: Any?): String = String(marshal(x))

fun report(name: String, copy: Any?) {
    println("$name ${copy == null} ${json(copy)}")
}

fun main() {
    val d = Doc()
    unmarshal(
        """{"names": null, "ints": null, "longs": null, "doubles": null, "floats": null, "shorts": null, "bools": null, "chars": null, "bytes": null}""".toByteArray(),
        d,
    )
    // the receivers are nil Go slices: JSON null, empty for Kotlin
    println("${String(marshal(d.names))} ${d.names.size} ${String(marshal(d.ints))} ${d.ints.size}")

    // Array<T>
    val names: Array<String>? = d.names.copyOf()
    report("Array.copyOf", names)
    report("Array.copyOfRange", d.names.copyOfRange(0, 0))
    val nameList: List<String>? = d.names.toList()
    report("Array.toList", nameList)

    // the primitive arrays
    report("IntArray.copyOf", d.ints.copyOf())
    report("IntArray.copyOfRange", d.ints.copyOfRange(0, 0))
    report("IntArray.toList", d.ints.toList())
    report("LongArray.copyOf", d.longs.copyOf())
    report("LongArray.copyOfRange", d.longs.copyOfRange(0, 0))
    report("LongArray.toList", d.longs.toList())
    report("DoubleArray.copyOf", d.doubles.copyOf())
    report("DoubleArray.copyOfRange", d.doubles.copyOfRange(0, 0))
    report("DoubleArray.toList", d.doubles.toList())
    report("FloatArray.copyOf", d.floats.copyOf())
    report("FloatArray.copyOfRange", d.floats.copyOfRange(0, 0))
    report("FloatArray.toList", d.floats.toList())
    report("ShortArray.copyOf", d.shorts.copyOf())
    report("ShortArray.copyOfRange", d.shorts.copyOfRange(0, 0))
    report("ShortArray.toList", d.shorts.toList())
    report("BooleanArray.copyOf", d.bools.copyOf())
    report("BooleanArray.copyOfRange", d.bools.copyOfRange(0, 0))
    report("BooleanArray.toList", d.bools.toList())
    report("CharArray.copyOf", d.chars.copyOf())
    report("CharArray.copyOfRange", d.chars.copyOfRange(0, 0))
    report("CharArray.toList", d.chars.toList())
    // a ByteArray is a Go []int8: a JSON array too
    report("ByteArray.copyOf", d.bytes.copyOf())
    report("ByteArray.copyOfRange", d.bytes.copyOfRange(0, 0))
    report("ByteArray.toList", d.bytes.toList())

    // a nil Go slice as a List: the arrays made of it, and the sorted copies
    val none = glob("/gokotlin-p204-no-such-dir/*")
    println("${String(marshal(none))} ${none.size}")
    report("List.toTypedArray", none.toTypedArray())
    report("List.sortedWith", none.sortedWith { a, b -> a.compareTo(b) })
    report("List.sortedBy", none.sortedBy { it.length })
    report("List.sortedByDescending", none.sortedByDescending { it.length })
    val lengths = none.map { it.length }
    println(json(lengths))

    // non-empty receivers: the copies have their own backing array
    val src = intArrayOf(3, 1, 2)
    val c = src.copyOf()
    c[0] = 9
    println("${src.toList()} ${c.toList()} ${src.copyOfRange(1, 3).toList()}")
    val words = listOf("bb", "a", "ccc")
    println("${words.sortedBy { it.length }} ${words.sortedByDescending { it.length }} ${words.toTypedArray().toList()} $words")
}
