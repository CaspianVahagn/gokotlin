// P-411 (Q801): `@JvmInline` is a no-op marker of a value class, with the import too; the Go of an annotated class is the one of a bare value class
import kotlin.jvm.JvmInline

@JvmInline
value class Named(val v: Int)

value class Plain(val v: Int)

fun main() {
    val b = Bare(1)
    val n = Named(2)
    val p = Plain(3)
    println(b.v + n.v + p.v)
    println(bareValue(b))
}
