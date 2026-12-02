package kotlin.annotation

public enum class AnnotationTarget { CLASS, ANNOTATION_CLASS, FILE, FUNCTION, PROPERTY, PROPERTY_GETTER, CONSTRUCTOR, TYPE }

@Target(AnnotationTarget.ANNOTATION_CLASS)
public annotation class Target(vararg val allowedTargets: AnnotationTarget)

@Target(AnnotationTarget.ANNOTATION_CLASS)
public annotation class Repeatable
