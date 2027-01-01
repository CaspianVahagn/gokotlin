package p

val count: (Int) -> Int = { if (it == 0) 0 else 1 + next(it - 1) }
