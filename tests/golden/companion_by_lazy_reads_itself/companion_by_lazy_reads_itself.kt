// P-871: the lazy value of a companion names functions that read it again: no initialization cycle in Go
interface Parser { fun parse(s: String): Int }
class A { companion object : Parser {
  private val table: Map<String, (String) -> Int> by lazy { println("table"); mapOf("n" to ::num, "l" to ::neg) }
  val a: Int by lazy { b + 1 }
  val b: Int by lazy { g(1) }
  fun g(n: Int): Int = if (n > 3) a else n
  private fun num(s: String): Int = s.toInt()
  private fun neg(s: String): Int = -table.getValue("n")(s)
  override fun parse(s: String): Int = table.getValue(s.take(1))(s.drop(1)) } }
enum class Op { ADD, SUB; companion object { val names: Map<String, Op> by lazy { entries.associateBy { it.name } }; fun find(n: String): Op? = names[n]; val all by lazy { find("ADD") } } }
fun use(p: Parser) = p.parse("l7")
fun main() { println(C.t); println(C.f(2));  println("main"); println(A.parse("n5")); println(use(A)); println(A.a); println(A.g(9)); println(Op.all); println(Op.find("x")) }
class C { companion object { val t: Int by lazy { f(1) }
  fun f(n: Int): Int = if (n > 1) t else n + 5 } }
