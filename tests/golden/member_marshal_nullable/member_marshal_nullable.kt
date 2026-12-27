import go.encoding.json.marshal
import go.encoding.json.unmarshal

// P-751: a member that only looks like a method that Go calls by itself gets the suffix `_` (P-445) also where its byte slice is nullable (`Array<UByte>?` is the
// same []uint8) or is the type argument of a generic class, and where the parameter of `equals` / `as` is `any` in Go without being `Any`.

class Texts(var n: Int) {
    @Throws(Exception::class) fun marshalText(): Array<UByte>? = arrayOf(34u, 97u, 34u)
    @Throws(Exception::class) fun unmarshalText(data: Array<UByte>?) {}
    @Throws(Exception::class) fun appendText(to: Array<UByte>?): Array<UByte>? = to
}

class Binaries(var n: Int) {
    @Throws(Exception::class) fun marshalBinary(): List<UByte>? = listOf<UByte>(1u)
    @Throws(Exception::class) fun unmarshalBinary(data: List<UByte>?) {}
    @Throws(Exception::class) fun appendBinary(to: Array<UByte>): Array<UByte>? = to
}

class Generic<T>(val value: T) {
    @Throws(Exception::class) fun marshalText(): T = value
}

class Version(val n: Int) {
    fun equals(other: Comparable<*>): Boolean = true
}

fun main() {
    println(marshal(Texts(1)).decodeToString())
    println(marshal(Binaries(2)).decodeToString())
    println(marshal(Generic(arrayOf<UByte>(34u, 98u, 34u))).decodeToString())

    // Go calls no member of them to read them either
    val texts = Texts(0)
    unmarshal("""{"N":7}""".toByteArray(), texts)
    println(texts.n)

    // the members are called as they are named in Kotlin
    println(texts.marshalText()?.size)
    println(Binaries(0).marshalBinary())
    println(Generic("x").marshalText())

    val a: Any = Version(1)
    println(a == Version(1))
    println(Version(1).equals(2))
}
