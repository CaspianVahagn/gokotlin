import go.crypto.sha256.`new`
import go.encoding.hex.encodeToString
import go.strconv.appendInt

// P-68: the leading slice of an append-style Go function takes null (Go nil: no prefix), as `h.Sum(nil)`
fun main() {
    val h = `new`()!!
    h.write("abc".encodeToByteArray().asList())
    println(encodeToString(h.sum(null)))
    val prefix = h.sum("ff".encodeToByteArray().asList())
    println(prefix.size)
    println(appendInt(null, 255L, 16).toByteArray().decodeToString())
    println(appendInt("n=".encodeToByteArray().asList(), 7L, 10).toByteArray().decodeToString())
}
