package lib

// P-781: generic classes of a library, read by package app through its header, made there and in package app where a wider type argument is expected
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Box<out T>(val v: T)
sealed class Res<out T>
class Ok<T>(val v: T) : Res<T>()
class Err(val m: String) : Res<Nothing>()
open class Item<out T>(val v: T) { open fun label(): String = "item" }
class Special<out T>(v: T) : Item<T>(v) { override fun label(): String = "special" }

fun boxed(n: Int): Box<Shape> = Box(Sq(n))
fun load(n: Int): Res<Shape> = if (n > 0) Ok(Sq(n)) else Err("none")
fun take(b: Box<Shape>): Int = b.v.area()
fun <T> wrap(t: T): Box<T> = Box(t)
fun show(r: Res<Shape>): String = when (r) { is Ok -> "ok ${r.v.area()}"; is Err -> "err ${r.m}" }
