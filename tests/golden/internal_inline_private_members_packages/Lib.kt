package lib

// P-826: private members, constructors and companions behind `internal inline` functions that another package calls

class Counter private constructor(private var n: Int, val name: String) {
    private val log = mutableListOf<String>()
    private var hidden = 1
        get() = field + 100
    var shown = 0
        private set
    private lateinit var late: String
    private fun step(by: Int = n + 1): Int { n += by; return n }
    private val double: Int get() = n * 2
    private fun String.tagged() = "$name:$this"
    private operator fun get(i: Int) = name[i]
    private operator fun plus(o: Counter) = Counter(n + o.n, name + o.name)
    private operator fun component1() = name
    private fun note(s: String) { log += s }

    internal inline fun run(o: Counter, f: (Any?) -> Unit) {
        n++; f(n); f(step()); f(step(10)); f(double); note("run"); f(log.size)
        hidden = 5; f(hidden); shown = 9; shown += 1
        try { f(late) } catch (e: Exception) { f("not set") }
        late = "set"; f(late)
        f("s".tagged()); f(this[0]); f((this + o).name)
        val (first) = this; f(first)
        val reader = object : Reader { override fun read() = "read $n" }
        f(reader.read())
    }

    companion object {
        private var made = 0
        private const val START = 3
        private fun nameOf(i: Int) = "c$i"
        internal inline fun create(f: (Counter) -> Unit) { made++; f(Counter(START, nameOf(made))) }
    }
}

interface Reader { fun read(): String }

object Registry {
    private val items = mutableMapOf<String, Int>()
    private fun key(s: String) = s.uppercase()
    internal inline fun put(s: String, v: () -> Int) { items[key(s)] = v(); println(items[key(s)]) }
}

class Node<K : Comparable<K>, V>(private val k: K, private var v: V?) {
    private fun larger(o: Node<K, V>) = k > o.k
    private fun <R> with(r: R): Pair<K, R> = k to r
    internal inline fun all(o: Node<K, V>, f: (Any?) -> Unit) { f(larger(o)); f(v); v = null; f(v); f(with(3)); f(k) }
}

open class Base(private var secret: Int) {
    private fun reveal(): Int = secret
    protected open fun shown(): Int = secret + 1
    internal inline fun open(f: (Int) -> Unit) { secret++; f(secret); f(reveal()); f(shown()) }
}

data class Point(private val x: Int, private val y: String) {
    internal inline fun parts(f: (Int, String) -> Unit) { val (a, b) = this; f(a, b); f(x, y) }
}

enum class Level(private val code: Int) {
    LOW(1), HIGH(2);
    private fun twice() = code * 2
    internal inline fun codes(f: (Int) -> Unit) { f(code); f(twice()) }
}

value class Id private constructor(private val raw: String) {
    private fun up() = raw.uppercase()
    internal inline fun show(f: (String) -> Unit) { f(raw); f(up()) }
    companion object { internal inline fun of(s: String, f: (Id) -> Unit) { f(Id("$s!")) } }
}

// the private name stays unexported: this class is no `Closer`
interface Closer { fun close() }
class Door { private fun close() = println("closed"); internal inline fun shut(f: () -> Unit) { f(); close() } }
