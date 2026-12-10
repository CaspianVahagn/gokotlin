package gokotlin.backend

import gokotlin.backend.lower.TestLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrOverridableDeclaration
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-159 (GK-029): a declaration of a test source is not visible to another Go package. A Kotlin test (a file of `src/test/kotlin`, or any file with a `@Test` function) is written as a
 * `_test.go` file, which `go test` compiles with its own package only; the frontend analyses all sources as one module and lets a file of package A use a test helper of package B, which
 * `go test` then rejects (`undefined: docker.TEST_IMAGE`). This pass reports every such use at its position: a call, a constructor call, a property access, a callable reference, an `object`, an
 * enum entry, a class literal, an `is` / `as` check, a supertype, a type argument of a call, and the declared type of a variable, a parameter, a field or a function (type arguments
 * included). A use in the same Go package is fine (the tests of a package see each other). It runs on the IR before any lowering, like [LibraryBoundary]. An `import` of such a declaration
 * on its own is no error: Go has nothing to import until the declaration is used, and each use is reported.
 *
 * [testFiles] are the file names (as the frontend names them) of the test sources; [goPackage] is the Go import path of a file. Only a build with one Go package per Kotlin package needs
 * the check (the driver skips it otherwise).
 */
object TestBoundary {
    fun check(files: List<IrFile>, testFiles: Set<String>, goPackage: (IrFile) -> String, diagnostics: GoktDiagnostics) {
        val tests = files.filter { it.fileEntry.name in testFiles || TestLowering.hasTests(it) }.toSet()
        if (tests.isEmpty()) return
        val packages = HashMap<IrFile, String>() // lookups only
        fun pkg(f: IrFile) = packages.getOrPut(f) { goPackage(f) }
        for (file in files) file.acceptChildrenVoid(Scanner(file, tests, ::pkg, diagnostics))
    }

    private class Scanner(private val file: IrFile, private val tests: Set<IrFile>, private val pkg: (IrFile) -> String, private val diagnostics: GoktDiagnostics) : IrVisitorVoid() {
        private val reported = HashSet<Pair<Int, String>>() // (offset, name): one report per use

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitCall(expression: IrCall) { access(expression); super.visitCall(expression) }
        override fun visitConstructorCall(expression: IrConstructorCall) { access(expression); super.visitConstructorCall(expression) }
        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { access(expression); super.visitDelegatingConstructorCall(expression) }
        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { access(expression); super.visitEnumConstructorCall(expression) }
        override fun visitFunctionReference(expression: IrFunctionReference) { access(expression); super.visitFunctionReference(expression) }
        override fun visitPropertyReference(expression: IrPropertyReference) { access(expression); super.visitPropertyReference(expression) }
        override fun visitGetObjectValue(expression: IrGetObjectValue) { use(expression.startOffset, expression.symbol.owner); super.visitGetObjectValue(expression) }
        override fun visitGetEnumValue(expression: IrGetEnumValue) { use(expression.startOffset, expression.symbol.owner); super.visitGetEnumValue(expression) }
        override fun visitGetField(expression: IrGetField) { expression.symbol.owner.correspondingPropertySymbol?.owner?.let { use(expression.startOffset, it) }; super.visitGetField(expression) }
        override fun visitSetField(expression: IrSetField) { expression.symbol.owner.correspondingPropertySymbol?.owner?.let { use(expression.startOffset, it) }; super.visitSetField(expression) }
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

        override fun visitValueParameter(declaration: IrValueParameter) {
            if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
            super.visitValueParameter(declaration)
        }

        override fun visitVariable(declaration: IrVariable) {
            if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
            super.visitVariable(declaration)
        }

        override fun visitField(declaration: IrField) {
            if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
            super.visitField(declaration)
        }

        /** The callee of a call or reference and its explicit type arguments (`listOf<Fixture>()`). */
        private fun access(e: IrMemberAccessExpression<*>) {
            use(e.startOffset, e.symbol.owner as IrDeclaration)
            for (t in e.typeArguments) if (t != null) type(e.startOffset, t)
        }

        /** The classes that [t] names, its type arguments included (`List<Fixture>`). */
        private fun type(offset: Int, t: IrType) {
            t.classOrNull?.owner?.let { use(offset, it) }
            for (a in (t as? IrSimpleType)?.arguments.orEmpty()) (a as? IrTypeProjection)?.type?.let { type(offset, it) }
        }

        /** Reports [declaration] when it lives in a test file of another Go package. */
        private fun use(offset: Int, declaration: IrDeclaration) {
            val d = if (declaration is IrOverridableDeclaration<*> && declaration.isFakeOverride) (declaration as? IrSimpleFunction)?.resolveFakeOverride() ?: declaration else declaration
            val home = d.fileOrNull ?: return
            if (home === file || home !in tests || pkg(home) == pkg(file)) return
            val name = displayName(d) ?: return
            if (offset < 0 || !reported.add(offset to name)) return
            val kotlinPackage = home.packageFqName.asString().ifEmpty { "<default package>" }
            diagnostics.report(GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(offset) + 1, file.fileEntry.getColumnNumber(offset) + 1,
                "$name is declared in the tests of $kotlinPackage; test declarations are not visible to other packages (Go _test.go)"))
        }

        /** `'TEST_IMAGE'`, `'Fixture'` (also for its constructor), `'Fixture.get'` (a member); the accessor of a property is the property. */
        private fun displayName(d: IrDeclaration): String? {
            val target: IrDeclaration = when {
                d is IrConstructor -> d.parent as? IrClass ?: return null
                d is IrSimpleFunction && d.correspondingPropertySymbol != null -> d.correspondingPropertySymbol!!.owner
                else -> d
            }
            val own = (target as? IrDeclarationWithName)?.name?.asString() ?: return null
            val owners = generateSequence((target.parent as? IrClass)) { it.parent as? IrClass }.map { it.name.asString() }.toList().reversed()
            return "'" + (owners + own).joinToString(".") + "'"
        }
    }
}
