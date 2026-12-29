package kotlin.jvm

/** P-422, P-514 (ADR-0069): allowed, no effect (a Go function has no static/instance split); the compiler warns at each use. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER)
public annotation class JvmStatic

/** P-422, P-514 (ADR-0069): allowed, no effect (a Go field has no getter/setter pair); the compiler warns at each use. */
@Target(AnnotationTarget.FIELD)
public annotation class JvmField

/** P-422, P-514 (ADR-0069): allowed, no effect (default arguments are the same on every call); the compiler warns at each use. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CONSTRUCTOR)
public annotation class JvmOverloads

/** P-422, P-514 (ADR-0069): allowed, no effect (the Go name follows the dialect rules, not the JVM name); the compiler warns at each use. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.FILE, AnnotationTarget.PROPERTY, AnnotationTarget.CLASS)
public annotation class JvmName(val name: String)
