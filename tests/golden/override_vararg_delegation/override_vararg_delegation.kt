// P-492: a member with a `vararg` in `I by b` passes the array on.
interface C { fun all(vararg xs: Int): Int; fun s(k: Int, vararg xs: String?): String }
class IC : C { override fun all(vararg xs: Int): Int { var t = 0; for (x in xs) t += x; return t }; override fun s(k: Int, vararg xs: String?): String = "$k${xs.size}" }
class By(c: C) : C by c
fun main() { val b = By(IC()); println(b.all(1, 2)); println(b.all()); println(b.s(1, "a", null)); println((b as C).s(1)); val a = intArrayOf(3, 4); println(b.all(*a)) }
