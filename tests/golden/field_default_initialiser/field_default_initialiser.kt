// P-703: an initialiser that is the default value of its type does not store it again after the superclass or an init block wrote the property
const val ZERO = 0
open class B { init { fill() }; open fun fill() {} }
class D : B() {
    var n = 0; var s: String? = null; var f = false; var c = '\u0000'; var d = 0.0; var nd = -0.0; var l = 0L; var i: Int? = 0; var ni: Int? = null; var z = ZERO; var e = 1 - 1
    var str = ""; var by: Byte = 0; var sh: Short = 0; var fl = 0f; var u = 0u; val list: List<Int>? = null; var any: Any? = null; var fn: (() -> Int)? = null; var o: Int = 5; var ll = 0.toLong(); var neg = -0
    override fun fill() { n = 7; s = "x"; f = true; c = 'q'; d = 1.5; nd = 2.5; l = 8; i = 9; ni = 10; z = 11; e = 12; str = "str"; by = 1; sh = 2; fl = 3f; u = 4u; any = "any"; fn = { 3 }; o = 6; ll = 13; neg = 14 }
    override fun toString() = "$n $s $f $c $d $nd $l $i $ni $z $e '$str' $by $sh $fl $u $list $any ${fn?.invoke()} $o $ll $neg"
}
class Own { init { fill() }; var n = 0; var k = 3; val v = 0; fun fill() { n = 7; k = 8 }; override fun toString() = "$n $k $v" }
class Sec : B { var n = 0; constructor() : super(); constructor(x: Int) : super() { n += x }; override fun fill() { n = 7 }; override fun toString() = "$n" }
class Prim(x: Int) : B() { var n = 0; constructor() : this(1) { n += 1 }; override fun fill() { n = 7 }; override fun toString() = "$n" }
open class Ex : Exception { constructor() : super("m") ; var code = 0 }
class MyEx : RuntimeException("boom") { var code = 0; override fun toString() = "MyEx $code" }
abstract class Named { init { println("named ${name()}"); set() }; abstract fun name(): String; open fun set() {} }
data class Da(val a: Int) : Named() { var extra: String? = null; override fun name() = "da$a"; override fun set() { extra = "set" } }
object Ob : B() { var n = 0; override fun fill() { n = 7 } }
enum class En { X, Y { var q = 0; override fun put() { q = 7 }; override fun get() = q }; init { put() }; open fun put() {}; open fun get() = 1 }
open class G<T> { var t: T? = null; init { fill() }; open fun fill() {} }
class GS : G<String>() { var own: String? = null; var cnt = 0; override fun fill() { t = "t"; own = "own"; cnt++ } }
class Dele : B() { var n = 0; val lz by lazy { "lz" }; override fun fill() { n = 7 } }
class Lz { companion object { init { fill(); println("lz") }; var n = 0; var m = 1; var s: String? = null; const val K = 0; var k = K; fun fill() { n = 7; m = 8; s = "s"; k = 9 } } }
val early = later(); var top = 0; fun later(): Int { top = 7; return 1 }
fun main() {
    println("${Lz.n} ${Lz.m} ${Lz.s} ${Lz.k} $early $top")
    println(D()); println(Own()); println(Sec()); println(Sec(2)); println(Prim(1)); println(Prim()); println(MyEx()); println(Ex().code)
    println(Da(1).extra); println(Ob.n); println(En.Y.get()); val g = GS(); println("${g.t} ${g.own} ${g.cnt}"); println(Dele().n)
    val o = object : B() { var n = 0; override fun fill() { n = 7 } }; println(o.n)
    class L : B() { var n = 0; override fun fill() { n = 7 } }; println(L().n)
}
