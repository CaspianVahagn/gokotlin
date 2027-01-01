// P-879: cycles over two files of a package, in the program and in a library package, and a reader of them in another file.
import p.count

val inMain: (Int) -> Int = { if (it == 0) 0 else 10 + viaOther(it - 1) }
fun viaMain(n: Int): Int = inMain(n)
val atStart = viaMain(3)

fun main() {
    println("$atStart $early ${inOther(2)}")
    println("${count(4)} ${p.atStart}")
}
