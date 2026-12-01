package gokotlin.frontend

import java.nio.file.Path

data class FrontendOptions(
    /** Diagnostic and dump paths are rendered relative to this directory when the file lies below it. */
    val root: Path? = null,
    val moduleName: String = "main",
    /** Analyse the stdlib alone (verification only): `sources` may be empty. */
    val includeStdlib: Boolean = true,
)

/** Single entry point over the Kotlin compiler frontend (ADR-0001). Thread-confined: call from one thread at a time. */
object FrontendBridge {
    /**
     * Parses and resolves `sources` together with the gokotlin stdlib sources and converts them to IR.
     * Frontend errors (including internal compiler failures) are returned as [FrontendResult.Failure], never thrown.
     */
    @Synchronized
    fun analyze(sources: List<Path>, options: FrontendOptions = FrontendOptions()): FrontendResult =
        Pipeline.run(sources, options)
}
