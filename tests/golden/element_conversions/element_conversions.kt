// P-768: an element that a collection, an array, a map, a channel or a sequence stores, and the value of a lambda, is converted to the element type as it is for a variable
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
import kotlinx.coroutines.flow.*

interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Bag(val xs: List<Sq>) : Iterable<Sq> { override fun iterator(): Iterator<Sq> = xs.iterator() }
class SqIt(var n: Int) : Iterator<Sq> { override fun hasNext() = n > 0; override fun next() = Sq(n--) }
fun show(x: Iterable<Shape>): String = "" + x.sumOf { it.area() }
fun showInts(x: Iterable<Int>): String = "" + x.sum()
fun show(x: Iterator<Shape>): String = "" + x.next().area()
fun showT(x: Pair<Shape, Int>): String = "" + (x.first.area() + x.second)
fun showT(x: Triple<Int, Shape, List<Int>>): String = "" + (x.first + x.second.area())

// a class of the program as an Iterable of other elements
fun bagAdd(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableListOf<Iterable<Shape>>(); r.add(v); return show(r[0]) }
fun bagAddat(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableListOf<Iterable<Shape>>(); r.add(0, v); return show(r[0]) }
fun bagSetat(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableListOf<Iterable<Shape>>(w); r[0] = v; return show(r[0]) }
fun bagMap(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).map<Bag, Iterable<Shape>> { it }; return show(r[0]) }
fun bagMapidx(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).mapIndexed<Bag, Iterable<Shape>> { _, x -> x }; return show(r[0]) }
fun bagMapnn(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).mapNotNull<Bag, Iterable<Shape>> { it }; return show(r[0]) }
fun bagMapto(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).mapTo(mutableListOf<Iterable<Shape>>()) { it }; return show(r[0]) }
fun bagMapif(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).map<Bag, Iterable<Shape>> { if (b) it else w }; return show(r[0]) }
fun bagMapif2(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).map<Bag, Iterable<Shape>> { if (!b) return@map w; it }; return show(r[0]) }
fun bagMapwhen(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(1).map<Int, Iterable<Shape>> { when (it) { 1 -> v; else -> w } }; return show(r[0]) }
fun bagMaptry(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(1).map<Int, Iterable<Shape>> { try { v } finally { } }; return show(r[0]) }
fun bagFlatmap(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(1).flatMap<Int, Iterable<Shape>> { listOf<Iterable<Shape>>(v) }; return show(r[0]) }
fun bagListof(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf<Iterable<Shape>>(v, w); return show(r[0]) }
fun bagListofnn(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOfNotNull<Iterable<Shape>>(v); return show(r[0]) }
fun bagArrayof(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = arrayOf<Iterable<Shape>>(v, w); return show(r[0]) }
fun bagArrayset(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = arrayOf<Iterable<Shape>>(w); r[0] = v; return show(r[0]) }
fun bagArrayinit(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = Array<Iterable<Shape>>(2) { v }; return show(r[1]) }
fun bagListinit(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = List<Iterable<Shape>>(2) { v }; return show(r[1]) }
fun bagBuildlist(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = buildList<Iterable<Shape>> { add(v) }; return show(r[0]) }
fun bagBuildmap(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = buildMap<String, Iterable<Shape>> { put("a", v) }; return show(r.getValue("a")) }
fun bagMapset(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Shape>>(); r["a"] = v; return show(r.getValue("a")) }
fun bagMapput(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Shape>>(); r.put("a", v); return show(r.getValue("a")) }
fun bagMapof(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mapOf<String, Iterable<Shape>>("a" to v); return show(r.getValue("a")) }
fun bagOrput(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Shape>>(); return show(r.getOrPut("a") { v }) }
fun bagOrdef(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Shape>>(); return show(r.getOrDefault("a", v)) }
fun bagOrelse(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Shape>>(); return show(r.getOrElse("a") { v }) }
fun bagMapvalues(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mapOf("a" to v).mapValues<String, Bag, Iterable<Shape>> { it.value }; return show(r.getValue("a")) }
fun bagAssocwith(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf("a").associateWith<String, Iterable<Shape>> { v }; return show(r.getValue("a")) }
fun bagAssocby(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).associateBy<Bag, String, Iterable<Shape>>({ "a" }, { it }); return show(r.getValue("a")) }
fun bagGroupby(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).groupBy<Bag, String, Iterable<Shape>>({ "a" }, { it }); return show(r.getValue("a")[0]) }
fun bagMapplus(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = mapOf<String, Iterable<Shape>>() + ("a" to v); return show(r.getValue("a")) }
fun bagFold(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(1).fold<Int, Iterable<Shape>>(w) { _, _ -> v }; return show(r) }
fun bagZip(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).zip<Bag, Int, Iterable<Shape>>(listOf(1)) { a, _ -> a }; return show(r[0]) }
fun bagRun(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = run<Iterable<Shape>> { v }; return show(r) }
fun bagCatching(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = runCatching<Iterable<Shape>> { v }; return show(r.getOrThrow()) }
fun bagDeque(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = ArrayDeque<Iterable<Shape>>(); r.addLast(v); r.addFirst(v); return show(r[0]) }
fun bagSeq(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = sequence<Iterable<Shape>> { yield(v) }; return show(r.first()) }
fun bagFill(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = arrayOf<Iterable<Shape>>(w); r.fill(v); return show(r[0]) }
fun bagChan(v: Bag, w: Iterable<Shape>, b: Boolean): String { return runBlocking { val c = Channel<Iterable<Shape>>(1); c.send(v); show(c.receive()) } }
fun bagFlow(v: Bag, w: Iterable<Shape>, b: Boolean): String { return runBlocking { val c = flow<Iterable<Shape>> { emit(v) }; show(c.first()) } }
fun bagChunk(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(1, 2).chunked<Int, Iterable<Shape>>(2) { if (it.size == 2) v else w }; return show(r[0]) }
fun bagNest(v: Bag, w: Iterable<Shape>, b: Boolean): String { val r = listOf(v).map<Bag, List<Iterable<Shape>>> { x -> listOf(x).map<Bag, Iterable<Shape>> { it } }; return show(r[0][0]) }

// a list as an Iterable
fun listAdd(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = mutableListOf<Iterable<Int>>(); r.add(v); return showInts(r[0]) }
fun listSetat(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = mutableListOf<Iterable<Int>>(w); r[0] = v; return showInts(r[0]) }
fun listMap(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = listOf(v).map<List<Int>, Iterable<Int>> { it }; return showInts(r[0]) }
fun listListofnn(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = listOfNotNull<Iterable<Int>>(v); return showInts(r[0]) }
fun listArrayof(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = arrayOf<Iterable<Int>>(v, w); return showInts(r[0]) }
fun listBuildlist(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = buildList<Iterable<Int>> { add(v) }; return showInts(r[0]) }
fun listMapset(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Int>>(); r["a"] = v; return showInts(r.getValue("a")) }
fun listOrput(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = mutableMapOf<String, Iterable<Int>>(); return showInts(r.getOrPut("a") { v }) }
fun listSeq(v: List<Int>, w: Iterable<Int>, b: Boolean): String { val r = sequence<Iterable<Int>> { yield(v) }; return showInts(r.first()) }
fun listChan(v: List<Int>, w: Iterable<Int>, b: Boolean): String { return runBlocking { val c = Channel<Iterable<Int>>(1); c.send(v); showInts(c.receive()) } }

// a class of the program as an Iterator of other elements
fun iterAdd(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = mutableListOf<Iterator<Shape>>(); r.add(v); return show(r[0]) }
fun iterSetat(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = mutableListOf<Iterator<Shape>>(w); r[0] = v; return show(r[0]) }
fun iterMap(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = listOf(v).map<SqIt, Iterator<Shape>> { it }; return show(r[0]) }
fun iterListofnn(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = listOfNotNull<Iterator<Shape>>(v); return show(r[0]) }
fun iterArrayof(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = arrayOf<Iterator<Shape>>(v, w); return show(r[0]) }
fun iterBuildlist(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = buildList<Iterator<Shape>> { add(v) }; return show(r[0]) }
fun iterMapset(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterator<Shape>>(); r["a"] = v; return show(r.getValue("a")) }
fun iterOrput(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = mutableMapOf<String, Iterator<Shape>>(); return show(r.getOrPut("a") { v }) }
fun iterSeq(v: SqIt, w: Iterator<Shape>, b: Boolean): String { val r = sequence<Iterator<Shape>> { yield(v) }; return show(r.first()) }
fun iterChan(v: SqIt, w: Iterator<Shape>, b: Boolean): String { return runBlocking { val c = Channel<Iterator<Shape>>(1); c.send(v); show(c.receive()) } }

// a tuple with a type parameter
fun <T : Shape> pairAdd(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = mutableListOf<Pair<Shape, Int>>(); r.add(v); return showT(r[0]) }
fun <T : Shape> pairSetat(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = mutableListOf<Pair<Shape, Int>>(w); r[0] = v; return showT(r[0]) }
fun <T : Shape> pairMap(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = listOf(v).map<Pair<T, Int>, Pair<Shape, Int>> { it }; return showT(r[0]) }
fun <T : Shape> pairListofnn(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = listOfNotNull<Pair<Shape, Int>>(v); return showT(r[0]) }
fun <T : Shape> pairArrayof(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = arrayOf<Pair<Shape, Int>>(v, w); return showT(r[0]) }
fun <T : Shape> pairBuildlist(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = buildList<Pair<Shape, Int>> { add(v) }; return showT(r[0]) }
fun <T : Shape> pairMapset(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = mutableMapOf<String, Pair<Shape, Int>>(); r["a"] = v; return showT(r.getValue("a")) }
fun <T : Shape> pairOrput(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = mutableMapOf<String, Pair<Shape, Int>>(); return showT(r.getOrPut("a") { v }) }
fun <T : Shape> pairSeq(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { val r = sequence<Pair<Shape, Int>> { yield(v) }; return showT(r.first()) }
fun <T : Shape> pairChan(v: Pair<T, Int>, w: Pair<Shape, Int>, b: Boolean): String { return runBlocking { val c = Channel<Pair<Shape, Int>>(1); c.send(v); showT(c.receive()) } }

// a Triple with a type parameter
fun <T : Shape> tripleAdd(v: Triple<Int, T, List<Int>>, w: Triple<Int, Shape, List<Int>>, b: Boolean): String { val r = mutableListOf<Triple<Int, Shape, List<Int>>>(); r.add(v); return showT(r[0]) }
fun <T : Shape> tripleMap(v: Triple<Int, T, List<Int>>, w: Triple<Int, Shape, List<Int>>, b: Boolean): String { val r = listOf(v).map<Triple<Int, T, List<Int>>, Triple<Int, Shape, List<Int>>> { it }; return showT(r[0]) }
fun <T : Shape> tripleMapset(v: Triple<Int, T, List<Int>>, w: Triple<Int, Shape, List<Int>>, b: Boolean): String { val r = mutableMapOf<String, Triple<Int, Shape, List<Int>>>(); r["a"] = v; return showT(r.getValue("a")) }

// arguments: a vararg, a default value, a field, an entry of a map, `!!` in an inline function
fun total(vararg xs: Iterable<Shape>) = xs.sumOf { x -> x.sumOf { it.area() } }
fun defaults(b: Bag, x: Iterable<Shape> = b, ys: List<Iterable<Shape>> = listOf(b, b)) = x.sumOf { it.area() } + ys.size
data class Holder(val x: Iterable<Shape>, val p: Pair<Shape, Int>)
fun <T : Shape> holder(b: Bag, p: Pair<T, Int>) = Holder(b, p)
inline fun <T : Any> must(x: T?): List<T> { val r = mutableListOf<T>(); r.add(x!!); return r }
fun <T : Shape> mustPair(v: Pair<T, Int>?): List<Pair<Shape, Int>> = must<Pair<Shape, Int>>(v)
fun <T> literal(x: T): Pair<T, Iterable<T>> = Pair(x, listOf(x))
fun <T> copied(p: Pair<T, List<T>>): Pair<T, Iterable<T>> = Pair<T, Iterable<T>>(p.first, p.second)
fun area(e: Map.Entry<String, Shape>) = e.value.area()

fun main() {
    println("bagAdd " + bagAdd(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagAddat " + bagAddat(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagSetat " + bagSetat(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMap " + bagMap(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapidx " + bagMapidx(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapnn " + bagMapnn(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapto " + bagMapto(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapif " + bagMapif(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapif2 " + bagMapif2(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapwhen " + bagMapwhen(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMaptry " + bagMaptry(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagFlatmap " + bagFlatmap(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagListof " + bagListof(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagListofnn " + bagListofnn(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagArrayof " + bagArrayof(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagArrayset " + bagArrayset(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagArrayinit " + bagArrayinit(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagListinit " + bagListinit(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagBuildlist " + bagBuildlist(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagBuildmap " + bagBuildmap(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapset " + bagMapset(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapput " + bagMapput(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapof " + bagMapof(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagOrput " + bagOrput(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagOrdef " + bagOrdef(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagOrelse " + bagOrelse(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapvalues " + bagMapvalues(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagAssocwith " + bagAssocwith(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagAssocby " + bagAssocby(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagGroupby " + bagGroupby(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagMapplus " + bagMapplus(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagFold " + bagFold(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagZip " + bagZip(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagRun " + bagRun(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagCatching " + bagCatching(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagDeque " + bagDeque(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagSeq " + bagSeq(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagFill " + bagFill(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagChan " + bagChan(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagFlow " + bagFlow(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagChunk " + bagChunk(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("bagNest " + bagNest(Bag(listOf(Sq(1), Sq(2))), Bag(listOf(Sq(1), Sq(7))), true))
    println("listAdd " + listAdd(listOf(1, 2), listOf(1, 7), true))
    println("listSetat " + listSetat(listOf(1, 2), listOf(1, 7), true))
    println("listMap " + listMap(listOf(1, 2), listOf(1, 7), true))
    println("listListofnn " + listListofnn(listOf(1, 2), listOf(1, 7), true))
    println("listArrayof " + listArrayof(listOf(1, 2), listOf(1, 7), true))
    println("listBuildlist " + listBuildlist(listOf(1, 2), listOf(1, 7), true))
    println("listMapset " + listMapset(listOf(1, 2), listOf(1, 7), true))
    println("listOrput " + listOrput(listOf(1, 2), listOf(1, 7), true))
    println("listSeq " + listSeq(listOf(1, 2), listOf(1, 7), true))
    println("listChan " + listChan(listOf(1, 2), listOf(1, 7), true))
    println("iterAdd " + iterAdd(SqIt(3), SqIt(3), true))
    println("iterSetat " + iterSetat(SqIt(3), SqIt(3), true))
    println("iterMap " + iterMap(SqIt(3), SqIt(3), true))
    println("iterListofnn " + iterListofnn(SqIt(3), SqIt(3), true))
    println("iterArrayof " + iterArrayof(SqIt(3), SqIt(3), true))
    println("iterBuildlist " + iterBuildlist(SqIt(3), SqIt(3), true))
    println("iterMapset " + iterMapset(SqIt(3), SqIt(3), true))
    println("iterOrput " + iterOrput(SqIt(3), SqIt(3), true))
    println("iterSeq " + iterSeq(SqIt(3), SqIt(3), true))
    println("iterChan " + iterChan(SqIt(3), SqIt(3), true))
    println("pairAdd " + pairAdd(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairSetat " + pairSetat(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairMap " + pairMap(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairListofnn " + pairListofnn(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairArrayof " + pairArrayof(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairBuildlist " + pairBuildlist(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairMapset " + pairMapset(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairOrput " + pairOrput(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairSeq " + pairSeq(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("pairChan " + pairChan(Pair(Sq(2), 5), Pair(Sq(7), 5), true))
    println("tripleAdd " + tripleAdd(Triple(1, Sq(2), listOf(3)), Triple(1, Sq(7), listOf(3)), true))
    println("tripleMap " + tripleMap(Triple(1, Sq(2), listOf(3)), Triple(1, Sq(7), listOf(3)), true))
    println("tripleMapset " + tripleMapset(Triple(1, Sq(2), listOf(3)), Triple(1, Sq(7), listOf(3)), true))
    val b = Bag(listOf(Sq(1), Sq(2)))
    println(total(b, listOf(Sq(3)), b.xs))
    println(defaults(b))
    println(holder(b, Sq(3) to 1).p.first.area())
    println(mustPair(Sq(3) to 1)[0].first.area())
    println(literal(4).second.sum() + copied(5 to listOf(5, 6)).second.sum())
    println(area(mapOf("a" to Sq(2)).entries.first { it.key == "a" }))
    println(mapOf<Int, Iterable<Int>>(1 to listOf(1, 2)).entries.first { it.key == 1 }.value.sum())
}
