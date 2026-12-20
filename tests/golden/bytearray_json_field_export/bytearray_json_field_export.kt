// P-419 in an export build (P-40, ADR-0030): the exported field of a public ByteArray property of a class with struct tags is Go's `Body []byte` (what a Go
// consumer and encoding/json read); the constructor and every function keep the ByteArray parameter, `[]int8`. Without tags the field stays `[]int8`.
import go.encoding.json.marshal
import gokotlin.GoTags

@GoTags("json")
class Envelope(val kind: String, var body: ByteArray?) {
    fun size(): Int = body?.size ?: 0
}

class Raw(val body: ByteArray)

fun wrap(kind: String, body: ByteArray): Envelope = Envelope(kind, body)

fun main() {
    val e = wrap("text", "hi".toByteArray())
    println(marshal(e).decodeToString() + " " + e.size())
    e.body = null
    println(marshal(e).decodeToString() + " " + e.size())
    println(Raw(byteArrayOf(1)).body.size)
}
