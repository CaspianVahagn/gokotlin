// P-224: a spread whose elements `rt.WidenList` cannot convert into the vararg's element type is a diagnostic, not Go that does not compile or a wrong value.
// (The box of a value class over a list, an `Array<Ids?>` into `vararg xs: Any?`, was reported here until P-228; it is golden `type_param_nonscalar_box_into_iface`.)
fun vaIter(vararg xs: Iterable<Int>): Int = xs.size

fun main() {
    // a list is no Go `rt.Iterable`: the assertion of `rt.Widen` would panic
    val lists = arrayOf(listOf(1), listOf(2))
    println(vaIter(*lists))
}
