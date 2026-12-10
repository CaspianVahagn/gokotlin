package gokotlin.backend

import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * The `internal` rule at the boundary of a dependency (P-145, ADR-0045 #5). The frontend analyses the project and its libraries as one Kotlin module, so it lets the project use a library's
 * `internal` declaration; Kotlin would not, because `internal` is scoped to a module. This pass reports every use, in a file of the project, of a declaration that is `internal` (or inside an `internal`
 * class) and lives in a file of a library: every reference that [DeclarationUses] walks (calls, properties, enum entries, class literals, `is` / `as`, supertypes, declared types and type arguments
 * such as `List<Hidden>`, P-171), annotations and their arguments included. It runs on the IR before any lowering, where an `inline` function of the library has not been inlined yet: its body is in a library file and is not scanned, so
 * a `@PublishedApi internal` declaration that a public `inline` function uses is reached through an inlined body only, which is allowed (as in Kotlin).
 *
 * [libraryFiles] maps the file name of every library source (as the frontend names the file) to the name of its library; the files in [files] that are in it are skipped.
 */
object LibraryBoundary {
    fun check(files: List<IrFile>, libraryFiles: Map<String, String>, diagnostics: GoktDiagnostics) {
        if (libraryFiles.isEmpty()) return
        for (file in files) {
            if (file.fileEntry.name in libraryFiles) continue
            val scanner = Scanner(file, libraryFiles, diagnostics)
            for (a in file.annotations) a.acceptVoid(scanner) // `@file:Marker(...)`
            file.acceptChildrenVoid(scanner)
        }
    }

    private class Scanner(private val file: IrFile, private val libraryFiles: Map<String, String>, private val diagnostics: GoktDiagnostics) : DeclarationUses(annotations = true) {
        private val reported = HashSet<Pair<Int, String>>() // (offset, name): one report per use

        /** Reports [d] when it is an `internal` one of a library. A declaration that is no source of a library (the stdlib, a Go stub, the project) is none. */
        override fun use(offset: Int, d: IrDeclaration) {
            val library = d.fileOrNull?.fileEntry?.name?.let { libraryFiles[it] } ?: return
            val internal = internalOwner(d) ?: return
            val name = (if (d is IrConstructor && internal === d.parent) displayName(internal) else displayName(d)) ?: return // `Hidden(1)`, `@Marker`: the class is internal
            if (offset < 0 || !reported.add(offset to name)) return
            val shown = if (internal === d || d is IrConstructor && internal === d.parent) name else "$name (a member of the internal '${(internal as IrDeclarationWithName).name.asString()}')"
            diagnostics.report(GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(offset) + 1, file.fileEntry.getColumnNumber(offset) + 1,
                "$shown is internal in the dependency $library: Kotlin's internal is scoped to the module that declares it, so a dependency's internal declaration is not part of its API"))
        }

        /** `'secret'`, `the constructor of 'Open'`: how a message names [d]; the accessor of a property is the property. */
        private fun displayName(d: IrDeclaration): String? = when {
            d is IrConstructor -> "the constructor of '${d.parentAsClass.name.asString()}'"
            d is IrSimpleFunction && d.correspondingPropertySymbol != null -> "'${d.correspondingPropertySymbol!!.owner.name.asString()}'"
            d is IrDeclarationWithName -> "'${d.name.asString()}'"
            else -> null
        }

        /** [d] or the nearest enclosing declaration that is `internal`, null when none is. */
        private fun internalOwner(d: IrDeclaration): IrDeclaration? {
            if ((d as? IrDeclarationWithVisibility)?.visibility == DescriptorVisibilities.INTERNAL) return d
            var parent: IrDeclarationParent? = d.parent
            while (parent != null && parent !is IrFile) {
                if ((parent as? IrDeclarationWithVisibility)?.visibility == DescriptorVisibilities.INTERNAL) return parent as IrDeclaration
                parent = (parent as? IrDeclaration)?.parent
            }
            return null
        }
    }
}
