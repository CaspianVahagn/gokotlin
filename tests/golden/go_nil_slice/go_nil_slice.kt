import go.crypto.sha256.`new`
import go.encoding.hex.encodeToString
import go.strconv.appendInt

// P-68: the leading slice of an append-style Go function takes null (Go nil: no prefix), as `h.Sum(nil)`
fun main() {
    val h = `new`()!!
    h.write("abc".encodeToByteArray())
    println(encodeToString(h.sum(null)))
    val prefix = h.sum("ff".encodeToByteArray())
    println(prefix.size)
    println(appendInt(null, 255L, 16).decodeToString())
    println(appendInt("n=".encodeToByteArray(), 7L, 10).decodeToString())
}
