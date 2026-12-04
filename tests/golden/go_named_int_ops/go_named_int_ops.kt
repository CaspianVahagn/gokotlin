import go.io.fs.FileMode
import go.io.fs.ModeDir
import go.io.fs.ModePerm
import go.time.*

// P-74: comparison and bit operations on named Go integer types are the Go operators
fun main() {
    val d = Second * 3
    println(d > Second)
    println(d <= Second)
    println(d < Minute && d >= Second)

    val mode = FileMode(0b110100100)
    println((mode or ModeDir).toInt())
    println((mode and ModePerm).toInt())
    println((mode xor ModePerm).toInt())
    println(mode.inv().toInt() and 0xFF)
    val one = Duration(1L)
    println((one shl 4).toLong())
    println((Duration(256L) shr 2).toLong())

    // P-78: equality and `when` on the value
    println(d == Second * 3)
    println(d != Second)
    println(FileMode(493) == (FileMode(0b111101101) and ModePerm))
    val label = when (d) {
        Second -> "one second"
        Second * 3 -> "three seconds"
        else -> "other"
    }
    println(label)
}
