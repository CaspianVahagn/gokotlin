// P-328 (MK-12): a constant argument that folds away every use of another argument leaves no unused Go variable: the argument runs for its effect
// (or not at all when it has none), and a local whose only reads went with it gets `_ = x`.

fun tabWidth(currentPos: Int): Int = 4 - currentPos % 4

// goktmark's shape (`indentPosition(bytes("a"), 0, 0)` in its tests): two inline levels, `width == 0` returns before any use of `bs` and `currentPos`
inline fun indentPosition(bs: ByteArray, currentPos: Int, width: Int): Pair<Int, Int> = indentPositionPadding(bs, currentPos, 0, width)

inline fun indentPositionPadding(bs: ByteArray, currentPos: Int, paddingv: Int, width: Int): Pair<Int, Int> {
    if (width == 0) return Pair(0, paddingv)
    var w = 0
    var i = 0
    val l = bs.size
    var p = paddingv
    while (i < l) {
        if (p > 0) {
            p--
            w++
            i++
            continue
        }
        if (bs[i] == '\t'.code.toByte() && w < width) {
            w += tabWidth(currentPos + w)
        } else if (bs[i] == ' '.code.toByte() && w < width) {
            w++
        } else {
            break
        }
        i++
    }
    if (w >= width) return Pair(i - paddingv, w - width)
    return Pair(-1, -1)
}

inline fun sizeOr(bs: ByteArray, width: Int): Int {
    if (width == 0) return 0
    return bs.size + bs.size
}

inline fun apply(x: Int, flag: Boolean, noinline g: (Int) -> Int): Int = if (flag) g(x) else 0

class Holder(val data: ByteArray)

fun bytes(s: String): ByteArray {
    println("bytes $s")
    return s.encodeToByteArray()
}

fun cur(): Int {
    println("cur")
    return 0
}

fun plusOne(x: Int): Int = x + 1

fun main() {
    println(indentPosition(bytes("a"), 0, 0))
    println(indentPosition(bytes("\taaaa"), 0, 2))
    // the arguments still run, in order
    println(indentPosition(bytes("b"), cur(), 0))

    // `h.data` has no effect: what is left of the argument is `h`, read nowhere else
    val h = Holder(bytes("h"))
    println(sizeOr(h.data, 0))
    // two calls lose the two reads of `r`: `_ = r` after the second
    val r = Holder(bytes("r"))
    println(sizeOr(r.data, 0) + sizeOr(r.data, 0))
    // a read elsewhere: nothing to add
    val s = Holder(bytes("s"))
    println(sizeOr(s.data, 0))
    println(s.data.size)

    // a lambda or a function reference that the body never calls is no statement
    var step = 3
    println(apply(1, false) { it + step })
    println(apply(1, false, ::plusOne))
    println(apply(1, true, ::plusOne))
}
