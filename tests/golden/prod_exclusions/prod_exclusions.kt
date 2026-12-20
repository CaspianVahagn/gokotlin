// P-401 (ADR-0057 "never closed"): each of these classes keeps its interface calls in a prod build, except `Label` (see there)

import go.fmt.Stringer
import go.fmt.sprint

// two implementations
interface Animal { fun sound(): String }
class Dog : Animal { override fun sound() = "woof" }
class Cat : Animal { override fun sound() = "meow" }

// rule 5: generic
interface Source<T> { fun get(): T }
class Constant : Source<Int> { override fun get(): Int = 7 }

// not an exclusion any more (rule 2 dropped, owner 2026-12-20, Q1030): a Go interface among the supertypes; `Tag` is the one `Label`, so `l.short()` is direct.
// Go code holds the same value as a `fmt.Stringer` and calls `String()` through its own interface, and `l.string()` (the Go method) stays an interface call
interface Label : Stringer { fun short(): String }
class Tag : Label {
    override fun short(): String = "t"
    override fun string(): String = "tag"
}

// a subtype of Throwable
abstract class AppError(message: String) : Exception(message) { abstract fun code(): Int }
class NotFound : AppError("not found") { override fun code(): Int = 404 }

// an open class without a subclass is its own (open) implementation: no final type to call
open class Plain { open fun value(): Int = 1 }

// an enum, an anonymous object, a companion, a value class and a generic class are implementations without a type to assert to
interface Hue { fun hue(): Int }
enum class Color : Hue { RED; override fun hue(): Int = 0 }

interface Tagged { fun tag(): String }

interface Factory { fun make(): Int }
class Widget { companion object : Factory { override fun make(): Int = 3 } }

interface Sized { fun size(): Int }
value class Meters(val m: Int) : Sized { override fun size(): Int = m }

interface Weighted { fun weight(): Int }
class Holder<T>(val t: T) : Weighted { override fun weight(): Int = 5 }

fun all(a: Animal, s: Source<Int>, l: Label, e: AppError, p: Plain, h: Hue, t: Tagged, f: Factory, z: Sized, w: Weighted): String =
    "${a.sound()} ${s.get()} ${l.short()} ${e.code()} ${p.value()} ${h.hue()} ${t.tag()} ${f.make()} ${z.size()} ${w.weight()}"

fun viaGo(l: Label): String = sprint(l) + " " + l.string() + " " + l.short()

fun main() {
    println(viaGo(Tag()))
    val anon = object : Tagged { override fun tag(): String = "anon" }
    println(all(Dog(), Constant(), Tag(), NotFound(), Plain(), Color.RED, anon, Widget, Meters(2), Holder("x")))
    println(all(Cat(), Constant(), Tag(), NotFound(), Plain(), Color.RED, anon, Widget, Meters(4), Holder(1)))
}
