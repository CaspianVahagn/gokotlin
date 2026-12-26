// P-586: a member of an object expression changes a list of the function around it, or only holds it: the list has a second holder.
interface P { fun next(): Int }
fun viaLambda(): String { val xs = mutableListOf(1); val f = { xs.add(2); xs.size }; xs.add(f()); xs[0] = f(); return "$xs" }
fun viaObject(): String { val xs = mutableListOf(1); val o = object : P { override fun next(): Int { xs.add(2); return xs.size } }; xs.add(o.next()); xs[0] = o.next(); return "$xs" }
fun setThenGrow(): String {
    val xs = mutableListOf(1, 2, 3)
    val o = object : P { override fun next(): Int { xs.add(9); xs.add(9); return xs.size } }
    xs[xs.size - 1] = o.next()
    xs[1] += o.next()
    return "$xs"
}
fun setThenGrowLambda(): String {
    val xs = mutableListOf(1, 2, 3)
    val o = { xs.add(9); xs.add(9); xs.size }
    xs[xs.size - 1] = o()
    xs[1] += o()
    return "$xs"
}
fun main() { println(viaLambda()); println(viaObject()); println(setThenGrow()); println(setThenGrowLambda()); println(small()); println(heldByObject()); println(indexWithOtherWork()) }
// the add is all that the function does with statements (Q1173)
fun small(): MutableList<Int> { val xs = mutableListOf(1); fun f(): Int { xs.add(2); return xs.size }; xs.add(f()); return xs }
fun heldByObject(): Int { val xs = mutableListOf(1); val o = object : P { override fun next(): Int = xs.size }; xs.add(5); return o.next() }
fun indexWithOtherWork(): String {
    val xs = mutableListOf(1, 2, 3)
    var i = 0
    val f = { i++; xs.add(9); xs.size }
    xs[xs.size - 1] = f()
    xs[i] = f()
    val b = xs.add(f())
    return "$xs $b $i"
}
