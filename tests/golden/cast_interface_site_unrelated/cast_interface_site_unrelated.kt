import go.io.ByteReader
import go.io.Reader
import go.strings.newReader

// P-384: `is`, `!is`, `as` and `as?` between two interfaces that do not extend each other (`ip as InlineRejecter` of an `InlineParser`) are the type
// assertion of the site, as P-377 made them for an `Any` operand and a subtype target, when `go vet` accepts the assertion: vet rejects it ("impossible type
// assertion") when the Go method sets of the two have a method of the same Go name with different signatures, so no Go type can implement both. Such a pair
// keeps `rt.Is` / `rt.As` / `rt.AsOrNil` (correct, uncached), also as the temporary that the lowering made for it. Open classes and Go interfaces of a
// binding are Go interfaces too.
interface Parser {
    fun trigger(): Int
}

interface Rejecter {
    fun rejects(at: Int): Boolean
}

// the same Go method `Title() string` in both, declared twice: Go accepts the assertion
interface Titled {
    fun title(): String
}

interface Headed {
    fun title(): String
    fun level(): Int
}

// `Size() int` and `Size() int64`: no Go type has both, vet rejects `s.(Counted)`
interface Sized {
    fun size(): Int
}

interface Counted {
    fun size(): Long
}

// `Read(n int) int` and io.Reader's `Read(p []byte) (int, error)`
interface Chunked {
    fun read(n: Int): Int
}

// methods from a common superinterface are the same Go method: Go accepts the assertion
interface Keyed {
    fun key(): Int
}

interface Left : Keyed {
    fun left(): Int
}

interface Right : Keyed {
    fun right(): Int
}

// conflicts through a property (`Name() string` / `Name() int`) and through a superinterface (`Sized`'s `Size() int`)
interface Named {
    val name: String
}

interface Numbered {
    fun name(): Int
}

interface Box : Sized {
    fun open(): Boolean
}

// a member of a generic superinterface counts as a conflict (its Go signature depends on the type arguments): `Get() int` in both, rt all the same
interface Source<T> {
    fun get(): T
}

interface IntSource : Source<Int>

interface Getter {
    fun get(): Int
}

open class Shape(val name: String) {
    open fun area(): Int = 0
}

class Both(val n: Int) : Parser, Rejecter {
    override fun trigger(): Int = n
    override fun rejects(at: Int): Boolean = at > n
}

class Only(val n: Int) : Parser {
    override fun trigger(): Int = n
}

class Page(val t: String) : Titled, Headed {
    override fun title(): String = t
    override fun level(): Int = 1
}

class Plain(val t: String) : Titled {
    override fun title(): String = t
}

class SizedOnly : Sized {
    override fun size(): Int = 1
}

class Square(val side: Int) : Shape("square"), Rejecter {
    override fun area(): Int = side * side
    override fun rejects(at: Int): Boolean = at > side
}

class Circle : Shape("circle")

class Fixed(val n: Int) : Chunked {
    override fun read(n: Int): Int = this.n + n
}

class LeftRight(val k: Int) : Left, Right {
    override fun key(): Int = k
    override fun left(): Int = k - 1
    override fun right(): Int = k + 1
}

class Ints(val n: Int) : IntSource, Getter {
    override fun get(): Int = n
}

class Holder(val parser: Parser)

fun log(s: String): Int {
    println("log $s")
    return s.length
}

fun label(prefix: String, b: Boolean): String = "$prefix=$b"

fun allReject(ps: List<Parser>, at: Int): Boolean {
    for (p in ps) {
        if (!(p as Rejecter).rejects(at)) return false
    }
    return true
}

// conditions
fun cond(h: Holder): String {
    if (h.parser is Rejecter) return "rejecter"
    return "parser"
}

fun condNot(p: Parser, at: Int): String {
    if (p !is Rejecter || at < 0) return "no"
    return "yes"
}

// values
fun isValue(p: Parser): Boolean = p is Rejecter

fun isNotValue(p: Parser): Boolean {
    val b = p !is Rejecter
    return b
}

fun asValue(p: Parser): Boolean {
    val r = p as Rejecter
    return r.rejects(5)
}

fun asOrNilValue(p: Parser?): String {
    val r = p as? Rejecter
    return if (r == null) "none" else "r ${r.rejects(0)}"
}

fun asNullable(p: Parser?): Boolean = (p as Rejecter).rejects(0)

// arguments, receivers, templates, returns
fun isArgument(p: Parser): String = label("rejecter", p is Rejecter)

fun asReceiver(p: Parser, at: Int): Boolean = (p as Rejecter).rejects(at)

fun asTemplate(t: Titled): String = "level ${(t as Headed).level()} of ${t.title()}"

fun asOrNilReturn(t: Titled): Headed? = t as? Headed

// open classes: an open class operand, an open class target
fun shapeRejects(s: Shape): Boolean = s is Rejecter

fun parserShape(p: Parser): String = (p as? Shape)?.name ?: "no shape"

fun rejecterArea(r: Rejecter): Int = (r as Shape).area()

// a conflicting pair keeps rt: as a value, an argument, a receiver, a condition
fun conflictValue(s: Sized): Boolean {
    val b = s is Counted
    return b
}

fun conflictArgument(s: Sized): String = label("counted", s is Counted) + " " + ((s as? Counted) == null)

fun conflictReceiver(s: Sized): Long = (s as Counted).size()

fun conflictCondition(h: Holder, s: Sized): String {
    if (log("first") > 0 && s !is Counted) return "not counted"
    return "counted"
}

// the cast after the call stays where it is (P-377); a conflicting one is rt's cast there too
fun conflictOrder(s: Sized): Long = log("before") + (s as Counted).size()

fun leftToRight(l: Left): Int = (l as Right).right() + l.key()

fun namedNumbered(n: Named): Boolean = n is Numbered

fun boxCounted(b: Box): Boolean = b is Counted

fun sourceGetter(s: IntSource): Int = (s as Getter).get()

// Go interfaces of a binding: io.Reader and io.ByteReader have no method in common; Chunked's `Read` is not io.Reader's
fun byteReader(r: Reader): Boolean = r is ByteReader

fun chunkedReader(c: Chunked): Boolean = c is Reader

fun readerChunked(r: Reader): String = if ((r as? Chunked) == null) "no chunks" else "chunks"

fun report(label: String, f: () -> Any?) {
    try {
        println("$label: ${f()}")
    } catch (e: ClassCastException) {
        println("$label: ClassCastException ${e.message}")
    } catch (e: NullPointerException) {
        println("$label: NullPointerException ${e.message}")
    }
}

fun main() {
    val both = Both(2)
    val only = Only(1)
    report("all reject") { allReject(listOf(both, Both(5)), 6) }
    report("all reject miss") { allReject(listOf(both, Both(5)), 4) }
    report("all reject fail") { allReject(listOf(both, only), 6) }
    report("cond") { cond(Holder(both)) }
    report("cond miss") { cond(Holder(only)) }
    report("cond not") { condNot(only, 1) }
    report("cond not hit") { condNot(both, 1) }
    report("is value") { isValue(both) }
    report("is value miss") { isValue(only) }
    report("is not value") { isNotValue(only) }
    report("as value") { asValue(both) }
    report("as value fail") { asValue(only) }
    report("as? value") { asOrNilValue(both) }
    report("as? value miss") { asOrNilValue(only) }
    report("as? value null") { asOrNilValue(null) }
    report("as nullable") { asNullable(both) }
    report("as nullable null") { asNullable(null) }
    report("as nullable fail") { asNullable(only) }
    report("is argument") { isArgument(both) }
    report("is argument miss") { isArgument(only) }
    report("as receiver") { asReceiver(both, 3) }
    report("as receiver fail") { asReceiver(only, 3) }
    report("as template") { asTemplate(Page("intro")) }
    report("as template fail") { asTemplate(Plain("plain")) }
    report("as? return") { asOrNilReturn(Page("p"))?.level() }
    report("as? return miss") { asOrNilReturn(Plain("p")) }
    report("shape rejects") { shapeRejects(Square(2)) }
    report("shape rejects miss") { shapeRejects(Circle()) }
    report("parser shape") { parserShape(both) }
    report("rejecter area") { rejecterArea(Square(3)) }
    report("rejecter area fail") { rejecterArea(both) }
    report("conflict value") { conflictValue(SizedOnly()) }
    report("conflict argument") { conflictArgument(SizedOnly()) }
    report("conflict receiver") { conflictReceiver(SizedOnly()) }
    report("conflict condition") { conflictCondition(Holder(both), SizedOnly()) }
    report("conflict order") { conflictOrder(SizedOnly()) }
    report("left right") { leftToRight(LeftRight(3)) }
    report("named numbered") { namedNumbered(object : Named { override val name = "n" }) }
    report("box counted") { boxCounted(object : Box { override fun size(): Int = 0; override fun open(): Boolean = true }) }
    report("source getter") { sourceGetter(Ints(4)) }
    report("byte reader") { byteReader(newReader("abc")) }
    report("chunked reader") { chunkedReader(Fixed(1)) }
    report("reader chunked") { readerChunked(newReader("abc")) }
}
