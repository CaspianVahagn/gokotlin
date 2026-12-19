package lib

// P-198c: a library whose program is compiled against its header; the program's Go must be the one of the compile with the library's sources

// a final class: a field with a private setter, a method with a default
class Counter(start: Int) {
    var count = start
        private set

    fun inc(by: Int = 1) {
        count += by
    }
}

// an open class that the program extends: a protected open member, an open member that calls it, a final member
open class Shape(val name: String) {
    protected open fun sides(): Int = 0
    open fun describe(): String = "$name with ${sides()} sides"
    fun area(): Int = sides() * 10
}

// an abstract class with an abstract property
abstract class Animal {
    abstract val legs: Int
    fun walk() = "walks on $legs"
}

// a sealed hierarchy that the program matches exhaustively
sealed interface Event
data class Click(val x: Int, val y: Int) : Event
object Quit : Event
class Key(val code: Char) : Event

// a data class that only the program uses as a map key
data class Point(val x: Int, val y: Int)

// a generic class that the library star-projects: the header records the erased interface (`erased=BoxAny`)
class Box<T>(val item: T) {
    fun <R> map(f: (T) -> R): Box<R> = Box(f(item))
}

fun describeBox(b: Box<*>): String = "box of ${b.item}"

fun describeBoxes(): List<String> = listOf(describeBox(Box(1)), describeBox(Box("s").map { it + "!" }))

// an inline function that the program references with ::
@Suppress("NOTHING_TO_INLINE")
inline fun double(x: Int): Int = x * 2

// a default that names private declarations: the program calls the P-230 helper
private val prefix = ">"
private fun decorate(s: String) = "[$s]"
fun label(text: String, mark: String = prefix + decorate(text)) = "$mark $text"

// overloads: mangled names
fun render(x: Int) = "int:$x"
fun render(x: String) = "str:$x"
fun render(p: Point) = "point:${p.x},${p.y}"

// a clash: the class keeps `Item`, the function is `Item_2`
class Item(val id: Int)
fun item(id: Int) = Item(id)

// an extension property
val String.shout: String get() = uppercase() + "!"

// an object whose initialiser runs code: its value is an accessor
object Registry {
    private val names = mutableListOf<String>()

    init {
        names += "boot"
    }

    fun add(n: String) {
        names += n
    }

    val size: Int get() = names.size
}

// a companion that initialises lazily, with a const and a default that names the const
class Config(val level: Int) {
    companion object {
        const val DEFAULT = 3
        val made = mutableListOf<Int>()

        init {
            made += 0
        }

        fun create(level: Int = DEFAULT): Config {
            made += level
            return Config(level)
        }
    }
}

enum class Color(val rgb: Int) {
    RED(1),
    GREEN(2) {
        override fun warm() = false
    };

    open fun warm() = true
}

fun interface Check {
    fun test(x: Int): Boolean
}

fun countIf(xs: List<Int>, c: Check): Int = xs.count { c.test(it) }

// an interface with a default method and a property that the program implements
interface Greeter {
    val who: String
    fun greet(): String = "hi $who"
}

@Throws(IllegalArgumentException::class)
fun parse(s: String): Int = s.toIntOrNull() ?: throw IllegalArgumentException("bad $s")

fun sum(vararg xs: Int) = xs.sum()

// a private top-level function that the program never sees
private fun unused() = 0
