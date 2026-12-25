package kotlin.coroutines

/**
 * On a class or interface that is the receiver of suspend functions: such a function may only call suspend members and extensions of the same receiver, checked by the
 * frontend (P-505). `kotlin.sequences.SequenceScope` has it, so that `delay(1)` in `sequence { }` is Kotlin's own error.
 */
@Target(AnnotationTarget.CLASS)
public annotation class RestrictsSuspension
