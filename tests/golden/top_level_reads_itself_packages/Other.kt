val inOther: (Int) -> Int = { if (it == 0) 0 else 1 + viaMain(it - 1) }
fun viaOther(n: Int): Int = inOther(n)
