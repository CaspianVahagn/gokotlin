// P-356: `"$x"` of a nullable value type prints through a helper that does not box the value (rt.StrInt, rt.StrLong, rt.StrBool, rt.StrString, ...):
// an Int? above 255 and a String? allocate nothing beyond the text they print (the .escape pins: no `*rt.p escapes to heap`, the box of the value), and
// the text is what Kotlin prints, `null` included.
fun describeInt(n: Int?): String = "n=$n"

fun describeString(s: String?): String = "s=$s"

fun describeAll(i: Int?, l: Long?, sh: Short?, by: Byte?, u: UInt?, b: Boolean?): String =
    "$i $l $sh $by $u $b"

fun main() {
    val big: Int? = 1000
    val none: Int? = null
    println(describeInt(big))
    println(describeInt(none))
    val s: String? = "kotlin"
    println(describeString(s))
    println(describeString(null))
    println(describeAll(big, 1L shl 40, 7, -8, 4000000000u, true))
    println(describeAll(null, null, null, null, null, null))
    val lu: ULong? = 18446744073709551615UL
    val uh: UShort? = 65535u
    val ub: UByte? = 255u
    println("$lu $uh $ub")
}
