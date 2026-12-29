package kotlin.jvm

/**
 * P-411, P-514 (ADR-0069): the marker that a `value class` needs on the JVM. It is allowed and has no effect: a `value class` is a Go value without it. The compiler warns
 * at each use (`UserCheckers`). It resolves without an import (`kotlin.jvm.*` is a default import).
 */
@Target(AnnotationTarget.CLASS)
public annotation class JvmInline
