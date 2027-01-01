// P-805, P-872: Kotlin's warning recommends a flag that gokt does not have; ours names the two annotations. The @Suppress of older programs still works.
data class Even private constructor(val n: Int) {
    companion object { fun of(n: Int) = Even(n - n % 2) }
}

@Suppress("DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED_WARNING")
data class Known internal constructor(val n: Int)

fun main() {
    println(Even.of(5))
    println(Known(1).copy(n = 2))
}
