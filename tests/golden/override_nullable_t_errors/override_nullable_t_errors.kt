// P-487, P-491, P-492: what stays a diagnostic: a covariant type, supertypes that disagree, a type argument without a nullable form, a `vararg` for an `Array`.
interface Source<T> { fun next(): T?; val last: T? get() = null }
interface Plain { fun next(): Int? }
interface Other<T> { fun next(): T? }
interface NonNull<T> { fun next(): T }
interface Sink<T> { fun put(x: T?) }
interface Words { fun all(xs: Array<out String>): Int }
interface Elems<T> { fun all(vararg xs: T): Int }
interface Shape
class Circle : Shape
class NonNullResult : Source<Int> { override fun next(): Int = 1 }
class NonNullProperty : Source<Int> { override fun next(): Int? = 1; override val last: Int = 1 }
class NarrowClass : Source<Shape> { override fun next(): Circle? = null }
class WithPlain : Source<Int>, Plain { override fun next(): Int? = 1 }
class WithNonNull : Source<Int>, NonNull<Int?> { override fun next(): Int? = 1 }
class WithOtherArgument : Source<Int>, Other<Int?> { override fun next(): Int? = 1 }
abstract class Inherited : Source<Int>, Plain
class NullableParameter<A>(val xs: List<A>) : Other<A?> { override fun next(): A? = xs.firstOrNull() }
class NullableParameterPut<A>(val xs: List<A>) : Sink<A?> { override fun put(x: A?) { println(x) } }
class OfUnit : Other<Unit> { override fun next(): Unit? = null }
class Variadic : Words { override fun all(vararg xs: String): Int = xs.size }
class Slice<T> : Elems<T> { override fun all(xs: Array<out T>): Int = xs.size }

// the class is right since P-510 (its `A?` in the supertype asks for a nullable argument), its uses are not
fun main() { println(WithPlain().next()); println(NullableParameter(listOf(1)).next()); println(NullableParameter(listOf<Int?>(1)).next()); NullableParameterPut<Int>(listOf()).put(1) }
