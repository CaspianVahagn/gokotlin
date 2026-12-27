// P-701: a value of a type parameter whose bound is a function type has no Go call and no Go conversion: reported, not Go that does not compile
fun take(f: (Long?) -> Unit) = f(8L)
fun <F : (Long?) -> Unit> call(f: F) = f(5L)
fun <F : (Long?) -> Unit> invoke(f: F) = f.invoke(5L)
fun <F : (Long?) -> Unit> store(f: F) { val x: (Long?) -> Unit = f; x(6L) }
fun <F : (Long?) -> Unit> pass(f: F) = take(f)
fun <F : (Long?) -> Unit> give(f: F): (Long?) -> Unit = f
fun <F : (Long?) -> Unit> add(f: F, xs: MutableList<(Long?) -> Unit>) { xs.add(f) }
fun main() {
    call { println(it) }
    invoke { println(it) }
    store { println(it) }
    pass { println(it) }
    give<(Long?) -> Unit> { println(it) }(3L)
    add({ println(it) }, mutableListOf())
}
