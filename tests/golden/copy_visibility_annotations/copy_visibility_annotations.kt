// P-872: the copy of a data class with a private constructor, and a class that asks for an opt-in of its subclasses
@ConsistentCopyVisibility data class A private constructor(val x: Int) { companion object { fun of(x: Int) = A(x) }
  fun next() = copy(x = x + 1) }
@ExposedCopyVisibility data class B private constructor(val x: Int) { companion object { fun of(x: Int) = B(x) } }
@RequiresOptIn annotation class Mark
@SubclassOptInRequired(Mark::class) open class Base(val n: Int)
@SubclassOptInRequired(Mark::class) interface I { fun f(): Int }
@OptIn(Mark::class) class D(n: Int) : Base(n), I { override fun f() = n }
@Mark class D2(n: Int) : Base(n)
@OptIn(Mark::class) fun mk() = println(D2(4).n)
@SubclassOptInRequired(Mark::class) open class D3 : Base(5)
fun main() { println(A.of(1).next()); println(B.of(1).copy(x = 5)); println(D(3).f()); mk(); println(Base(2).n); println(D3().n) }
