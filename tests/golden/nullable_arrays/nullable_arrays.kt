// P-166: a nullable array is the Go slice of the array, nil is null (as a nullable collection, ADR-0019): `Result<ByteArray>.getOrNull()` and the nullable `[]byte`
// of an append-style Go function (`ByteArray?`) need it now that a Go `[]byte` is a `ByteArray`
import go.os.createTemp
import go.os.readFileResult
import go.os.remove
import go.strconv.appendInt

fun sizeOf(b: ByteArray?): Int = b?.size ?: -1

fun read(path: String): String? {
    val data = readFileResult(path).getOrNull() ?: return null
    return data.decodeToString()
}

fun main() {
    println(read("/nonexistent/gokt-nullable-arrays"))
    val f = createTemp("", "gokt-nullable-arrays")
    f.write("abc".toByteArray())
    f.close()
    println(read(f.name()))
    remove(f.name())

    var prefix: ByteArray? = null
    println(appendInt(prefix, 7L, 10).decodeToString())
    prefix = "n=".toByteArray()
    println(appendInt(prefix, 7L, 10).decodeToString())

    println(sizeOf(null))
    println(sizeOf(byteArrayOf(1, 2)))
    val empty: ByteArray? = ByteArray(0)
    println(empty == null)
    if (empty != null) println(empty.size)
    val none: IntArray? = null
    println(none == null)
    println(none?.size)
    println(none)
    println("none=$none")
    try {
        println(none!!.size)
    } catch (e: NullPointerException) {
        println("npe")
    }
}
