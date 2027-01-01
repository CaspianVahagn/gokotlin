package kotlin

/** The `copy` of the annotated data class has the visibility of its constructor (P-872). The frontend looks both annotations up by their class ids. */
@Target(AnnotationTarget.CLASS)
public annotation class ConsistentCopyVisibility

/** The `copy` of the annotated data class is public although its constructor is not (P-872). */
@Target(AnnotationTarget.CLASS)
public annotation class ExposedCopyVisibility
