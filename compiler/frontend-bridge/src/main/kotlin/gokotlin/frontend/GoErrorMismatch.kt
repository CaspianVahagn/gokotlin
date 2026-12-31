package gokotlin.frontend

import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters4
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.processAllDeclarations
import org.jetbrains.kotlin.fir.resolve.lookupSuperTypes
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-868: a Go value that implements `error` (`syscall.Errno`) goes into a Go parameter of that type, but it is no `GoError`, the exception that a field, a lambda result, a method of
 * a Go interface or Kotlin code has. There the mismatch names the conversion; for a value whose `Error` has a pointer receiver it says why Go refuses it.
 */
internal object GoErrorMismatch {
    private val GO_ERROR = ClassId.topLevel(FqName("kotlin.GoError"))
    private val EXCEPTIONS = listOf(GO_ERROR) + listOf("kotlin.Exception", "kotlin.Throwable").map { ClassId.topLevel(FqName(it)) }
    private val VALUE = ClassId.topLevel(FqName("kotlin.GoErrorValue"))

    fun render(d: KtDiagnostic, session: FirSession?): String? {
        if (session == null || !d.factoryName.endsWith("TYPE_MISMATCH")) return null
        val types = when (d) {
            is KtDiagnosticWithParameters2<*, *> -> listOf(d.a, d.b)
            is KtDiagnosticWithParameters3<*, *, *> -> listOf(d.a, d.b, d.c)
            is KtDiagnosticWithParameters4<*, *, *, *> -> listOf(d.a, d.b, d.c, d.d)
            else -> return null
        }.filterIsInstance<ConeKotlinType>()
        if (types.size != 2) return null
        // the order of the two depends on the diagnostic
        val expected = types.firstOrNull { it.classId in EXCEPTIONS || it.classId == VALUE } ?: return null
        val actual = types.first { it !== expected } as? ConeClassLikeType ?: return null
        val symbol = actual.toRegularClassSymbol(session) ?: return null
        val implements = symbol.classId == VALUE || lookupSuperTypes(symbol, lookupInterfaces = true, deep = true, useSiteSession = session).any { it.classId == VALUE }
        val hint = when {
            implements && expected.classId != VALUE && symbol.classId != GO_ERROR -> "`x${if (actual.isMarkedNullable) "?" else ""}.asGoError()` is the exception of the Go error `x`"
            !implements && expected.classId == VALUE && errorOnPointer(symbol, session) ->
                "in Go only a `*${symbol.name}` is an error: the method Error has a pointer receiver, and Kotlin holds the value; `go.errors.new(x.error())` is an error with its text"
            else -> return null
        }
        return d.renderMessage() + " ($hint)"
    }

    /** A Go type with `Error() string` that is no `GoErrorValue`: a defined type, held as the value, whose method has a pointer receiver. */
    private fun errorOnPointer(symbol: FirRegularClassSymbol, session: FirSession): Boolean {
        if (!symbol.classId.packageFqName.startsWith(Name.identifier("go"))) return false
        var found = false
        symbol.processAllDeclarations(session) { if (it is FirNamedFunctionSymbol && it.name.asString() == "error" && it.valueParameterSymbols.isEmpty()) found = true }
        return found
    }
}
