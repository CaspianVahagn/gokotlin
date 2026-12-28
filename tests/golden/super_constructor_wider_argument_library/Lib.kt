package lib

// P-786: the base classes of a library, whose `init` functions package app calls with a narrower argument
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
open class Cell<out T>(val v: T)
open class Two<A, B>(val a: A, val b: B, val n: Int = 5)
