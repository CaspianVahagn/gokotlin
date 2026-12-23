package gokotlin.frontend

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.FirTypeAlias
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-441: one declaration of a Go binding stub that Kotlin rejects does not make its whole Go package unusable. The self-check of the stubs is the frontend run of the build
 * itself, so a build whose stubs are fine pays nothing: only when an analysis reports errors in a stub, each declaration that holds one (the innermost member, else the
 * top-level declaration, found in the FIR tree by its source range) is replaced by the comment `// gokt-bind: left out: <name>: <Kotlin's message>` in the text that is
 * analysed, and the analysis runs again. A declaration that needs a left-out one fails in the next round and goes too.
 *
 * The file on disk stays as the generator wrote it (the native `gokt` owns it), the line count of the text too, so a position in a stub still names the generated line.
 * Every declaration left out is a warning of the result. Each round removes at least one declaration of a finite set, and [MAX_ROUNDS] bounds the extra analyses; when it
 * is reached the errors of the stub are reported as before.
 */
internal class StubRepair {
    private class LeftOut(val file: String, val line: Int, val col: Int, val name: String, val reason: String)

    private class Broken(val path: String, val start: Int, val end: Int, val name: String, val reason: String)

    private val texts = HashMap<String, String>()
    private val leftOut = ArrayList<LeftOut>()
    private var pending: List<Broken> = emptyList()
    private var rounds = 0

    /** The source file of the stub [path]: its text without the declarations that were left out. */
    fun source(path: Path, onDisk: (Path) -> KtSourceFile): KtSourceFile = texts[path.toFile().path]?.let { TextSourceFile(path.toFile().path, it) } ?: onDisk(path)

    /** Takes the declarations of the binding stubs among [files] that hold an error of [errors] (by file). */
    @OptIn(DirectDeclarationsAccess::class)
    fun collect(files: List<FirFile>, errors: Map<KtSourceFile?, List<KtDiagnostic>>) {
        val found = ArrayList<Broken>()
        for ((source, list) in errors) {
            val path = source?.path ?: continue
            // the extension sources (`gokotlin.http`) come with the stubs, but they are written by hand: an error there is reported
            val file = files.firstOrNull { it.sourceFile?.path == path }?.takeIf { it.packageDirective.packageFqName.pathSegments().firstOrNull()?.asString() == "go" } ?: continue
            for (d in list) {
                val range = d.firstRange
                val decl = declarationAt(file.declarations, range.startOffset, range.endOffset) ?: continue
                val s = decl.source!!
                found += Broken(path, s.startOffset, s.endOffset, nameOf(decl), d.renderMessage().lineSequence().first())
            }
        }
        // a class that goes takes its members with it
        pending = found.filter { b -> found.none { o -> o.path == b.path && o.start <= b.start && b.end <= o.end && (o.start != b.start || o.end != b.end) } }.distinctBy { Triple(it.path, it.start, it.end) }
    }

    /** Leaves out what [collect] took last; false when there is nothing to leave out, or no round left. */
    fun apply(): Boolean {
        val broken = pending
        pending = emptyList()
        if (broken.isEmpty() || rounds == MAX_ROUNDS) return false
        rounds++
        for ((path, list) in broken.groupBy { it.path }.toSortedMap()) {
            var text = texts[path] ?: Files.readString(Path.of(path)).replace("\r\n", "\n")
            for (b in list.sortedByDescending { it.start }) {
                val gone = text.substring(b.start, b.end)
                val before = text.substring(0, b.start)
                leftOut += LeftOut(path, before.count { it == '\n' } + 1, b.start - (before.lastIndexOf('\n') + 1) + 1, b.name, b.reason)
                val rest = text.substring(b.end)
                text = before + "// gokt-bind: left out: ${b.name}: ${b.reason}" + "\n".repeat(gone.count { it == '\n' }) + (if (rest.isEmpty() || rest.startsWith("\n")) "" else "\n") + rest
            }
            texts[path] = text
        }
        return true
    }

    /** One warning per declaration that was left out, in the order of the files; the first [MAX_WARNINGS] by position, then their number. */
    fun warnings(display: (String) -> String): List<Diagnostic> {
        val sorted = leftOut.sortedWith(compareBy({ it.file }, { it.line }, { it.col }))
        val shown = sorted.take(MAX_WARNINGS).map {
            Diagnostic(Severity.WARNING, display(it.file), it.line, it.col, "gokt-bind: left out: ${it.name}: ${it.reason} (the stub generator wrote a declaration that Kotlin rejects: a gokotlin bug, please report it)", ID)
        }
        if (sorted.size <= MAX_WARNINGS) return shown
        val next = sorted[MAX_WARNINGS]
        return shown + Diagnostic(Severity.WARNING, display(next.file), next.line, next.col, "gokt-bind: left out: ${sorted.size - MAX_WARNINGS} more declarations of the binding stubs", ID)
    }

    /** The innermost declaration of a stub whose source holds [start] to [end]: a top-level one or a member of a class, not a part of either (a parameter, an accessor). */
    @OptIn(DirectDeclarationsAccess::class)
    private fun declarationAt(declarations: List<FirDeclaration>, start: Int, end: Int): FirDeclaration? {
        for (d in declarations) {
            if (d !is FirRegularClass && d !is FirNamedFunction && d !is FirProperty && d !is FirConstructor && d !is FirTypeAlias) continue
            val s = d.source ?: continue
            if (s.kind is KtFakeSourceElementKind || start < s.startOffset || end > s.endOffset) continue // an implicit constructor has the source of its class
            return (d as? FirRegularClass)?.let { declarationAt(it.declarations, start, end) } ?: d
        }
        return null
    }

    private fun nameOf(d: FirDeclaration): String = when (d) {
        is FirNamedFunction -> d.name.asString()
        is FirProperty -> d.name.asString()
        is FirRegularClass -> d.name.asString()
        is FirTypeAlias -> d.name.asString()
        is FirConstructor -> d.symbol.callableId.classId?.shortClassName?.asString() ?: "constructor"
        else -> "declaration"
    }

    companion object {
        const val ID = "STUB_LEFT_OUT"
        private const val MAX_ROUNDS = 8
        private const val MAX_WARNINGS = 10
    }
}
