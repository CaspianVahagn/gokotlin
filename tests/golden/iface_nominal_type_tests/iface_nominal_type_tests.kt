import go.fmt.Stringer
import go.io.Writer
import go.strings.Builder

// P-354 (Q834): `is` / `as` / `as?` / `when` of a Kotlin interface answer as Kotlin does (nominally), also when another type has the interface's
// Go method set: every interface of the program has a marker method (`IsNamed_()`) that only its implementers have.

// no members of its own: an implementer of BufWriter has every method of Deep
interface BufWriter : Writer {
    fun flush()
}

interface Deep : BufWriter

// every method is a Go method with its Go signature (no twin): a Go *strings.Builder has String()
interface S : Stringer

// a member of its own, and a Go *strings.Builder has Len() int
interface Sized {
    fun len(): Int
}

// two interfaces with the same members
interface Named {
    fun label(): String
}

interface Labelled {
    fun label(): String
}

class Dog : Named {
    override fun label() = "dog"

    // a user member named like the marker is renamed, the marker keeps its name
    fun IsNamed_(): String = "user IsNamed_"
}

class Tag : Labelled {
    override fun label() = "tag"
}

// no interface at all, the same method
class Plain {
    fun label() = "plain"
}

// through a subinterface, an open class, a subclass, an object, a value class, a companion, a delegate
interface Pet : Named

class Cat : Pet {
    override fun label() = "cat"
}

open class Animal : Named {
    override fun label() = "animal"
}

class Cow : Animal()

object Solo : Named {
    override fun label() = "solo"
}

value class Id(val v: Int) : Named {
    override fun label() = "id " + v
}

class Registry {
    companion object : Named {
        override fun label() = "registry"
    }
}

class Wrapped(n: Named) : Named by n

enum class Color : Labelled {
    RED, GREEN;

    override fun label() = name.lowercase()
}

// two fun interfaces with the same method: a lambda of one is not the other
fun interface Check {
    fun ok(x: Int): Boolean
}

fun interface Probe {
    fun ok(x: Int): Boolean
}

// a private interface (an unexported marker) and a generic one
private interface Hidden {
    fun label(): String
}

private class Secret : Hidden {
    override fun label() = "secret"
}

interface Source<T> {
    fun get(): T
}

class Ints : Source<Int> {
    override fun get() = 7
}

class Show : S {
    override fun string() = "show"
}

class Measured : Sized {
    override fun len() = 3
}

class Buf(private val out: Builder) : Deep {
    override fun write(p: ByteArray): Int {
        out.writeString(p.decodeToString())
        return p.size
    }

    override fun flush() {}
}

// the order of the branches matters: an earlier branch must not take a value that is not of its type
fun kind(x: Any): String = when (x) {
    is Deep -> "deep"
    is BufWriter -> "buf"
    is Labelled -> "labelled " + x.label()
    is Named -> "named " + x.label()
    is S -> "s"
    is Sized -> "sized"
    is Probe -> "probe"
    is Check -> "check"
    else -> "other"
}

inline fun <reified T> isA(x: Any): Boolean = x is T

fun main() {
    val anon = object : BufWriter {
        override fun write(p: ByteArray): Int = p.size

        override fun flush() {}
    }
    val sb = Builder()
    sb.writeString("go")
    val go: Any = sb
    val values = listOf<Any>(anon, Buf(Builder()), go, Show(), Measured(), Dog(), Tag(), Plain(), Cat(), Cow(), Solo, Id(4), Registry, Wrapped(Dog()),
        Color.GREEN, Check { it > 0 }, Probe { it < 0 }, Secret(), Ints())
    for (v in values) println(kind(v))

    // the cases of the ticket: an object : BufWriter is no Deep, a Go *strings.Builder no S
    println((anon as Any) is Deep)
    println((anon as Any) is BufWriter)
    println(go is S)
    println(go is Sized)
    println(go is Stringer)
    println(go !is S)

    // identical members, no relation
    val dog: Any = Dog()
    val plain: Any = Plain()
    println(dog is Labelled)
    println(plain is Named)
    println(plain is Labelled)
    println((Tag() as Any) is Named)
    println((Check { true } as Any) is Probe)
    println((Secret() as Any) is Named)
    println((Dog() as Any) is Hidden)
    println((Secret() as Any) is Hidden)

    // positive: through a subinterface, a subclass, an object, a value class, a companion, a delegate, an enum
    println(listOf<Any>(Cat(), Cow(), Solo, Id(1), Registry, Wrapped(Solo)).all { it is Named })
    println((Color.RED as Any) is Labelled)
    println(isA<Named>(dog))
    println(isA<Named>(plain))
    println(values.filterIsInstance<Named>().size)
    println(values.filterIsInstance<Labelled>().size)

    // as?: null for what is not an instance
    println((plain as? Named)?.label())
    println((dog as? Named)?.label())
    println((go as? S) == null)
    println((anon as Any as? Deep) == null)

    // as: the ClassCastException of Kotlin
    try {
        println((plain as Named).label())
    } catch (e: ClassCastException) {
        println("CCE Named")
    }
    try {
        println((go as S).string())
    } catch (e: ClassCastException) {
        println("CCE S")
    }
    try {
        (anon as Any as Deep).flush()
    } catch (e: ClassCastException) {
        println("CCE Deep")
    }
    println((dog as Named).label())

    // a smart cast after the test reads the member
    for (v in listOf<Any>(dog, plain, Tag())) if (v is Named) println("smart " + v.label()) else println("not named")
    println(Dog().IsNamed_())
}
