package kotlin.jvm

/** P-422 (Q1048): accepted so that Kotlin/JVM code compiles unchanged; no effect (a Go function has no static/instance split). */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER)
public annotation class JvmStatic

/** P-422 (Q1048): accepted so that Kotlin/JVM code compiles unchanged; no effect (a Go field has no getter/setter pair). */
@Target(AnnotationTarget.FIELD)
public annotation class JvmField

/** P-422 (Q1048): accepted so that Kotlin/JVM code compiles unchanged; no effect (default arguments are the same on every call). */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CONSTRUCTOR)
public annotation class JvmOverloads

/** P-422 (Q1048): accepted so that Kotlin/JVM code compiles unchanged; no effect (the Go name follows the dialect rules, not the JVM name). */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.FILE, AnnotationTarget.PROPERTY, AnnotationTarget.CLASS)
public annotation class JvmName(val name: String)
