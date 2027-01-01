// P-882: what an enum cannot have: a Lazy with a mode, another delegate, a delegated property in the body of an entry.
enum class E(val n: Int) {
    A(1), B(2);

    val fast by lazy(LazyThreadSafetyMode.NONE) { n + 100 }
}

class One {
    operator fun getValue(owner: Any?, property: Any?): Int = 1
}

enum class Other {
    A, B;

    val seen: Int by One()
}

enum class Body(val n: Int) {
    A(1) { val own by lazy { n + 7 } },
    B(2);
}

fun main() {
    println(E.A.fast)
    println(Other.A.seen)
}
