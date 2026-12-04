import go.io.Reader
import go.io.eof
import go.io.readResult
import go.strings.newReader

fun main() {
    // P-26 (Q157): the `fResult` twin of an interface method is an extension function of the interface (`Reader.readResult`): it works for every implementor,
    // here a `*strings.Reader` held as an `io.Reader`
    val reader: Reader = newReader("hello")!!
    val buf = mutableListOf<Byte>(0, 0, 0, 0, 0, 0, 0, 0)
    val first = reader.readResult(buf)
    println(first.getOrNull())
    val second = reader.readResult(buf)
    println(second.isFailure)
    println(second.exceptionOrNull() == eof)
}
