package gokotlin.backend

import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrOverridableDeclaration
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * The `internal` rule at the boundary of a dependency (P-145, ADR-0045 #5). The frontend analyses the project and its libraries as one Kotlin module, so it lets the project use a library's
 * `internal` declaration; Kotlin would not, because `internal` is scoped to a module. This pass reports every use, in a file of the project, of a declaration that is `internal` (or inside an `internal`
 * class) and lives in a file of a library: a call, a constructor call, a property access, a callable reference, an `object`, a class literal, an `is` / `as` check, a supertype, and the declared type of
 * a variable, a parameter or a function. It runs on the IR before any lowering, where an `inline` function of the library has not been inlined yet: its body is in a library file and is not scanned, so
 * a `@PublishedApi internal` declaration that a public `inline` function uses is reached through an inlined body only, which is allowed (as in Kotlin).
 *
 * [libraryFiles] maps the file name of every library source (as the frontend names the file) to the name of its library; the files in [files] that are in it are skipped.
 */
object LibraryBoundary {
    fun check(files: List<IrFile>, libraryFiles: Map<String, String>, diagnostics: GoktDiagnostics) {
        if (libraryFiles.isEmpty()) return
        for (file in files) {
            if (file.fileEntry.name in libraryFiles) continue
            file.acceptChildrenVoid(Scanner(file, libraryFiles, diagnostics))
        }
    }

    private class Scanner(private val file: IrFile, private val libraryFiles: Map<String, String>, private val diagnostics: GoktDiagnostics) : IrVisitorVoid() {
        private val reported = HashSet<Pair<Int, String>>() // (offset, name): one report per use

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitCall(expression: IrCall) { use(expression.startOffset, expression.symbol.owner); super.visitCall(expression) }
        override fun visitConstructorCall(expression: IrConstructorCall) { use(expression.startOffset, expression.symbol.owner); super.visitConstructorCall(expression) }
        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { use(expression.startOffset, expression.symbol.owner); super.visitDelegatingConstructorCall(expression) }
        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { use(expression.startOffset, expression.symbol.owner); super.visitEnumConstructorCall(expression) }
        override fun visitFunctionReference(expression: IrFunctionReference) { use(expression.startOffset, expression.symbol.owner); super.visitFunctionReference(expression) }
        override fun visitPropertyReference(expression: IrPropertyReference) { use(expression.startOffset, expression.symbol.owner); super.visitPropertyReference(expression) }
        override fun visitGetObjectValue(expression: IrGetObjectValue) { use(expression.startOffset, expression.symbol.owner); super.visitGetObjectValue(expression) }
        override fun visitGetField(expression: IrGetField) { field(expression.startOffset, expression.symbol.owner.correspondingPropertySymbol?.owner); super.visitGetField(expression) }
        override fun visitSetField(expression: IrSetField) { field(expression.startOffset, expression.symbol.owner.correspondingPropertySymbol?.owner); super.visitSetField(expression) }
        override fun visitClassReference(expression: IrClassReference) { type(expression.startOffset, expression.classType); super.visitClassReference(expression) }
        override fun visitTypeOperator(expression: IrTypeOperatorCall) { type(expression.startOffset, expression.typeOperand); super.visitTypeOperator(expression) }

        override fun visitClass(declaration: IrClass) {
            for (t in declaration.superTypes) type(declaration.startOffset, t)
            super.visitClass(declaration)
        }

        override fun visitSimpleFunction(declaration: IrSimpleFunction) {
            if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.returnType)
            super.visitSimpleFunction(declaration)
        }

        override fun visitValueParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrValueParameter) {
            if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
            super.visitValueParameter(declaration)
        }

        override fun visitVariable(declaration: org.jetbrains.kotlin.ir.declarations.IrVariable) {
            if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
            super.visitVariable(declaration)
        }

        private fun field(offset: Int, property: IrProperty?) { if (property != null) use(offset, property) }

        private fun type(offset: Int, t: IrType) {
            val cls = t.classOrNull?.owner ?: return
            use(offset, cls)
        }

        /** Reports [declaration] when it is an `internal` one of a library. A declaration that is no source of a library (the stdlib, a Go stub, the project) is none. */
        private fun use(offset: Int, declaration: IrDeclaration) {
            val d = if (declaration is IrOverridableDeclaration<*> && declaration.isFakeOverride) (declaration as? IrSimpleFunction)?.resolveFakeOverride() ?: declaration else declaration
            val library = d.fileOrNull?.fileEntry?.name?.let { libraryFiles[it] } ?: return
            val internal = internalOwner(d) ?: return
            val name = displayName(d) ?: return
            if (offset < 0 || !reported.add(offset to name)) return
            val shown = if (internal === d) name else "$name (a member of the internal '${(internal as IrDeclarationWithName).name.asString()}')"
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
