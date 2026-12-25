// P-509: a `fun interface` with a `vararg` in a library package, made from a lambda by the program and by the library (also compiled against the header of the library).
package lib

fun interface Pick<T> { fun pick(first: T?, vararg xs: T): T? }
fun interface Fill { fun fill(vararg xs: Int): Int; fun two(): Int = fill(1, 2) }
val zero = Fill { it[0] = 0; it.size }
fun second(): Pick<String> = Pick { _, xs -> if (xs.size > 1) xs[1] else null }
fun count(vararg xs: Int): Int = xs.size
