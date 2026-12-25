package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithSource
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.FirOperation
import org.jetbrains.kotlin.fir.expressions.FirTypeOperatorCall
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-540 (ADR-0066): `This cast can never succeed` of a cast to a Go interface (`buffer as flate.Reader`, `Point(1, 2) as fmt.Stringer`). Kotlin reasons that a final class has only the
 * interfaces it names; Go asks for the methods. For a Go class the backend knows the answer and reports a cast that Go refuses as an error that names the missing method
 * ([gokotlin.backend.codegen.GoClassCast]); a class of the program is asked at run time, as any other value. So the warning is dropped; a cast to anything else keeps it.
 */
internal object GoInterfaceCasts {
    private val GO_NAME = ClassId.topLevel(FqName("gokotlin.GoName"))

    /**
     * The warnings in [diagnostics] (by file) at such a cast in one of the resolved [files]. Asked before fir2ir, which drops the bodies of the FIR. Fail-safe: an exception drops
     * nothing.
     */
    fun neverSucceeds(files: List<FirFile>, diagnostics: Map<KtSourceFile?, List<KtDiagnostic>>): Set<KtDiagnostic> {
        val out: MutableSet<KtDiagnostic> = Collections.newSetFromMap(IdentityHashMap())
        for ((source, all) in diagnostics) {
            val warnings = all.filter { it.factory == FirErrors.CAST_NEVER_SUCCEEDS }
            val file = files.firstOrNull { it.sourceFile?.path == source?.path }?.takeIf { warnings.isNotEmpty() } ?: continue
            val casts = runCatching { Casts(file.moduleData.session).also { file.accept(it) }.ranges }.getOrDefault(emptySet())
            warnings.filterTo(out) { d -> (d as? KtDiagnosticWithSource)?.element?.let { it.startOffset to it.endOffset } in casts }
        }
        return out
    }

    private class Casts(private val session: FirSession) : FirVisitorVoid() {
        /** The source ranges of the casts to a Go interface. */
        val ranges = HashSet<Pair<Int, Int>>()

        override fun visitElement(element: FirElement) = element.acceptChildren(this)

        override fun visitTypeOperatorCall(typeOperatorCall: FirTypeOperatorCall) {
            super.visitTypeOperatorCall(typeOperatorCall)
            if (typeOperatorCall.operation != FirOperation.AS && typeOperatorCall.operation != FirOperation.SAFE_AS) return
            val target = typeOperatorCall.conversionTypeRef.coneType.toRegularClassSymbol(session) ?: return
            if (target.classKind != ClassKind.INTERFACE || !target.rawStatus.isExternal || target.resolvedAnnotationClassIds.none { it == GO_NAME }) return
            typeOperatorCall.source?.let { ranges += it.startOffset to it.endOffset }
        }
    }
}
