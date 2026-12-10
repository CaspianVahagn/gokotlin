import go.crypto.sha256.*
import go.net.netip.*

// P-47: a Go array `[N]T` of a primitive is a List<T> copy in Kotlin (`[N]byte` a ByteArray, P-166): a result is sliced from a temporary, a parameter is converted
// back with `[N]T(list)` (a list shorter than N panics, a longer one is cut)
fun main() {
    val sum = sum256("abc".encodeToByteArray())
    println(sum.size)
    println(sum.take(4))

    // an array parameter and an array result of a method
    val addr = addrFrom4(byteArrayOf(10, 0, 0, 1))
    println(addr.string())
    println(addr.as4().contentToString())
}
