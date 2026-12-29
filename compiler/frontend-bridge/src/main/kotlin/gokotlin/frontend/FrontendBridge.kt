package gokotlin.frontend

import java.nio.file.Path

data class FrontendOptions(
    /** Diagnostic and dump paths are rendered relative to this directory when the file lies below it. */
    val root: Path? = null,
    val moduleName: String = "main",
    /** Analyse the stdlib alone (verification only): `sources` may be empty. */
    val includeStdlib: Boolean = true,
    /**
     * Generated Go binding stubs (S5-04, the `.kt` files under `build/gokt/bindings/go`): analysed together with the program like the stdlib, but they are not
     * user files (no Go is generated for them) and their diagnostics are reported with the path of the stub.
     */
    val stubSources: List<Path> = emptyList(),
    /**
     * P-198b (ADR-0045, amendment "Amended for P-198"): the sources (a subset of the analysed ones, normally those of a library) whose header is written: [FrontendResult.Success.header]
     * holds it. Empty: no header (every normal compile).
     */
    val headerSources: List<Path> = emptyList(),
    /**
     * P-198c (ADR-0045 B'): the library headers (written by P-198b) that the program is analysed against in place of the libraries' sources: analysed with the program
     * like [stubSources] (no platform checkers, no Go is generated for them), their IR files are [FrontendResult.Success.headerFiles], in this order.
     */
    val libraryHeaders: List<Path> = emptyList(),
    /**
     * P-255: run the checkers over the stdlib too. Off in a build: the stdlib is part of `gokt` and was checked when `gokt` was built (`:stdlib:checkStdlib`).
     */
    val checkStdlib: Boolean = false,
    /** P-809: those of the analysed sources that are tests, and those that are test fixtures, which the main sources do not see (constants of the same name). */
    val testSources: Set<Path> = emptySet(),
    val fixtureSources: Set<Path> = emptySet(),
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
