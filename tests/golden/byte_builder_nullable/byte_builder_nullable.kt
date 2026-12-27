// P-365 (goktmark MK-36): a nullable ByteBuilder is the nil-able *rt.ByteBuilder
class Holder {
    var buf: ByteBuilder? = null

    // lazy init: the elvis with an also-assignment
    fun get(): ByteBuilder = buf ?: ByteBuilder().also { buf = it }

    fun count(): Int = buf?.length ?: -1
}

fun passOn(b: ByteBuilder?): Int = if (b == null) 0 else b.length

fun pick(flag: Boolean): ByteBuilder? = if (flag) ByteBuilder(2) else null

fun main() {
    var local: ByteBuilder? = null
    println(local == null)
    local = ByteBuilder()
    println(local.length)
    local.append('x'.code.toByte())
    println(local.length)
    println(local.length + 1)

    val h = Holder()
    println(h.count())
    h.get().append("ab".toByteArray())
    println(h.count())
    println(h.get().length)

    println(passOn(null))
    println(passOn(local))
    println(pick(false) == null)
    val p = pick(true)
    if (p != null) {
        p.append('z'.code.toByte())
        println(p.length)
    }
    smartCast(ByteBuilder())
    smartCast(null)
}

// Q866 (P-718): a safe call on a value that is smart cast already
fun smartCast(b: ByteBuilder?) {
    if (b != null) {
        println(b?.length)
        println(b?.length ?: 7)
    }
    println(b?.length)
}
