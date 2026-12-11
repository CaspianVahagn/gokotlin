import go.bytes.Reader
import go.bytes.newReader

// P-240 (GK-091): a Go type without a `String() string` method has no toString(): the diagnostic names fmt.sprint
fun describe(r: Reader) = r.toString()

fun main() {
    println(describe(newReader("abc".encodeToByteArray())))
}
