// P-645 (GG-017): the operator of the program's own package is not imported; the hint about Go integer types is not given
import space.V

fun main() {
    println(2.0 * V(1.0, 2.0))
}
