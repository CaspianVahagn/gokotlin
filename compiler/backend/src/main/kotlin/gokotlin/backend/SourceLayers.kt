package gokotlin.backend

import gokotlin.backend.lower.UserCode
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrDeclarationReference
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrTypeVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/** Which builds have a source file: every build (the main sources), or only a test build. A file sees the declarations of its own layer and of those before it ([TestBoundary]). */
enum class SourceLayer {
    MAIN,
    /** `src/testFixtures/kotlin` (P-296, ADR-0052). */
    FIXTURES,
    /** `src/test/kotlin`, and any file with a `@Test` function. */
    TESTS,
}

/**
 * P-336, P-809: the layers of the files of a compile. `gokt test` writes the Go of the main sources that `gokt build` writes, so what decides about a main file by looking at the whole
 * program (its names, first of all) asks only the files of [upTo] its layer, and a test declaration gives way.
 *
 * Not what the main code has to be *correct* in the test build: an analysis that proves something of every caller or implementation (no class overrides this member, nothing writes to
 * this array, no `toString` prints) counts the tests too, and a helper that only a test needs of a main declaration (the key struct of a data class, `BoxAny`, the helper of a default argument
 * or the accessor of a private declaration for another package) is in the main declaration's file.
 */
class SourceLayers(private val tests: Set<IrFile> = emptySet(), private val fixtures: Set<IrFile> = emptySet()) {
    fun of(file: IrFile?): SourceLayer = if (file in tests) SourceLayer.TESTS else if (file in fixtures) SourceLayer.FIXTURES else SourceLayer.MAIN

    fun of(d: IrDeclaration): SourceLayer = of(d.fileOrNull)

    /** The layers that this compile has, the main sources first. */
    val present: List<SourceLayer> = SourceLayer.entries.filter { it == SourceLayer.MAIN || it == SourceLayer.FIXTURES && fixtures.isNotEmpty() || it == SourceLayer.TESTS && tests.isNotEmpty() }

    fun upTo(layer: SourceLayer, files: List<IrFile>): List<IrFile> = if (present.size == 1) files else files.filter { of(it) <= layer }

    /**
     * True when a file of the tests or fixtures needs, from another Go package, what the main sources export only as one of several packages (GoNaming.exportsInternal): an `internal` or
     * `protected` declaration, the pieces that extend a class or an interface, the func type of a `fun interface`, the type of an `object`. Asked after the lowerings, so the copies of
     * default arguments and inlined bodies count.
     */
    fun needInternals(files: List<IrFile>): Boolean {
        val scan = Uses()
        for (f in files) if (of(f) != SourceLayer.MAIN) { scan.home = f.packageFqName.asString(); f.acceptChildrenVoid(scan); if (scan.found) return true }
        return false
    }

    private inner class Uses : IrTypeVisitorVoid() {
        var home = ""
        var found = false

        private fun ofMain(d: IrDeclaration): Boolean = d.fileOrNull.let { it != null && UserCode.isUser(it) && of(it) == SourceLayer.MAIN && it.packageFqName.asString() != home }

        private fun hidden(d: IrDeclaration): Boolean {
            var x: IrDeclaration? = d
            while (x != null) {
                if ((x as? IrDeclarationWithVisibility)?.visibility.let { it == DescriptorVisibilities.INTERNAL || it == DescriptorVisibilities.PROTECTED }) return true
                x = x.parent as? IrDeclaration
            }
            return false
        }

        /** A class of another package calls the bodies of the default members of the interface [c]. */
        private fun hasBodies(c: IrClass): Boolean = c.declarations.any { d ->
            (if (d is IrProperty) listOfNotNull(d.getter, d.setter) else listOfNotNull(d as? IrSimpleFunction)).any { !it.isFakeOverride && it.body != null }
        }

        override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }

        override fun visitType(container: IrElement, type: IrType) {
            val c = type.classOrNull?.takeIf { it.isBound }?.owner ?: return
            // reading the object names its value, not its type
            if (ofMain(c) && (hidden(c) || c.kind == ClassKind.OBJECT && !(container is IrGetObjectValue && container.symbol == c.symbol))) found = true
        }

        override fun visitDeclarationReference(expression: IrDeclarationReference) {
            val d = if (expression.symbol.isBound) expression.symbol.owner as? IrDeclaration else null
            if (d != null) {
                val real = if (d is IrSimpleFunction && d.isFakeOverride) d.resolveFakeOverride() ?: d else d
                val property = (real as? IrSimpleFunction)?.correspondingPropertySymbol?.owner
                if (ofMain(real) && (hidden(real) || property != null && hidden(property))) found = true
            }
            super.visitDeclarationReference(expression)
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            if (expression.operator == IrTypeOperator.SAM_CONVERSION && expression.typeOperand.classOrNull?.owner?.let(::ofMain) == true) found = true
            super.visitTypeOperator(expression)
        }

        override fun visitClass(declaration: IrClass) {
            if (declaration.getAllSuperclasses().any { ofMain(it) && (it.kind != ClassKind.INTERFACE || hasBodies(it)) }) found = true
            super.visitClass(declaration)
        }
    }
}
