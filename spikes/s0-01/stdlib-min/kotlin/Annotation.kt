package kotlin

public interface Annotation


@Target(AnnotationTarget.FILE, AnnotationTarget.CLASS)
public annotation class Suppress(vararg val names: String)

public annotation class Deprecated(val message: String, val level: DeprecationLevel = DeprecationLevel.WARNING)

public enum class DeprecationLevel { WARNING, ERROR, HIDDEN }
