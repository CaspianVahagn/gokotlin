// P-419 (Q588 guard): the field of a public ByteArray / ByteArray? property of a class with struct tags is Go's []byte, so encoding/json writes base64
// (`{"body":"eA=="}`) and reads it back; Kotlin still sees a ByteArray: a read is the []int8 view of the field (`rt.Int8s(m.Body)`), a store the []byte view
// of the value (`rt.Bytes(b)`), the same memory both ways, nil stays null. A class without tags, a private property and a ByteArray in a list keep []int8.
import go.bytes.toUpper
import go.encoding.json.marshal
import go.encoding.json.unmarshal
import go.fmt.sprintf
import gokotlin.GoTag
import gokotlin.GoTags

@GoTags("json")
class Msg(val body: ByteArray)

// a var in the constructor and in the body, nullable, and a private one (no field Go sees: []int8)
@GoTags("json")
class Doc(var raw: ByteArray, var title: String = "t") {
    var extra: ByteArray? = null
    var blank: ByteArray = ByteArray(0)
    private val secret: ByteArray = byteArrayOf(7)
    fun secretSize(): Int = secret.size
    fun firstRaw(): Byte = raw[0]
}

// a tag on one property is enough: the class is made for a codec
class Row(@GoTag.Json("k") val key: String, val blob: ByteArray)

// a generic class, read through a star projection (its erased interface)
@GoTags("json")
class Box<T>(val tag: T, val data: ByteArray)

fun dataSize(b: Box<*>): Int = b.data.size

// no tag: the []int8 as before (encoding/json writes numbers)
class Plain(val body: ByteArray)

fun main() {
    // encode: base64 like a Go []byte
    val m = Msg("x".toByteArray())
    println(marshal(m).decodeToString())

    // decode into the class and back
    val back = Msg(ByteArray(0))
    unmarshal("""{"body":"eA=="}""".toByteArray(), back)
    println(back.body.decodeToString() + " " + back.body.size + " " + back.body[0])

    // Kotlin reads and writes the same memory
    val d = Doc("ab".toByteArray())
    val view = d.raw
    view[0] = 65
    d.raw[1] = 66
    println(d.raw.decodeToString() + " " + d.firstRaw())
    d.extra = "yz".toByteArray()
    d.extra!![0] = 89
    println(marshal(d).decodeToString())
    d.raw = byteArrayOf(1, 2)
    d.raw += 3.toByte()
    d.extra = null
    println(marshal(d).decodeToString() + " " + d.secretSize())

    // null and missing values from Go
    unmarshal("""{"raw": null, "extra": "cQ==", "blank": null}""".toByteArray(), d)
    val raw: ByteArray? = d.raw
    println("raw null=${raw == null} size=${d.raw.size} extra=${d.extra?.decodeToString()} blank=${d.blank.size}")

    // ptr(field): Go assigns the field
    unmarshal("\"eHk=\"".toByteArray(), ptr(d.blank))
    println(d.blank.decodeToString())

    // to Go: the field as a []byte parameter and as an any
    println(toUpper(m.body).decodeToString() + " " + sprintf("%T %T", m.body, d.extra))

    // one tagged property, a generic class
    println(marshal(Row("a", byteArrayOf(-1))).decodeToString())
    val box = Box("t", byteArrayOf(1, 2))
    println(marshal(box).decodeToString() + " " + dataSize(box))

    // no tag: numbers
    println(marshal(Plain("x".toByteArray())).decodeToString())
}
