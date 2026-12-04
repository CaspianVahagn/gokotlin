package kotlin

public interface Annotation

public annotation class ExtensionFunctionType

@Target(AnnotationTarget.FILE, AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
public annotation class Suppress(vararg val names: String)

public annotation class Deprecated(val message: String, val level: DeprecationLevel = DeprecationLevel.WARNING)

public enum class DeprecationLevel { WARNING, ERROR, HIDDEN }

@Target(AnnotationTarget.TYPE)
public annotation class UnsafeVariance

/** The marker of a type-safe builder (S3-15): an implicit receiver of the same marker is not reachable from an inner lambda. Frontend only; no Go form. */
public annotation class DslMarker

/**
 * The frontend picks among overloads that differ only in the return type of a lambda argument (`sumOf { }` with an `Int`, `Long` or `Double`
 * selector) by the type of the lambda's last expression (P-10, Q78). K2 looks the annotation up by its class id, `kotlin.OverloadResolutionByLambdaReturnType`.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class OverloadResolutionByLambdaReturnType
