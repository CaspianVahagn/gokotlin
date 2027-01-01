package kotlin

import kotlin.reflect.KClass

/** Marks an annotation class as the marker of an experimental API: a use needs [OptIn]. The frontend looks it up by its class id. */
@Target(AnnotationTarget.CLASS)
public annotation class RequiresOptIn(val message: String = "", val level: Level = Level.ERROR) {
    public enum class Level { WARNING, ERROR }
}

/** Accepts the experimental API of the given markers. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.LOCAL_VARIABLE, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.EXPRESSION, AnnotationTarget.FILE)
@Retention(AnnotationRetention.SOURCE)
public annotation class OptIn(vararg val markerClass: KClass<out Annotation>)

/** The marker of the experimental API of Kotlin's stdlib (`allEqual`, P-610): declared so that `@OptIn(ExperimentalStdlibApi::class)`, which the JVM asks for, resolves. */
@RequiresOptIn
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
public annotation class ExperimentalStdlibApi

/** A subclass of the annotated class or interface needs the opt-in of the markers, a use does not (P-872). The frontend checks it. */
@Target(AnnotationTarget.CLASS)
public annotation class SubclassOptInRequired(vararg val markerClass: KClass<out Annotation>)
