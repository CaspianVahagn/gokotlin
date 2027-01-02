// P-887: a write to a companion property starts the class before the value is evaluated
import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic

fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

class Write { companion object { init { println("Write") }; var v = 0 } }
class Static { companion object { init { println("Static") }; @JvmStatic var v = 0 } }
class Field { companion object { init { println("Field") }; @JvmField var v = 0 } }
class LateInit { companion object { init { println("LateInit") }; lateinit var s: String } }
class Plus { companion object { init { println("Plus") }; var v = 1; var s = "" } }
class Inc { companion object { init { println("Inc") }; var v = 0 } }
class Items { companion object { init { println("Items") }; val list = mutableListOf(1, 2, 3, 4, 5); val arr = IntArray(9); val map = mutableMapOf<Int, Int>() } }
class Arr { companion object { init { println("Arr") }; var arr = IntArray(9) } }
class Null { companion object { init { println("Null") }; var n: Int? = null } }
class Elvis { companion object { init { println("Elvis") }; var n: String? = null } }
class Self(val n: Int) { companion object { init { println("Self") }; var last: Self? = null; val three = 3; var sum = 0 } }
class Counted { companion object { init { counter += 10 }; var v = 0 } }
class Nested {
    companion object { init { println("Nested") }; private var p = 0 }
    class In { fun set() { p = log("nested set"); println(p) } }
}
class Nested2 {
    companion object { init { println("Nested2") }; private fun q(n: Int) = n }
    class In { fun call() = q(log("nested call")) }
}
interface Face { companion object { init { println("Face") }; var v = 0 } }
open class Base { companion object { init { println("Base") } } }
class Sub : Base() { companion object { var w = 0 } }
var counter = 0

fun main() {
    println("-- write"); Write.v = log("a"); println(Write.v)
    println("-- static"); Static.v = log("a")
    println("-- field"); Field.v = log("a")
    println("-- lateinit"); LateInit.s = "x${log("a")}"; println(LateInit.s)
    println("-- compound"); Plus.v += log("aa"); Plus.s += "x${log("s")}"; println("${Plus.v} ${Plus.s}")
    println("-- increment"); println(Inc.v++); println(++Inc.v)
    println("-- elements"); Items.list[log("a")] = log("bb"); Items.arr[log("i")] += log("v"); Items.map[log("k")] = log("vv"); println("${Items.list} ${Items.arr[1]} ${Items.map}")
    println("-- array"); Arr.arr[log("i")] = log("v"); Arr.arr = IntArray(log("size")); println(Arr.arr.size)
    println("-- nullable"); Null.n = log("n").takeIf { it > 0 }; Elvis.n = Elvis.n ?: "x${log("a")}"; println("${Null.n} ${Elvis.n}")
    println("-- own"); Self.last = Self(log("self")); Self.sum = Self.three + log("sum"); println("${Self.last?.n} ${Self.sum}")
    println("-- reads"); counter = 5; Counted.v = counter; println("${Counted.v} $counter")
    println("-- nested"); Nested.In().set(); println(Nested2.In().call())
    println("-- interface"); Face.v = log("v")
    println("-- superclass"); Sub.w = log("ww"); println(Sub.w)
}
