// P-726: `super.toString()`, `super.equals()`, `super.hashCode()`, `super.message` and `super.cause` where no class of the program above has the member

open class Base : Exception("b") {
    override fun toString() = "Base<" + super.toString() + ">"
}

class Kid : Base() {
    override fun toString() = "Kid<" + super.toString() + ">"
}

open class Mid : Base()

class Leaf : Mid() {
    override fun toString() = "Leaf<" + super.toString() + ">"
}

open class Plain(m: String?) : IllegalStateException(m)

class PlainKid : Plain(null) {
    override fun toString() = "PlainKid<" + super.toString() + ">"
}

data class Data(val code: Int) : RuntimeException("d$code") {
    override fun toString() = "Data($code) " + super.toString()
}

class Narrow(override val message: String) : IllegalArgumentException() {
    override fun toString() = "Narrow " + super.toString() + " | " + super.message + " | " + message
}

class Named : Exception("n", IllegalStateException("why")) {
    override fun toString() = "Named " + super.toString() + " " + super.message + " " + super.cause?.message
    fun other() = "other " + super.toString()
    override val message: String get() = "over " + super.message
}

class Err : Error("e") {
    override fun toString() = super.toString() + "!"
}

class Th : Throwable() {
    override fun toString() = super.toString() + "?"
}

class Twice : NumberFormatException("x") {
    override fun toString(): String {
        val s = super.toString()
        return "$s $s ${super.toString()}"
    }
}

private fun exceptions() {
    val all: List<Throwable> = listOf(Base(), Kid(), Mid(), Leaf(), PlainKid(), Data(3), Narrow("nm"), Named(), Err(), Th(), Twice())
    for (e in all) {
        println(e)
        println("t=$e " + e.toString() + " " + e.message)
        println(runCatching<Int> { throw e })
    }
    println(Named().other())
    val anon = object : UnsupportedOperationException("anon") {
        override fun toString() = "Anon " + super.toString().substringAfter(": ")
    }
    println(anon)
    println(runCatching<Int> { throw anon })
}

open class Narrow2(override val message: String) : Exception() {
    fun sup() = super.message
}

open class Kid2 : Narrow2("kid") {
    override fun toString() = "Kid2 " + super.toString() + " " + super.message.length
}

open class Own : RuntimeException("own", IllegalStateException("c")) {
    override val message: String? get() = "M(" + super.message + ")"
    override val cause: Throwable? get() = super.cause
}

class Own2 : Own() {
    override val message: String? get() = "N(" + super.message + ")"
    override fun toString() = super.toString() + " / " + super.message + " / " + super.cause?.message
}

class Rec : Exception("r") {
    override val message: String get() = "rec " + super.message
    override fun toString() = "[" + super.toString() + "]"
    fun inLambda() = run { listOf(1).map { super.toString() + it } }
    fun tmpl() = "${super.toString()} and $this"
    val prop: String get() = super.toString()
    fun anon(): Any = object {
        override fun toString() = "anon " + super@Rec.toString()
    }
}

open class Lazy1 : Exception("lazy") {
    var seen = ""
    init { seen = super.toString() }
}

class Boom : Exception("boom") {
    override fun toString() = "custom " + super.toString()
}

class Cz : Exception(Boom()) {
    override fun toString() = "Cz " + super.toString()
}

class Hash : Exception("h") {
    override fun hashCode() = 3
    override fun equals(other: Any?) = false
    fun h() = super.hashCode() != 3
    fun e() = super.equals(this)
    override fun toString() = super.toString()
}

private fun narrowed() {
    println(Narrow2("b").sup())
    println(Kid2())
    println(Own())
    println(Own2())
    println(Own2().message)
    println(Rec())
    println(Rec().inLambda())
    println(Rec().tmpl())
    println(Rec().prop)
    println(Rec().anon())
    println(Lazy1().seen)
    println(Cz())
    println(Cz().message)
    println(Hash().h())
    println(Hash().e())
    println(Hash())
    val t: Throwable = Boom()
    println("$t")
    println(t.toString())
    println(t.stackTraceToString().lineSequence().first())
    println(IllegalStateException("w", t).stackTraceToString().lineSequence().first { it.startsWith("Caused") })
}

class Ord(val x: Int) {
    override fun toString() = "Ord " + super.toString().substringBefore("@")
    override fun equals(other: Any?) = super.equals(other)
    override fun hashCode() = super.hashCode()
}

interface Shape { fun area(): Int }

class Sq(val side: Int) : Shape {
    override fun area() = 1
    override fun toString() = "Sq " + super.toString().substringBefore("@")
    override fun hashCode() = super.hashCode() + 0
    override fun equals(other: Any?): Boolean = other is Sq && super.equals(other)
}

open class A {
    fun same(o: Any?) = super.equals(o)
    fun id() = super.hashCode()
    fun text() = super.toString().substringBefore("@")
}

class B : A() {
    override fun toString() = "B " + super.toString().substringBefore("@")
    override fun hashCode() = 7
    override fun equals(other: Any?) = true
    fun supers(o: Any?) = super.equals(o)
    fun superHash() = super.hashCode() == id()
}

enum class Color {
    RED, GREEN;
    override fun toString() = "color " + super.toString()
}

enum class Kind {
    A;
    fun t() = super.toString()
    fun h() = super.hashCode() == hashCode()
}

interface I { fun hi() = "hi" }

class C(val n: Int) : I {
    fun show() = super.hashCode() == hashCode()
    fun eq(o: C) = super.equals(o)
    override fun hi() = "C " + super.hi()
}

private fun classes() {
    val o = Ord(1)
    println(o)
    println(o == o)
    println(o == Ord(1))
    println(o.hashCode() == o.hashCode())
    println(Sq(1))
    val s = Sq(1)
    println(s == s)
    println(s == Sq(1))
    println(B())
    println(B().same(B()))
    val b = B()
    println(b.same(b))
    println(b == B())
    println(b.supers(b))
    println(b.supers(B()))
    println(b.superHash())
    println(b.id() != 7)
    println(b.text())
    println(Color.RED)
    println(Color.GREEN.toString())
    println(Kind.A.t())
    println(Kind.A.h())
    println(C(1).show())
    val c = C(1)
    println(c.eq(c))
    println(c.eq(C(1)))
    println(c.hi())
    val anon = object {
        override fun toString() = "anon " + super.toString().contains("@")
    }
    println(anon)
}

data class Point(val x: Int) {
    fun base() = super.hashCode() != hashCode()
    fun same(o: Point) = super.equals(o)
    fun txt() = super.toString().substringBefore("@")
}

object Registry {
    override fun toString() = "Registry " + super.toString().substringBefore("@")
}

class Outer {
    class Nested {
        override fun toString() = "n " + super.toString().substringBefore("@").substringAfter('$')
    }
    private fun anon() = object {
        fun t() = super@Outer.hashCode()
    }
    fun anonT() = anon().t()
    fun lam() = listOf(1).map { super.toString().substringBefore("@") }
    val prop: String get() = super.toString().substringBefore("@")
    val stored = super.toString().substringBefore("@")
    override fun toString(): String = "${super.toString().substringBefore("@")}!"
    override fun hashCode() = 5
    fun full() = super.toString()
}

open class Gen<T>(val v: T) {
    override fun toString() = "Gen($v) " + super.toString().substringBefore("@").removeSuffix("Base")
}

class Eq(val k: Int) {
    override fun equals(other: Any?): Boolean {
        if (super.equals(other)) return true
        return other is Eq && other.k == k
    }
    override fun hashCode(): Int = k
    fun n() = super.equals(null)
    fun i() = super.equals(5)
    fun nn(x: Int?) = super.equals(x)
}

interface Titled { override fun toString(): String; fun n() = "n" }

class Impl : Titled {
    override fun toString() = "Impl " + super.toString().substringBefore("@")
}

enum class Choice {
    A {
        override fun toString() = "entry " + super.toString()
    },
    B;
    fun s() = super.toString() + super.hashCode().toString().isNotEmpty()
    fun q(o: Choice) = super.equals(o)
}

private fun more() {
    println(Point(1).base())
    println(Point(1).same(Point(1)))
    val p = Point(2)
    println(p.same(p))
    println(p.txt())
    println(Registry)
    println(Outer.Nested())
    val o = Outer()
    println(o.anonT() != 5)
    println(o.lam())
    println(o.prop)
    println(o.stored)
    println(o)
    println(o.full().endsWith("@5"))
    println(Gen(3))
    println(Eq(1) == Eq(1))
    println(Eq(1).n())
    println(Eq(1).i())
    println(Eq(1).nn(null))
    println(Impl())
    println(Choice.A)
    println(Choice.B)
    println(Choice.A.s())
    println(Choice.B.q(Choice.B))
    println(Choice.B.q(Choice.A))
}

fun main() {
    exceptions()
    narrowed()
    classes()
    more()
}
