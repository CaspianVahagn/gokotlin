// P-586: a member of an object expression writes a `var` of the function around it: the object is a type of the file, so the function does not show the write.
interface P { fun next(): Int }
fun interface F { fun go(): Int }
interface Q { fun next(): Int; val last: Int }

fun direct(): Int { var n = 0; val o = object : P { override fun next(): Int { n++; return n } }; return n + o.next() }
fun inList(): Int { var n = 0; val l = listOf(object : P { override fun next(): Int { n++; return n } }); return n + l[0].next() }
fun take(p: P): Int = p.next() * 10
fun passed(): Int { var n = 1; val o = object : P { override fun next(): Int { n += 2; return n } }; return n + take(o) + n }
fun counter(log: MutableList<Int>): P { var n = 0; return object : P { override fun next(): Int { n++; log.add(n); return n } } }
fun returned(): String { val log = mutableListOf<Int>(); val p = counter(log); return "" + log.size + p.next() + log.size + p.next() }
class D(p: P) : P by p
fun delegated(): Int { var n = 0; val d = D(object : P { override fun next(): Int { n++; return n } }); return n + d.next() * 100 + n * 10 }
fun funInterface(): Int { var n = 0; val f = F { n++; n }; return n + f.go() * 10 + n * 100 }
fun funObject(): Int { var n = 0; val f = object : F { override fun go(): Int { n++; return n } }; return n + f.go() * 10 + n * 100 }

// the type of the object itself: its members are known
fun ownType(): Int { var n = 0; val o = object { fun bump(): Int { n++; return n } }; return n + o.bump() * 10 + n * 100 }
fun readsOnly(): Int { var n = 1; val o = object { fun get(): Int = n }; val a = o.get(); n = 5; return a * 10 + n }
fun readsBefore(): Int { var n = 1; val o = object { fun get(): Int = n }; val f = { n = 7; 1 }; return o.get() * 100 + f() * 10 + o.get() }
fun readsThenWrites(): Int { var n = 1; val o = object { fun get(): Int = n; fun set(v: Int): Int { n = v; return v } }; return o.get() * 100 + o.set(4) * 10 + o.get() }
fun lambdaReads(): Int { var n = 1; val f = { n }; val a = f(); n = 5; return a * 10 + n }
fun argument(a: Int, b: Int, c: Int): String = "$a $b $c"
fun arguments(): String { var n = 0; val o = object : P { override fun next(): Int { n += 3; return n } }; return argument(n, o.next(), n) }
fun template(): String { var n = 0; val o = object : P { override fun next(): Int { n++; return n } }; return "$n ${o.next()} $n" }
fun initialiser(): Int { var n = 1; val o = n + (object : Q { override val last = ++n; override fun next(): Int = last }).last; return o * 10 + n }
fun list(): String {
    var xs = listOf(1)
    val o = object : P { override fun next(): Int { xs = xs + 2; return xs.size } }
    return "" + xs.size + o.next() + xs.size + xs
}
fun mutable(): String {
    val xs = mutableListOf(1)
    val o = object : P { override fun next(): Int { xs.add(2); return xs.size } }
    xs.add(o.next())
    xs[0] = o.next()
    return "" + xs.size + o.next() + xs.size + xs
}
fun nested(): Int {
    var n = 0
    val outer = object : P {
        override fun next(): Int { val inner = object : P { override fun next(): Int { n++; return n } }; return n * 100 + inner.next() }
    }
    return n + outer.next() + n * 10
}
fun ownVar(): Int {
    val o = object : P { override fun next(): Int { var k = 1; val g = { k++; k }; return k + g() } }
    return o.next()
}
fun viaLambda(): Int { var n = 0; val o = object : P { override fun next(): Int { val f = { n++; n }; return n * 10 + f() } }; return n + o.next() }
fun smartCast(): String {
    var s: String? = "a"
    val o = object : P { override fun next(): Int { s = null; return 1 } }
    val r = (s?.length ?: -1) + o.next() * 10
    return "$r $s"
}
fun conditions(): String {
    var on = true
    val o = object : P { override fun next(): Int { on = !on; return 1 } }
    val a = on && o.next() == 1 && !on
    val b = if (on) 1 else 2 + o.next()
    return "$a $b $on"
}
fun loop(): String {
    var end = 3
    val o = object : P { override fun next(): Int { end--; return end } }
    var out = ""
    for (i in 0 until end) out += i + o.next()
    var j = 0
    while (j < end + 5) { j += 1 + o.next() * 0; out += "|$j,$end" }
    return out
}
class Box { var v = 0; fun obj(): P = object : P { override fun next(): Int { v++; return v } }; fun f(): Int { val o = obj(); return v + o.next() * 10 + v * 100 } }
inline fun twice(b: () -> Int): Int = b() + b()
fun inlined(): Int { var n = 0; return twice { val o = object : P { override fun next(): Int { n++; return n } }; n * 10 + o.next() } }
inline fun last(a: Int, p: P): Int = p.next() * 10 + a
inline fun first(a: Int, p: P, b: Int): Int { val r = p.next(); return a * 100 + r * 10 + b }
fun inlineArgument(): String { var n = 0; val o = object : P { override fun next(): Int { n++; return n } }; return "" + last(n, o) + " " + first(n, o, n) }
val top = run { var n = 0; val o = object : P { override fun next(): Int { n++; return n } }; n + o.next() * 10 }
fun index(): Int { val a = intArrayOf(1, 20, 300); var i = 0; val o = object : P { override fun next(): Int { i++; return i } }; return a[i] + o.next() * 1000 + a[i] }
fun store(): String { val a = intArrayOf(0, 0, 0); var i = 0; val o = object : P { override fun next(): Int { i++; return i } }; a[i] = o.next(); a[i] += o.next(); return a.joinToString() }
fun compound(): Int { var n = 1; val o = object : P { override fun next(): Int { n = 50; return 2 } }; n += o.next(); return n }
fun deferred(): Int { var n = 1; val o = object : P { override fun next(): Int { n++; return n } }; try { return n * 10 + o.next() } finally { n = 9 } }

fun main() {
    println(direct()); println(inList()); println(passed()); println(returned()); println(delegated()); println(funInterface()); println(funObject())
    println(ownType()); println(readsOnly()); println(readsBefore()); println(readsThenWrites()); println(lambdaReads()); println(arguments()); println(template())
    println(initialiser()); println(list()); println(mutable()); println(nested()); println(ownVar()); println(viaLambda()); println(smartCast()); println(conditions())
    println(loop()); println(Box().f()); println(inlined()); println(inlineArgument()); println(top); println(index()); println(store()); println(compound()); println(deferred())
}
