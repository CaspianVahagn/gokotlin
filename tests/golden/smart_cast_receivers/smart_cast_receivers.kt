// P-514: receivers that are known to be null or not: a member and its implicit `this` (one range in the source), nullable types and type parameters
fun Any?.ext(): String = "x$this"
fun <T> T.gext(): String = "g$this"
class B<T>(val v: T?) { fun s(): String = if (v != null) v.ext() else v.ext() }
class P(val v: Int?, val w: P?) {
    fun a() = if (v == null) v.ext() + v.gext() else v.ext() + v.hashCode()
    fun b(): String = if (w != null) w.ext().length.toString() + w.a() else w.ext() + w.gext()
    override fun toString() = "P$v"
}
fun P?.c(): String = if (this == null) ext() else if (v == null) v.ext() + ext() + gext() else v.ext() + ext()
fun P?.d(): String = if (this != null && v == null) v.ext() + v.gext() + this.ext() else this.ext()
fun Int?.e(): String = if (this != null) ext() + gext() + hashCode() else ext() + gext()
fun <T> T.f(): String = if (this != null) ext() + gext() + hashCode() else ext() + gext()
fun main() {
    println(B(1).s() + B<Int>(null).s())
    val p = P(1, P(null, null)); val q = P(null, null)
    println(p.a() + q.a() + p.b() + q.b())
    println(p.c() + q.c() + null.c() + p.d() + q.d() + null.d())
    println(5.e() + null.e() + 7.f() + null.f() + "s".f().length)
}
