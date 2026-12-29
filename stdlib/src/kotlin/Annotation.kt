package kotlin

public interface Annotation

public annotation class ExtensionFunctionType

// Kotlin's targets except TYPE / TYPEALIAS (Q838). EXPRESSION (P-819) needs the retention SOURCE, a rule of Kotlin for every annotation of that target
@Target(
    AnnotationTarget.FILE, AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.LOCAL_VARIABLE, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.FIELD,
    AnnotationTarget.EXPRESSION,
)
@Retention(AnnotationRetention.SOURCE)
public annotation class Suppress(vararg val names: String)

public annotation class Deprecated(val message: String, val level: DeprecationLevel = DeprecationLevel.WARNING)

public enum class DeprecationLevel { WARNING, ERROR, HIDDEN }

@Target(AnnotationTarget.TYPE)
public annotation class UnsafeVariance

/** The marker of a type-safe builder (S3-15): an implicit receiver of the same marker is not reachable from an inner lambda. Frontend only; no Go form. */
public annotation class DslMarker

/**
 * The frontend picks among overloads that differ only in the return type of a lambda argument (`sumOf { }` with an `Int`, `Long` or `Double`
 * selector) by the type of the lambda's last expression (P-10, Q78). Where a literal fits several (`sumOf { 2 }`), an overload without the annotation wins: as in Kotlin the ones for
 * `Int` and `UInt` have none (P-832). K2 looks the annotation up by its class id, `kotlin.OverloadResolutionByLambdaReturnType`.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class OverloadResolutionByLambdaReturnType

/**
 * Makes an `internal` declaration usable from a public `inline` function (P-145, ADR-0045 #5): the inline body is compiled into the caller, in a dependency's case into another package of the
 * program. The frontend looks the annotation up by its class id, `kotlin.PublishedApi`. A project that depends on a library still cannot use its `@PublishedApi internal` declarations directly.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.CONSTRUCTOR)
public annotation class PublishedApi

/**
 * The name of a parameter of a function type (`(next: Renderer) -> Renderer`, P-334): the frontend puts it on the inferred type of a lambda for such a type and looks the
 * class up by its class id, `kotlin.ParameterName`. Documentation only: the Go func type has no parameter names.
 */
@Target(AnnotationTarget.TYPE)
public annotation class ParameterName(val name: String)
