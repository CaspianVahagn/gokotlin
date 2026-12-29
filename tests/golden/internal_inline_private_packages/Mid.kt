package mid

import lib.v
import lib.count

// inlined into an inline function, a default argument and the value of a property of a third package
internal inline fun outer(f: (Int) -> Unit) { count { f(it) } }
fun sum(n: Int = run { var s = 0; count { s += it }; s }): Int = n
val first: Int = run { var s = 1; v { s += 1 }; s }
