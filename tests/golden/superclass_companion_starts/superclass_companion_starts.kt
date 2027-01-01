// P-880: the first use of a class starts the lazy companions of its superclasses before its own, over several levels, in the order of the JVM
fun log(s: String): Int { println(s); return s.length }

open class Base(val n: Int = 0) { companion object { init { println("base") } } }
class Sub : Base() { companion object { init { println("sub") } } }

open class A { companion object { val a = log("A") } }
open class B : A()
open class C : B() { companion object { const val K = 3 } }
open class D : C() { companion object { val d = log("D") } }
class E : D() { companion object { val e = log("E") } }

open class PropBase { companion object { init { println("propBase") } } }
class PropSub : PropBase() { companion object { val xs = listOf(1, 2); var count = 1; const val NAME = "n"; val plain = 7 } }

open class FunBase { companion object { init { println("funBase") } } }
class FunSub : FunBase() { companion object { fun make(): FunSub { println("make"); return FunSub() } } }

open class VarBase { companion object { init { println("varBase") } } }
class VarSub : VarBase() { companion object { var v = "a"; val lz by lazy { println("lz"); 5 }; lateinit var late: String } }

open class ArgBase(val n: Int) { companion object { init { println("argBase") } } }
class ArgSub : ArgBase(log("arg")) { val after = log("after") }
class ArgSub2(s: String) : ArgBase(s.length) { init { println("body") } ; constructor() : this("xy") }
open class ArgMid(n: Int) : ArgBase(log("midarg") + n)
class ArgLow : ArgMid(log("lowarg")) { companion object { const val Z = 1 } }

open class ObjBase(val n: Int) { companion object { init { println("objBase") } } }
object O : ObjBase(log("objArg")) { val x = log("objX"); fun f() = println("f") }
open class ObjBase2 { companion object { init { println("objBase2") } } }
object P : ObjBase2() { const val Q = 1; fun f() = println("P.f") }

abstract class Abs { abstract fun f(): Int; companion object { val t = log("abs") } }
class Impl : Abs() { override fun f() = t; companion object { val u = log("impl") } }

sealed class Seal { companion object { val t = log("seal") }
  class One : Seal() { companion object { val one = log("one") } }
  object Two : Seal()
  data class Three(val k: Int) : Seal() { companion object { val zero = 0 } } }

open class Gen<T>(val v: T) { companion object { val t = log("gen") } }
class GenInt : Gen<Int>(4) { companion object { val g = log("genInt") } }
open class GenMid<K, V>(val k: K, v: V) : Gen<V>(v) { companion object { val m = log("genMid") } }
class GenLow<X>(x: X) : GenMid<String, X>("k", x) { companion object { val w = listOf("w") } }

fun main() {
    println("-- Sub"); Sub(); Sub(); Base()
    println("-- E.e"); println(C.K); println(E.e); println(D.d); E()
    println("-- PropSub"); println(PropSub.NAME); println(PropSub.xs); PropSub.count++; println(PropSub.count); println(PropSub.plain); PropSub()
    println("-- FunSub"); FunSub.make()
    println("-- VarSub"); VarSub.v = "b"; println(VarSub.v); println(VarSub.lz); VarSub.late = "q"; println(VarSub.late)
    println("-- ArgSub"); ArgSub()
    println("-- ArgSub2"); ArgSub2("abc"); ArgSub2()
    println("-- ArgLow"); ArgLow()
    println("-- O"); O.f(); println(O.n)
    println("-- P"); println(P.Q); P.f()
    println("-- Impl"); println(Impl.u); println(Impl().f())
    println("-- Seal"); println(Seal.Three.zero); println(Seal.Three(3)); Seal.One(); println(Seal.Two === Seal.Two)
    println("-- Gen"); println(GenInt.g); println(GenLow.w); println(GenLow(3).v)
}
