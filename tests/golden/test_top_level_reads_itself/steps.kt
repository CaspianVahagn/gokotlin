// P-879: a property of a test that reads one of the program that an `init()` sets is set after it.
val down: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }

fun again(n: Int): Int = down(n)

val three = down(3)
