// P-224: a spread whose elements `rt.WidenList` cannot convert into the vararg's element type is a diagnostic, not Go that does not compile or a wrong value
value class Ids(val xs: List<Int>)

fun vaN(vararg xs: Any?): Int = xs.size

fun vaIter(vararg xs: Iterable<Int>): Int = xs.size

fun main() {
    // the box of a value class that is no Go scalar (`*Ids` of a `[]int`): `rt.Widen` would keep the pointer, so `x is Ids` would be false
    val ids = arrayOf<Ids?>(Ids(listOf(1)), null)
    println(vaN(*ids))
    // a list is no Go `rt.Iterable`: the assertion of `rt.Widen` would panic
    val lists = arrayOf(listOf(1), listOf(2))
    println(vaIter(*lists))
}
