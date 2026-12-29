package gokotlin.frontend

import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.util.SymbolTable

sealed interface FrontendResult {
    /** Non-error diagnostics are kept so the driver can print warnings. */
    val diagnostics: List<Diagnostic>

    /** This result with [more] in front of its diagnostics (P-441: the declarations left out of the binding stubs). */
    fun withDiagnostics(more: List<Diagnostic>): FrontendResult = when (this) {
        is Success -> Success(irModule, irBuiltIns, symbolTable, userFiles, more + diagnostics, sourceForms, header, headerFiles)
        is Failure -> Failure(more + diagnostics)
    }

    /**
     * One IR module holding the gokotlin stdlib sources and the user sources (ADR-0001).
     * Only IR types are exposed, never FIR/CLI types (T11).
     */
    class Success(
        val irModule: IrModuleFragment,
        val irBuiltIns: IrBuiltIns,
        val symbolTable: SymbolTable,
        /** IR files that come from the caller's sources, in the order given; the rest of `irModule.files` is stdlib. */
        val userFiles: List<IrFile>,
        override val diagnostics: List<Diagnostic>,
        /** The KDoc of the user's declarations and the written form of their integer constants (P-247). */
        val sourceForms: SourceForms = SourceForms.NONE,
        /** P-198b: the header of [FrontendOptions.headerSources], null when none was asked for. Its Go names are the backend's ([HeaderFile.text]). */
        val header: LibraryHeader? = null,
        /** P-198c: the IR files of [FrontendOptions.libraryHeaders], in that order: reachable from the program, no Go is generated for them. */
        val headerFiles: List<IrFile> = emptyList(),
        /** P-827: the reads of a `const val` of another file of the program, which the IR has as values. */
        val constReads: List<ConstRead> = emptyList(),
    ) : FrontendResult {
        val stdlibFiles: List<IrFile> get() = irModule.files.filter { f -> userFiles.none { it === f } && headerFiles.none { it === f } }
    }

    class Failure(override val diagnostics: List<Diagnostic>) : FrontendResult {
        val errors: List<Diagnostic> get() = diagnostics.filter { it.severity == Severity.ERROR }
    }
}

/** A read of the `const val` [name] (`LIMIT`, `Kit.NAME`), which the file [home] declares, at [offset] of [file]; the files as the frontend names them. */
data class ConstRead(val file: String, val offset: Int, val home: String, val name: String)
