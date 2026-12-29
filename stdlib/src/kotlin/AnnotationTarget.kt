package kotlin.annotation

public enum class AnnotationTarget {
    CLASS, ANNOTATION_CLASS, TYPE_PARAMETER, PROPERTY, FIELD, LOCAL_VARIABLE, VALUE_PARAMETER, CONSTRUCTOR, FUNCTION, PROPERTY_GETTER, PROPERTY_SETTER, TYPE, EXPRESSION, FILE, TYPEALIAS
}

@Target(AnnotationTarget.ANNOTATION_CLASS)
public annotation class Target(vararg val allowedTargets: AnnotationTarget)

@Target(AnnotationTarget.ANNOTATION_CLASS)
public annotation class Repeatable

/** Where Kotlin keeps an annotation. Nothing here: Go has none. The frontend asks for `SOURCE` where an annotation may stand on an expression (P-819). */
public enum class AnnotationRetention { SOURCE, BINARY, RUNTIME }

@Target(AnnotationTarget.ANNOTATION_CLASS)
public annotation class Retention(val value: AnnotationRetention = AnnotationRetention.RUNTIME)
