import go.regexp.*
import go.sync.*

// P-47: a Go function value with two results is a lambda that returns a Pair (a Triple for three), and one with a `[]byte` parameter and result a lambda over ByteArray (P-166)
fun main() {
    // `func() (int, string)`: the lambda returns the Pair, `both()` returns the values as a Pair again
    val both = onceValues<Int, String> { Pair(42, "x") }!!
    val (n, s) = both()
    println("$n $s")

    // `repl func([]byte) []byte`
    val re = mustCompile("[a-z]+")
    val out = re.replaceAllFunc("ab 12 cd".encodeToByteArray()) { word -> word.reversedArray() }
    println(out.decodeToString())
}
