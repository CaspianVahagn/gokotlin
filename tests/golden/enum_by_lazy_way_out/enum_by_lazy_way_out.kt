// P-882: the ways out that the messages of enum_by_lazy_unsupported name.
enum class E(val n: Int) {
    A(1), B(2);

    val fast by lazy { n + 100 }
}

enum class Body(val n: Int) {
    A(1),
    B(2);

    val own by lazy {
        when (this) {
            A -> n + 7
            B -> 0
        }
    }
}

fun main() {
    println("${E.A.fast} ${E.B.fast}")
    println("${Body.A.own} ${Body.B.own}")
}
