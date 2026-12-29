// P-814: a bound whose address the program takes is read before the call that may write it through the pointer
import go.fmt.sscan

fun of(parameter: Int): Int = (1..parameter).fold(run { sscan("9", ptr(parameter)); 0 }) { a, x -> a + x }

fun main() {
    println(of(3))
    val v = 3
    println((1..v).fold(sscan("9", ptr(v))) { a, x -> a + x })
    println(v)
}
