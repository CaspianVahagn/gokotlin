package gokotlin.backend

import gokotlin.backend.lower.TestLowering
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-453: external test packages. A test file with `@file:GoExternalTest` is a file of another Go package (`a_test`) than the other files of its Kotlin package `a`.
 * [apply] is the one place that answers this: after the frontend (to which the file stays in `a`) it moves the file to the package `a.<external test>`, a name
 * that no Kotlin source can write. Every later "same Go package" question is then answered by comparing Kotlin package names, as for any two packages: the names,
 * the import qualifiers, [TestBoundary]. [goPackage] of the driver maps the name back to the directory of `a`. The package is a consumer only and does not count as
 * a package of the program ([countsAsPackage]): adding such a test does not change the Go of the program.
 */
object ExternalTests {
    private const val ANNOTATION = "gokotlin.GoExternalTest"
    private val MARK = Name.special("<external test>")

    fun isExternal(kotlinPackage: String): Boolean = kotlinPackage.endsWith(MARK.asString())

    /** The Kotlin package [kotlinPackage] as the source declares it. */
    fun base(kotlinPackage: String): String = kotlinPackage.removeSuffix(MARK.asString()).removeSuffix(".")

    fun countsAsPackage(file: IrFile): Boolean = !isExternal(file.packageFqName.asString())

    /**
     * Checks the annotation and the test files' package names, moves the annotated files and reports their uses of declarations that Go does not export to them.
     * [testFiles] are the names of the test sources, [goName] is the Go package name of a Kotlin package (null when the project is one Go package: no externals then),
     * [libraries] is true when the program has library headers (several Go packages whatever the files say).
     * Returns true when there are external tests and `internal` is not exported.
     */
    fun apply(files: List<IrFile>, testFiles: Set<String>, goName: ((String) -> String)?, libraries: Boolean, diagnostics: GoktDiagnostics): Boolean {
        val moved = ArrayList<IrFile>()
        for (file in files) {
            val annotation = file.annotations.firstOrNull { it.type.classFqName?.asString() == ANNOTATION }
            val test = file.fileEntry.name in testFiles
            if (annotation == null && !test && !TestLowering.hasTests(file)) continue
            val kotlin = file.packageFqName.asString()
            val name = goName?.invoke(kotlin)
            fun report(offset: Int, text: String) = diagnostics.report(at(file, offset, text))
            when {
                // P-748: an external test package imports the package under test, and Go cannot import `main`, whether or not the test uses it
                annotation != null && name == "main" && (test || TestLowering.hasTests(file)) -> report(annotation.startOffset, "@file:GoExternalTest is not allowed on a test of the program's `main` package, which Go cannot import: remove the annotation (the test is then in `package main`), or move the code under test into another package")
                annotation != null && (!test || goName == null) -> report(annotation.startOffset, "@file:GoExternalTest is for the test files of a project (src/test/kotlin): only a test is in the Go package `<name>_test`")
                name?.endsWith("_test") == true -> report(annotation?.startOffset ?: -1, "the test file is in package $kotlin, whose Go package name '$name' ends in _test: Go reads that as an external test package; rename the package (for the external tests of a package use its own name and @file:GoExternalTest)")
                annotation != null -> moved += file
            }
        }
        if (moved.isEmpty()) return false
        for (file in moved) file.packageFqName = file.packageFqName.child(MARK)
        // `internal` is exported when the program has several packages (GoNaming.exportInternal)
        if (libraries || files.filter(::countsAsPackage).map { it.packageFqName.asString() }.distinct().size > 1) return false
        for (file in moved) file.acceptChildrenVoid(Scanner(file, testFiles, diagnostics))
        return true
    }

    private fun at(file: IrFile, offset: Int, text: String): GoktDiagnostic =
        if (offset < 0) GoktDiagnostic(file.fileEntry.name, 1, 1, text)
        else GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(offset) + 1, file.fileEntry.getColumnNumber(offset) + 1, text)

    /** True when [d] or a class around it is `internal`. */
    internal fun isInternal(d: IrDeclaration): Boolean {
        var x: IrDeclaration = d
        while (true) {
            if ((x as? IrDeclarationWithVisibility)?.visibility == DescriptorVisibilities.INTERNAL) return true
            val parent: IrDeclarationParent = x.parent
            x = parent as? IrClass ?: return false
        }
    }

    private class Scanner(private val file: IrFile, private val testFiles: Set<String>, private val diagnostics: GoktDiagnostics) : DeclarationUses(annotations = false) {
        private val home = base(file.packageFqName.asString())
        private val reported = HashSet<Pair<Int, String>>() // (offset, name): one report per use

        override fun use(offset: Int, d: IrDeclaration) {
            val from = d.fileOrNull ?: return
            // an `internal` helper of the package's own tests is [TestBoundary]'s to report
            if (from.packageFqName.asString() != home || !isInternal(d) || from.fileEntry.name in testFiles || TestLowering.hasTests(from)) return
            val target: IrDeclaration = when {
                d is IrConstructor -> d.parent as? IrClass ?: return
                d is IrSimpleFunction && d.correspondingPropertySymbol != null -> d.correspondingPropertySymbol!!.owner
                else -> d
            }
            val name = (target as? IrDeclarationWithName)?.name?.asString() ?: return
            if (offset < 0 || !reported.add(offset to name)) return
            diagnostics.report(at(file, offset, "'$name' is internal in package $home: this file is in the external test package (@file:GoExternalTest), which Go gives only what the package exports; make it public, or remove the annotation"))
        }
    }
}
