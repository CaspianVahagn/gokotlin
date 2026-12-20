// P-411 (Q801): this file has no import: `@JvmInline` resolves without one, as in Kotlin/JVM (kotlin.jvm.* is a default import there)

@JvmInline
value class Bare(val v: Int)

fun bareValue(b: Bare): Int = b.v + 10
