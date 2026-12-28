package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceFile
import java.io.ByteArrayInputStream
import java.io.InputStream

/** A source file held in memory (stdlib resources, tests). */
internal class TextSourceFile(override val path: String, val text: String) : KtSourceFile {
    override val name: String get() = path.substringAfterLast('/')
    override val extension: String get() = name.substringAfterLast('.', "")
    override fun getContentsAsStream(): InputStream = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))
    override fun equals(other: Any?): Boolean = other is TextSourceFile && other.path == path
    override fun hashCode(): Int = path.hashCode()
    override fun toString(): String = path
}

/**
 * The gokotlin stdlib sources, copied from `stdlib/src` into this module's resources by Gradle
 * (`gokotlin-stdlib/index.txt` lists the relative paths; a jar cannot be listed portably).
 */
object StdlibSources {
    const val PREFIX = "<stdlib>/"
    private const val ROOT = "gokotlin-stdlib/"

    /** Relative paths such as `kotlin/Any.kt`, sorted. */
    fun paths(): List<String> {
        val index = resource(ROOT + "index.txt") ?: error("stdlib resources missing from the classpath ($ROOT" + "index.txt)")
        return index.lines().map { it.trim() }.filter { it.isNotEmpty() }.sorted()
    }

    internal fun files(): List<TextSourceFile> =
        paths().map { TextSourceFile(PREFIX + it, resource(ROOT + it) ?: error("stdlib resource missing: $it")) }

    /**
     * S0-09c tripwire: `@IntrinsicConstEvaluation` makes the compiler fold calls to the annotated function with JVM semantics
     * (32-bit `Int`), which D1 forbids; no stdlib declaration may carry it. Returns `path:line` of every use.
     */
    internal fun intrinsicConstEvaluationUses(files: List<TextSourceFile>): List<Diagnostic> = files.flatMap { f ->
        f.text.lineSequence().withIndex().filter { (_, l) -> "IntrinsicConstEvaluation" in l }.map { (i, _) ->
            Diagnostic(
                Severity.ERROR, f.path, i + 1, 1,
                "@IntrinsicConstEvaluation is forbidden in the gokotlin stdlib: the compiler would fold calls with 32-bit Int semantics (S0-09c, D1)",
                "STDLIB_INTRINSIC_CONST_EVALUATION",
            )
        }.toList()
    }

    private fun resource(name: String): String? =
        StdlibSources::class.java.classLoader.getResourceAsStream(name)?.use { it.readBytes().toString(Charsets.UTF_8) }
}
