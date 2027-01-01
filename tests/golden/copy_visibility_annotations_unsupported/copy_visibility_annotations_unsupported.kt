// P-872: the annotations do here what they do on the JVM
@ConsistentCopyVisibility data class A private constructor(val x: Int) { companion object { fun of(x: Int) = A(x) } }
data class P private constructor(val x: Int) { companion object { fun of(x: Int) = P(x) } }
@RequiresOptIn(message = "do not extend") annotation class Mark
@SubclassOptInRequired(Mark::class) open class Base(val n: Int)
@SubclassOptInRequired(Mark::class) interface I
class D(n: Int) : Base(n)
class E : I
@SubclassOptInRequired(Mark::class) class Fin
fun main() { println(A.of(1).copy(x = 2)); println(P.of(1).copy(x = 2)) }
