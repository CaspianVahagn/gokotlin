package kotlin.jvm

/**
 * P-411 (Q801): the Kotlin/JVM marker of a `value class`, accepted so that Kotlin/JVM code compiles unchanged. It has no effect: a `value class` is the same Go named type
 * with or without it, and nothing in the backend reads it. Kotlin/JVM resolves it without an import (`kotlin.jvm.*` is a default import there).
 */
@Target(AnnotationTarget.CLASS)
public annotation class JvmInline
