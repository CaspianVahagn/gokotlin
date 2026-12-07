package gokotlin

/**
 * Embeds files into the program the Go way (P-117, ADR-0041): `@GoEmbed("banner.txt") val banner: String = embedded()` is `//go:embed banner.txt` on
 * `var banner string`. The type of the property decides the form: `String` (one file as text), `ByteArray` (one file as bytes, `[]byte`) or `go.embed.FS`
 * (any number of files and directories, read through the `embed.FS` methods).
 *
 * [patterns] are Go `//go:embed` patterns (`*`, `?`, `[a-z]`, a directory embeds its tree without the files that start with `.` or `_`, `all:` keeps them), resolved against
 * `src/main/resources/` of the project. The build copies the matched files next to the generated Go file of the Kotlin package. A pattern that matches nothing, one that
 * is absolute or contains `..`, and a property that is not a top-level `val` of one of the three types are errors.
 *
 * Kotlin wants an initializer for a `val`: it is the placeholder [embedded], the compiler writes no Go for it.
 */
@Target(AnnotationTarget.PROPERTY)
public annotation class GoEmbed(vararg val patterns: String)

/** The placeholder initializer of a [GoEmbed] property: `@GoEmbed("a.txt") val a: String = embedded()`. Never called. */
public fun <T> embedded(): T = throw IllegalStateException("embedded() is the initializer of a @GoEmbed property, which the compiler turns into a go:embed directive")
