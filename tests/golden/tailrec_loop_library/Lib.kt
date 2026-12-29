package lib

private fun start() = 10

// P-807: the loops of a library, with a default that only its package can name
tailrec fun count(n: Int, acc: Int = start(), step: Int = acc / 10): Int = if (n == 0) acc else count(n - 1, acc + step)

open class Walker(val step: Int) {
    open fun by(): Int = step
    tailrec fun walk(n: Int, out: MutableList<() -> Int>): Int { out += { n }; return if (n <= 0) out.size else walk(n - by(), out) }
}
