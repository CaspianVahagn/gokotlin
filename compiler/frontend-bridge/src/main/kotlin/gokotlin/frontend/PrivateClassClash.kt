package gokotlin.frontend

import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters1
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters4
import org.jetbrains.kotlin.diagnostics.Severity as KSeverity
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirClassLikeDeclaration
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.FirTypeAlias
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeKotlinTypeProjection
import org.jetbrains.kotlin.fir.types.ConeReceiverInfo
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.ClassId
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-240 (GK-062): two top-level classes (or type aliases) of one name in two files of one package, at least one of them `private`. Kotlin allows a file-private class
 * per file, but the frontend knows a class by its package and name (its `ClassId`): it resolves the name in every file to one of the two, so the other file gets
 * `Cannot access 'class Dup': it is private in file`, a type mismatch against the other class's constructor or an unresolved member, and an unused pair gets a
 * `Redeclaration`. A Go package has one namespace for all its files as well, so the program cannot keep both names: the clash is reported at each declaration after
 * the first one, naming both files, and the errors that come from the frontend's mix-up are dropped ([consequences]).
 *
 * Why no `_2` rename like file-private functions: a function is resolved by its file-private visibility among overloads, a class by its `ClassId` alone; giving the
 * second class another `ClassId` means rewriting the raw FIR of the file before resolution (its declaration and every type and call that names it), which is a fight
 * with the frontend for a case that one rename in the source fixes.
 */
internal object PrivateClassClash {
    /** The declarations of one [classId] in more than one user file, in file order. */
    class Clash(val classId: ClassId, val declarations: List<Pair<FirFile, FirClassLikeDeclaration>>)

    @OptIn(DirectDeclarationsAccess::class)
    fun find(files: List<FirFile>): List<Clash> {
        val byId = LinkedHashMap<ClassId, MutableList<Pair<FirFile, FirClassLikeDeclaration>>>()
        for (f in files) for (d in f.declarations) {
            if (d !is FirClassLikeDeclaration || (d !is FirRegularClass && d !is FirTypeAlias)) continue
            byId.getOrPut(d.symbol.classId) { ArrayList() } += f to d
        }
        return byId.mapNotNull { (id, decls) ->
            val inFiles = decls.map { it.first }.distinct()
            if (inFiles.size < 2 || decls.none { it.second.status.visibility == Visibilities.Private }) null else Clash(id, decls)
        }
    }

    /** `private class Dup`, `interface Dup`, `private typealias Dup` as the message names a declaration. */
    fun describe(d: FirClassLikeDeclaration): String {
        val kind = when (d) {
            is FirTypeAlias -> "typealias"
            is FirRegularClass -> when (d.classKind) {
                ClassKind.INTERFACE -> "interface"
                ClassKind.OBJECT -> "object"
                ClassKind.ENUM_CLASS -> "enum class"
                ClassKind.ANNOTATION_CLASS -> "annotation class"
                else -> "class"
            }
            else -> "class"
        }
        return (if (d.status.visibility == Visibilities.Private) "private " else "") + "$kind ${d.symbol.classId.shortClassName.asString()}"
    }

    /**
     * The diagnostics of [file] (null: no FIR) that the clash of the classes [ids] causes: a redeclaration of one of them, an access to one that is private in another
     * file, an unresolved member on one, a type mismatch that names one, and the argument errors of a call that resolved to a constructor or member of one (the
     * arguments were checked against the other file's class).
     */
    fun consequences(file: FirFile?, diagnostics: List<KtDiagnostic>, ids: Set<ClassId>): Set<KtDiagnostic> {
        val out: MutableSet<KtDiagnostic> = Collections.newSetFromMap(IdentityHashMap())
        if (ids.isEmpty()) return out
        val calls = file?.let { f -> runCatching { callsOf(f, ids) }.getOrNull() }.orEmpty()
        for (d in diagnostics) {
            if (d.severity != KSeverity.ERROR) continue
            val params = parameters(d)
            val dropped = when (d.factory) {
                FirErrors.REDECLARATION, FirErrors.CLASSIFIER_REDECLARATION, FirErrors.NONE_APPLICABLE ->
                    (params.firstOrNull() as? Collection<*>).orEmpty().any { s -> names(s, ids) || ((s as? Pair<*, *>)?.first?.let { names(it, ids) } == true) }
                FirErrors.INVISIBLE_REFERENCE, FirErrors.INAPPLICABLE_CANDIDATE -> names(params.firstOrNull(), ids)
                FirErrors.UNRESOLVED_REFERENCE -> (params.getOrNull(2) as? ConeReceiverInfo)?.type?.let { mentions(it, ids) } == true
                FirErrors.TYPE_MISMATCH, FirErrors.ARGUMENT_TYPE_MISMATCH, FirErrors.INITIALIZER_TYPE_MISMATCH, FirErrors.RETURN_TYPE_MISMATCH, FirErrors.ASSIGNMENT_TYPE_MISMATCH ->
                    params.any { it is ConeKotlinType && mentions(it, ids) }
                else -> false
            }
            val inCall = d.factory in ARGUMENT_ERRORS && d.firstRange.let { r -> calls.any { (s, e) -> s <= r.startOffset && r.endOffset <= e } }
            if (dropped || inCall) out += d
        }
        return out
    }

    private val ARGUMENT_ERRORS = setOf(FirErrors.ARGUMENT_TYPE_MISMATCH, FirErrors.NO_VALUE_FOR_PARAMETER, FirErrors.TOO_MANY_ARGUMENTS, FirErrors.NAMED_PARAMETER_NOT_FOUND)

    /** The source ranges of the calls of [file] that resolved (also as an inapplicable candidate) to a constructor or member of one of the classes [ids]. */
    private fun callsOf(file: FirFile, ids: Set<ClassId>): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        file.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                if (element is FirFunctionCall) {
                    val symbol = (element.calleeReference as? FirResolvedNamedReference)?.resolvedSymbol
                    val src = element.source
                    if (names(symbol, ids) && src != null) out += src.startOffset to src.endOffset
                }
                element.acceptChildren(this)
            }
        })
        return out
    }

    /** True when [symbol] is one of the classes [ids] or a constructor or member of one. */
    private fun names(symbol: Any?, ids: Set<ClassId>): Boolean = when (symbol) {
        is FirClassLikeSymbol<*> -> symbol.classId in ids
        is FirCallableSymbol<*> -> symbol.callableId?.classId in ids
        else -> false
    }

    /** True when [type] is one of the classes [ids] or has one among its type arguments. */
    private fun mentions(type: ConeKotlinType, ids: Set<ClassId>): Boolean =
        (type as? ConeClassLikeType)?.lookupTag?.classId in ids || type.typeArguments.any { (it as? ConeKotlinTypeProjection)?.type?.let { t -> mentions(t, ids) } == true }

    private fun parameters(d: KtDiagnostic): List<Any?> = when (d) {
        is KtDiagnosticWithParameters1<*> -> listOf(d.a)
        is KtDiagnosticWithParameters2<*, *> -> listOf(d.a, d.b)
        is KtDiagnosticWithParameters3<*, *, *> -> listOf(d.a, d.b, d.c)
        is KtDiagnosticWithParameters4<*, *, *, *> -> listOf(d.a, d.b, d.c, d.d)
        else -> emptyList()
    }
}
