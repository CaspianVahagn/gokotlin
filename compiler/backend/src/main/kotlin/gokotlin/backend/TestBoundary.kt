package gokotlin.backend

import gokotlin.backend.lower.TestLowering
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-159 (GK-029): a declaration of a test source is not visible to another Go package. A Kotlin test (a file of `src/test/kotlin`, or any file with a `@Test` function) is written as a
 * `_test.go` file, which `go test` compiles with its own package only; the frontend analyses all sources as one module and lets a file of package A use a test helper of package B, which
 * `go test` then rejects (`undefined: docker.TEST_IMAGE`). This pass reports every such use at its position, as [DeclarationUses] walks them (calls, properties, enum entries, class literals, `is` / `as`,
 * supertypes, declared types and type arguments; not annotations, which leave nothing in Go). A use in the same Go package is fine (the tests of a package see each other). It runs
 * on the IR before any lowering, like [LibraryBoundary]. An `import` of such a declaration on its own is no error: Go has nothing to import until the declaration is used, and each use is reported.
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

    private class Scanner(private val file: IrFile, private val tests: Set<IrFile>, private val pkg: (IrFile) -> String, private val diagnostics: GoktDiagnostics) : DeclarationUses(annotations = false) {
        private val reported = HashSet<Pair<Int, String>>() // (offset, name): one report per use

        /** Reports [d] when it lives in a test file of another Go package. */
        override fun use(offset: Int, d: IrDeclaration) {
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
