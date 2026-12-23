// P-445 (MQ-002): a member whose Go name would be a method that Go calls by itself (`String() string` of fmt.Stringer, `Error() string`, `GoString() string`,
// the `HashCode()` and `Equals(any)` of rt) gets `_`: only `toString`, `hashCode` and `equals` are those methods
class Cursor(var pos: Int) {
    fun string(): String { pos++; return "s$pos" }
}

interface Show { fun string(): String }
interface Failure { val error: String }

class Text(val n: Int) : Show { override fun string() = "text $n" }
class Outcome(override val error: String) : Failure
class Dump(val n: Int) { fun goString(): String = "go $n" }

// next to a toString of the class: its `String()` stays, the other one yields, whatever its signature is
class Both(val n: Int) { fun string(): String = "member"; override fun toString(): String = "both $n" }
class Radix(val n: Int) { fun string(radix: Int): String = n.toString(radix); override fun toString(): String = "radix $n" }
data class Tag(val string: String, val n: Int)
@JvmInline value class Name(val string: String)
enum class Mode { ON, OFF; fun string(): String = "mode " + name }

// an implementer or a subclass may have the toString
open class Shape { open fun string(sides: Int): String = "shape $sides" }
class Square : Shape() { override fun toString() = "square" }

// `T` may be String, the Go method of Box[string] then has the signature
class Box<T>(val v: T) { fun string(): T = v }

// another signature is no method that Go looks for: the name stays
class Log { fun error(message: String) = println("error: $message"); fun string(key: String): String = "<$key>" }

class Key(val k: Int) {
    fun HashCode(): Int = 7
    fun equals(o: Key): Boolean = false
    override fun equals(other: Any?): Boolean = other is Key && other.k == k
    override fun hashCode(): Int = k
}

class Refused(val code: Int) : Exception("refused") {
    fun `is`(o: Any?): Boolean = o == null
    fun `as`(o: Any?): Boolean = o != null
}

fun default(x: Any, type: String): Boolean = x.toString().startsWith("$type@")

fun main() {
    val c = Cursor(0)
    println("$c".startsWith("Cursor@"))
    println(c.pos)
    println(c.string())
    println(c.pos)
    val s: Show = Text(1)
    println(default(s, "Text")); println(s.string())
    val f: Failure = Outcome("broken")
    println(default(f, "Outcome")); println(f.error)
    println(default(Dump(1), "Dump")); println(Dump(1).goString())
    println(Both(1)); println(Both(1).string())
    println(Radix(10)); println(Radix(10).string(2))
    println(Tag("a", 1)); println(Tag("a", 1).string)
    println(Name("n")); println(Name("n").string)
    println(Mode.ON); println(Mode.ON.string())
    println(Square()); println(Square().string(4))
    println(default(Box("q"), "Box")); println(Box("q").string())
    Log().error("late"); println(Log().string("k"))
    val k: Any = Key(1)
    println(k == Key(1)); println(k.hashCode()); println(Key(1).HashCode()); println(Key(1).equals(Key(1)))
    println(Refused(1).`is`(null)); println(Refused(1).`as`(null))
}
