// P-816: Go holds the value of a defined type (`scanner.ErrorList`, `slog.Level`) itself, so where a pointer-receiver method can only change a copy, the build warns. What is meant to work with a copy
// compiles without a word: a copy that is returned, stored or given away, and a value that nobody else holds.
import go.go.scanner.ErrorList
import go.go.token.Position
import go.log.slog.Level
import go.log.slog.LevelInfo
import go.log.slog.LevelWarn

interface HasList { val list: ErrorList }
class Impl : HasList { override val list = ErrorList() }

abstract class Base { protected val list = ErrorList(); lateinit var late: ErrorList; fun size() = list.len() }
class Derived : Base() { fun fill() { list.add(Position(), "lost"); late = ErrorList(); late.add(Position(), "lost") } }
class Box<T>(var value: T?)

class Holder {
    val list = ErrorList()
    var other = ErrorList()
    var level = LevelInfo
    val computed: ErrorList get() = list
    val delayed by lazy { ErrorList() }
    fun current(): ErrorList = list
    fun reset(): String { other = ErrorList(); return "reset" }
}

fun parameter(l: ErrorList) { l.add(Position(), "lost"); println(l.len()) }
fun nullable(l: ErrorList?) { l?.add(Position(), "seen or lost") }
fun ErrorList.receiver() { add(Position(), "lost") }
fun xs(h: Holder) = listOf(h)
fun either(h: Holder, first: Boolean): ErrorList? { if (first) return h.list; return null }
inline fun chosen(h: Holder, first: Boolean): ErrorList? { if (first) return h.list; if (h.other.len() > 5) return null; return h.other }
inline fun chosenValue(h: Holder, first: Boolean): ErrorList { if (first) return h.list; println("other"); return h.other }
fun elements(xs: List<ErrorList>, m: MutableMap<String, ErrorList>) {
    xs[0].add(Position(), "lost")
    for (x in xs) x.add(Position(), "lost")
    xs.forEach { it.add(Position(), "lost") }
    xs.firstOrNull()?.add(Position(), "lost")
    m["a"]?.add(Position(), "lost")
    println("${xs[0].len()} ${m["a"]?.len()}")
}

fun lost() {
    val h = Holder()
    parameter(h.list)
    nullable(h.list)
    var n: ErrorList? = ErrorList()
    nullable(n)
    println("${h.list.len()} ${n?.len()}")
    h.list.receiver()
    elements(listOf(h.list), mutableMapOf("a" to h.list))
    h.computed.add(Position(), "lost")
    h.delayed.add(Position(), "lost")
    h.current().add(Position(), "lost")
    val i: HasList = Impl()
    i.list.add(Position(), "lost")
    val c = h.list
    c.add(Position(), "lost")
    println("${c.len()} ${h.list.len()} ${h.delayed.len()} ${i.list.len()}")
    either(h, true)?.add(Position(), "lost")
    with(chosenValue(h, xs(h).size > 0)) { add(Position(), "lost"); add(Position(), "lost") }
    println(h.list.len())
    val d = Derived()
    d.fill()
    val b = Box(ErrorList())
    b.value?.add(Position(), "lost")
    println("${d.size()} ${b.value?.len()}")
    val own: ErrorList? = h.list
    own?.add(Position(), "lost")
    println("${own?.len()} ${h.list.len()}")
    val any: Any = h.list
    if (any is ErrorList) any.add(Position(), "lost")
    // the receiver is the list from before `reset`, as in Kotlin
    with(h.other) { add(Position(), h.reset()); add(Position(), "to the old one") }
    println(h.other.len())
}

fun parsed(level: Level, text: String): Level { level.unmarshalText(text.encodeToByteArray()); return level }
fun ErrorList.with(text: String): ErrorList { add(Position(), text); return this }
inline fun ErrorList.addAll(vararg texts: String) { for (t in texts) add(Position(), t) }
fun fresh(): ErrorList { val l = ErrorList(); l.add(Position(), "fresh"); return l }
fun defaultLevel(): Level = LevelWarn

fun wanted(args: List<String>) {
    val h = Holder()
    chosen(h, args.isEmpty())?.add(Position(), "x")
    chosen(h, args.size > 1)?.let { it.add(Position(), "x"); it.add(Position(), "y") }
    println("${h.list.len()} ${h.other.len()}")
    h.level = parsed(h.level, "ERROR")
    println(h.level.string())
    var copy = h.level
    copy.unmarshalText("WARN".encodeToByteArray())
    h.level = copy
    println(h.level.string())
    println("${h.list.with("a").len()} ${h.list.len()}")
    h.list.addAll("a", "b")
    println(h.list.len())
    val xs = mutableListOf(ErrorList(), ErrorList())
    for ((i, x) in xs.withIndex()) { x.add(Position(), "x"); xs[i] = x }
    println(xs.map { it.len() })
    fresh().add(Position(), "x")
    println(fresh().apply { add(Position(), "y") }.len())
    println(runCatching { defaultLevel().unmarshalText("nonsense".encodeToByteArray()) }.isFailure)
}

fun main() {
    lost()
    wanted(emptyList())
}
