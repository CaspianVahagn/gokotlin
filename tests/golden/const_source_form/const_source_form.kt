// P-247: an integer `const val` keeps the form it is written in (shifts, radix, underscores, other constants)
// wherever Go gives that form the value of the constant; otherwise the value is written

const val KIB = 1L shl 10
const val MIB = KIB shl 10
const val MASK = 0x7F
const val PERMS = 0b1010
const val MILLION = 1_000_000
const val NEG = -0x10
const val LOW = (MASK and 0x0F) or 0x30
const val INV = 5.inv()
const val PRIORITY: Byte = 0x7F
const val DIV = -7 / 2
const val SECONDS_PER_DAY = 24 * 60 * 60
const val DAYS: Long = SECONDS_PER_DAY * 7L

// a shift count is masked to 6 bits (Q38: `1 shl 64` is 1) but 1 << 64 is 2^64 for Go's constant arithmetic: the value is written
const val GONE = 1 shl 64

// Kotlin wraps the 64-bit sum, Go's constant arithmetic does not: the value is written
const val BIG = 9223372036854775807L
const val WRAP = BIG + 1

// `ushr` has no Go operator: the value is written
const val HALF = -1L ushr 1

class Config {
    companion object {
        const val LIMIT = 1 shl 4
        const val DOUBLE = LIMIT * 2
    }
}

fun main() {
    println(KIB)
    println(MIB)
    println(MASK)
    println(PERMS)
    println(MILLION)
    println(NEG)
    println(LOW)
    println(INV)
    println(PRIORITY)
    println(DIV)
    println(SECONDS_PER_DAY)
    println(DAYS)
    println(GONE)
    println(WRAP)
    println(HALF)
    println(Config.LIMIT)
    println(Config.DOUBLE)
    val kib: Long = KIB
    println(kib * 2)
}
