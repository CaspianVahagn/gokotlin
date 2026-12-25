package kotlin.internal

/** A declaration that is chosen only when no other one applies. The frontend knows the annotation by its name. */
@Target(AnnotationTarget.FUNCTION)
internal annotation class LowPriorityInOverloadResolution
