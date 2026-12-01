package kotlin

public interface Annotation

public annotation class ExtensionFunctionType

@Target(AnnotationTarget.FILE, AnnotationTarget.CLASS)
public annotation class Suppress(vararg val names: String)

public annotation class Deprecated(val message: String, val level: DeprecationLevel = DeprecationLevel.WARNING)

public enum class DeprecationLevel { WARNING, ERROR, HIDDEN }

@Target(AnnotationTarget.TYPE)
public annotation class UnsafeVariance

/** The marker of a type-safe builder (S3-15): an implicit receiver of the same marker is not reachable from an inner lambda. Frontend only; no Go form. */
public annotation class DslMarker
