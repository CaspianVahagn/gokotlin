import go.bufio.*
import go.strings.*

// P-47: the fResult twin of a call with several results that need a conversion: `ReadLine` is `(line []byte, isPrefix bool, err error)`
fun main() {
    val r = newReader(newReader("first\nsecond"))!!
    val ok = r.readLineResult().getOrThrow()
    println(ok.first.toByteArray().decodeToString() + " " + ok.second)
    r.readLineResult().getOrThrow()
    val eof = r.readLineResult()
    println(eof.isFailure)
    println(eof.exceptionOrNull()?.message)
}
