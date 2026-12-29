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
 * P-296 (ADR-0052): [fixtureFiles] are the files of `src/testFixtures/kotlin`: ordinary (non-`_test.go`) files of their package that only a test build writes. They are for the tests: a use of one
 * from a file that is neither a test nor a fixture is an error (a production build has no such declaration), and a fixture that uses a declaration of a test file is one too (a non-test Go file
 * does not see a `_test.go` one, not even of its own package).
 *
 * P-827: a use of a test declaration from a main source is an error too, also in the same Go package: `gokt build` has no such declaration, and a non-test Go file does not see a `_test.go` one.
 * A file with a `@Test` function is a test wherever it is, so this can happen in `gokt build` as well.
 *
 * [testFiles] are the file names (as the frontend names them) of the test sources; [goPackage] is the Go import path of a file. Without one Go package per Kotlin package only the rules for
 * fixtures and main sources apply (the driver passes a constant package).
 */
object TestBoundary {
    /** A read of the `const val` [name] of the file [home] at [offset] of [file], of which the IR has only the value (P-827). */
    class ConstRead(val file: String, val offset: Int, val home: String, val name: String)

    fun check(files: List<IrFile>, testFiles: Set<String>, goPackage: (IrFile) -> String, diagnostics: GoktDiagnostics, fixtureFiles: Set<String> = emptySet(), constReads: List<ConstRead> = emptyList()) {
        val tests = files.filter { it.fileEntry.name in testFiles || TestLowering.hasTests(it) }.toSet()
        val fixtures = files.filter { it.fileEntry.name in fixtureFiles }.toSet()
        if (tests.isEmpty() && fixtures.isEmpty()) return
        val packages = HashMap<IrFile, String>() // lookups only
        fun pkg(f: IrFile) = packages.getOrPut(f) { goPackage(f) }
        val reads = constReads.groupBy { it.file } // lookups only
        val byName = files.associateBy { it.fileEntry.name } // lookups only
        for (file in files) {
            val scanner = Scanner(file, tests, fixtures, ::pkg, diagnostics)
            file.acceptChildrenVoid(scanner)
            // what a main source or a fixture must not read is an error whatever became of the value
            if (file !in tests) for (r in reads[file.fileEntry.name].orEmpty()) byName[r.home]?.let { scanner.use(r.offset, it, "'${r.name}'") { true } }
        }
    }

    private class Scanner(private val file: IrFile, private val tests: Set<IrFile>, private val fixtures: Set<IrFile>, private val pkg: (IrFile) -> String, private val diagnostics: GoktDiagnostics) : DeclarationUses(annotations = false) {
        private val reported = HashSet<Pair<Int, String>>() // (offset, name): one report per use

        /** Reports [d] when it lives in a file that [file] does not see. */
        override fun use(offset: Int, d: IrDeclaration) {
            val home = d.fileOrNull ?: return
            if (home !== file) use(offset, home, displayName(d) ?: return) { ExternalTests.isInternal(d) }
        }

        fun use(offset: Int, home: IrFile, name: String, internal: () -> Boolean) {
            val fromFixture = home in fixtures
            val message = when {
                fromFixture -> if (file in fixtures || file in tests) return else "FIXTURES_IN_MAIN"
                home !in tests -> return
                file in fixtures -> "TESTS_IN_FIXTURE"
                file !in tests -> "TESTS_IN_MAIN"
                pkg(home) == pkg(file) -> return
                // P-453: Go gives the external test package what the tests of its package export
                isExternalTestOf(file, home) && !internal() -> return
                else -> "TESTS_ELSEWHERE"
            }
            if (offset < 0 || !reported.add(offset to name)) return
            val declared = home.packageFqName.asString()
            val kotlinPackage = ExternalTests.base(declared).ifEmpty { "<default package>" }
            val text = when (message) {
                "FIXTURES_IN_MAIN" -> "$name is declared in the test fixtures of $kotlinPackage (src/testFixtures/kotlin), which only `gokt test` builds; main sources cannot use it: move the declaration to src/main/kotlin, or use it from a test"
                "TESTS_IN_MAIN" -> "$name is declared in the tests of $kotlinPackage, which only `gokt test` builds; main sources cannot use it: move the declaration to a file of src/main/kotlin without a @Test function, or use it from a test"
                "TESTS_IN_FIXTURE" -> "$name is declared in the tests of $kotlinPackage; a test fixture is an ordinary Go file and does not see test declarations (Go _test.go): move the declaration to src/testFixtures/kotlin"
                "TESTS_ELSEWHERE" if isExternalTestOf(file, home) -> "$name is internal in the tests of $kotlinPackage, and this file is in the external test package (@file:GoExternalTest), which Go gives only what is exported: make it public, or move it to src/testFixtures/kotlin"
                "TESTS_ELSEWHERE" if ExternalTests.isExternal(declared) -> "$name is declared in the external tests of $kotlinPackage (@file:GoExternalTest, the Go package of its own): only such a file of the same package set sees it; move the helper to src/testFixtures/kotlin, which the tests of every package see"
                else -> "$name is declared in the tests of $kotlinPackage; test declarations are not visible to other packages (Go _test.go): move the helper to src/testFixtures/kotlin, which the tests of every package see"
            }
            diagnostics.report(GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(offset) + 1, file.fileEntry.getColumnNumber(offset) + 1, text))
        }

        private fun isExternalTestOf(file: IrFile, home: IrFile): Boolean =
            file.packageFqName.asString().let { ExternalTests.isExternal(it) && ExternalTests.base(it) == home.packageFqName.asString() }

        /** `'TEST_IMAGE'`, `'Fixture'` (also for its constructor), `'Fixture.get'` (a member); the accessor of a property is the property. */
        private fun displayName(d: IrDeclaration): String? {
            val target: IrDeclaration = when {
                d is IrConstructor -> d.parent as? IrClass ?: return null
                d is IrClass && d.isCompanion -> d.parent as? IrClass ?: d
                d is IrSimpleFunction && d.correspondingPropertySymbol != null -> d.correspondingPropertySymbol!!.owner
                else -> d
            }
            val own = (target as? IrDeclarationWithName)?.name?.asString() ?: return null
            val owners = generateSequence((target.parent as? IrClass)) { it.parent as? IrClass }.filter { !it.isCompanion }.map { it.name.asString() }.toList().reversed()
            return "'" + (owners + own).joinToString(".") + "'"
        }
    }
}
