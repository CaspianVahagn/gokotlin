package gokotlin.internal

// P-198b (ADR-0045, amendment "Amended for P-198"): the annotations of a library header, the `.kt` form of a gokotlin library that a program's frontend analyses in place
// of the library's sources. The compiler writes them; user code does not.

/**
 * Marks a file as the header of a library source (P-198b): its declarations are the library's API as the library's own compile saw it, signatures without bodies (but
 * the `inline` bodies and the default arguments), and its `internal` declarations are the library's (a program that uses one gets ADR-0045 #5's error, P-198c).
 */
@Target(AnnotationTarget.FILE)
public annotation class GoHeader

/**
 * P-693: what the `toString` (`text`) and the `equals`, `hashCode` and `compareTo` (`compare`) of the classes of a header's source do besides giving their result, one `<member>.<effect>=<type>`
 * per type that may hide such a class: `text.writes=lib.Loud`, `text.writes=kotlin.Any`, `text.fails=lib.Shape`, `compare.locals=...`. Not written for a source without such a member. A
 * program keeps Kotlin's order where it makes a text of such a type or compares it. P-712: `null.equals=lib.Yes` is a type that may hide a class whose `equals` does something for null.
 * P-710: `flow.catches=lib.retry(...)#0:swallows` is a function that catches an exception of an `emit` it runs through that parameter
 * (`gokotlin.backend.lower.CheckedEmitLowering` has the other forms).
 */
@Target(AnnotationTarget.FILE)
public annotation class GoHeaderEffects(vararg val effects: String)

/**
 * The Go names that the library's own compile chose for a declaration of its header (P-198b), one `role=Name` per Go name: `type=Counter_2`, `new=NewCounter_2`,
 * `func=Show_Int`, `field=count`, `get=Count`. A program's compile takes them from here and never computes a library Go name again (P-198c). The roles are listed
 * in ADR-0045 (amendment "Amended in P-198b": the header format).
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FIELD)
public annotation class GoHeaderNames(vararg val names: String)
