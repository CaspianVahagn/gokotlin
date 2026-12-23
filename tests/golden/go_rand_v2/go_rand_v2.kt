import go.math.rand.v2.intN
import go.math.rand.v2.newPCG
import go.math.rand.v2.new
import go.math.rand.v2.shuffle

// P-441 (NG-008): `func (r *Rand) N[Int intType](n Int) Int` (Go 1.27) is a method with type parameters of its own, which Kotlin's stub leaves out; the rest of the package is there
fun main() {
    println(intN(10) < 10)
    val r = new(newPCG(1uL, 2uL))
    println(r.intN(1))
    val xs = mutableListOf(1, 2, 3)
    shuffle(xs.size) { i, j -> val t = xs[i]; xs[i] = xs[j]; xs[j] = t }
    println(xs.sum())
}
