// P-867: the `equals`, `hashCode` and `toString` of the exception in a failed `Result` keep their place between the parts of a template.
class Ex(val log: MutableList<Int>) : Exception("x") {
    override fun equals(other: Any?): Boolean { log.add(1); return true }
    override fun hashCode(): Int { log.add(2); return 3 }
    override fun toString(): String { log.add(3); return "Ex" }
}
data class H(val r: Result<Int>)
fun <T> same(a: T, b: T) = a == b
fun main() {
    val xs = mutableListOf(0)
    fun f(): Result<Int> = Result.failure(Ex(xs))
    val r = f(); val q = f(); val rn: Result<Int>? = r; val ok: Result<Int> = Result.success(1)
    println("$xs ${if (r != q) 0 else { val z = xs.size; z }} $xs")
    println("$xs ${if (rn == q) { val z = xs.size; z } else 0} $xs")
    println("$xs ${if (r.equals(q)) { val z = xs.size; z } else 0} $xs")
    println("$xs ${if (H(r) == H(q)) { val z = xs.size; z } else 0} $xs")
    println("$xs ${if (same(r, q)) { val z = xs.size; z } else 0} $xs")
    println("$xs ${if (ok == q) { val z = xs.size; z } else 0} $xs")
    println("$xs ${if ((r to 1) == (q to 1)) { val z = xs.size; z } else 0} $xs")
    println("$xs ${H(r)} $xs"); println("$xs ${listOf(r)} $xs"); println("$xs ${r to 1} $xs")
    println("$xs ${run { val h = H(r).hashCode(); val z = xs.size; h * 0 + z }} $xs")
    println("$xs ${when (r) { q -> { val z = xs.size; z }; else -> 0 }} $xs")
    val m = mapOf(1 to r); println("$xs ${if (m == mapOf(1 to q)) { val z = xs.size; z } else 0} $xs")
    val size = xs.size; val b = r == q; println("$size $b ${xs.size}")
    println(listOf(xs.size, if (r == q) xs.size else 0, xs.size))
    println("$xs ${runCatching { throw Ex(xs) }} $xs"); println("$xs ${r.toString()} $xs")
}
