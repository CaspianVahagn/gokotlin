package gokotlin.frontend

import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters1
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirDiagnosticRenderers
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeTypeParameterType
import org.jetbrains.kotlin.fir.types.type
import org.jetbrains.kotlin.name.ClassIdBasedLocality

/**
 * P-162 (GK-021, GK-030): the ambiguity errors name where each candidate comes from. Kotlin renders a candidate without its package, so two star imports that
 * declare the same name (`import go.fmt.*` and `import go.log.*`, both with `println(vararg ...)`) list two lines that do not say which import is which, and for
 * identical signatures two identical lines. Each candidate line gets its fully qualified name (`fun println(vararg a: Any?): Int  (go.fmt.println)`), and when the
 * candidates are top-level declarations of different packages the message ends with the imports that choose one (an import by name wins over a star import).
 *
 * Only the message changes, the diagnostic id stays (`OVERLOAD_RESOLUTION_AMBIGUITY`). Conservative: when the message does not end with the candidate list
 * as Kotlin renders it (another Kotlin version, another template), the message is Kotlin's.
 */
@OptIn(ClassIdBasedLocality::class) // a local declaration only loses its qualification; a candidate of another package is never local
internal object AmbiguityMessages {
    /** The ambiguity errors whose candidates are a `Collection<FirBasedSymbol<*>>` parameter rendered as the last part of the message, one candidate per line. */
    private val FACTORIES = setOf(
        FirErrors.OVERLOAD_RESOLUTION_AMBIGUITY.name, FirErrors.ASSIGN_OPERATOR_AMBIGUITY.name, FirErrors.ITERATOR_AMBIGUITY.name,
        FirErrors.HAS_NEXT_FUNCTION_AMBIGUITY.name, FirErrors.NEXT_AMBIGUITY.name, FirErrors.COMPONENT_FUNCTION_AMBIGUITY.name,
        FirErrors.DELEGATE_SPECIAL_FUNCTION_AMBIGUITY.name,
    )

    /** The message of [d] with qualified candidates, or null when [d] is not an ambiguity error this handles (the caller keeps Kotlin's message). */
    fun render(d: KtDiagnostic): String? {
        if (d.factoryName !in FACTORIES) return null
        val symbols = candidates(d) ?: return null
        val message = d.renderMessage()
        return runCatching { qualify(message, symbols) }.getOrNull()
    }

    private fun qualify(message: String, symbols: List<FirBasedSymbol<*>>): String? {
        val lines = symbols.map { FirDiagnosticRenderers.SYMBOL.render(it) }
        val list = lines.joinToString("\n", prefix = "\n")
        if (!message.endsWith(list)) return null
        val names = symbols.map(::qualifiedName)
        val qualified = lines.zip(names).joinToString("\n", prefix = "\n") { (line, fq) -> if (fq == null) line else "$line  ($fq)" }
        return message.removeSuffix(list) + qualified + importHint(symbols, names) + selectorHint(symbols)
    }

    /**
     * P-871: `xs.sortedBy { TODO() }`. The stdlib of gokt has an overload for a `Double` and one for a `Float` selector next to that for a `K : Comparable<K>`, the only one in Kotlin, and a
     * lambda without a result chooses none of them. Type arguments do, as only the last one has a type parameter for the result of the lambda. Empty for any other set of candidates.
     */
    private fun selectorHint(symbols: List<FirBasedSymbol<*>>): String {
        val functions = symbols.map { s -> (s as? FirNamedFunctionSymbol)?.takeIf { it.callableId.packageName.asString().startsWith("kotlin.") } ?: return "" }
        fun result(f: FirNamedFunctionSymbol): ConeKotlinType? = f.valueParameterSymbols.lastOrNull()?.resolvedReturnType?.takeIf { it.typeArguments.size > 1 }?.typeArguments?.last()?.type
        val generic = functions.filter { result(it) is ConeTypeParameterType }
        if (generic.isEmpty() || generic.size == functions.size) return ""
        val f = generic.first()
        val own = (result(f) as ConeTypeParameterType).lookupTag.name
        val arguments = f.typeParameterSymbols.map { if (it.name == own) "Int" else it.name.asString() }
        if (functions.any { it !in generic && it.typeParameterSymbols.size == arguments.size }) return ""
        return "\nThe lambda has no result type that chooses one of them. Write the type arguments, `${f.name.asString()}<${arguments.joinToString()}> { .. }` with the types of this call."
    }

    /**
     * `\nImport the one you mean by name: `import go.fmt.println` or `import go.log.println`.` when every candidate is a top-level declaration (or a class, for a
     * constructor) and they come from at least two different declarations; empty otherwise (overloads of one package: an import by name brings all of them).
     */
    private fun importHint(symbols: List<FirBasedSymbol<*>>, names: List<String?>): String {
        val imports = symbols.zip(names).map { (s, fq) -> fq?.takeIf { importable(s) } ?: return "" }.distinct()
        if (imports.size < 2) return ""
        return "\nImport the one you mean by name: " + imports.joinToString(" or ") { "`import $it`" } + "."
    }

    /** A top-level function or property (`go.context.background`), or the constructor of a class that is not local (imported by the class name). */
    private fun importable(s: FirBasedSymbol<*>): Boolean = when (s) {
        is FirConstructorSymbol -> !s.callableId.isLocal
        is FirCallableSymbol<*> -> s.callableId?.let { it.classId == null && !it.isLocal } == true
        else -> false
    }

    /** `go.context.background`, `go.sync.Mutex` for a constructor, `pkg.Class.member` for a member; null for a local declaration or a symbol that is not a callable. */
    private fun qualifiedName(s: FirBasedSymbol<*>): String? {
        val id = (s as? FirCallableSymbol<*>)?.callableId?.takeIf { !it.isLocal } ?: return null
        return if (s is FirConstructorSymbol) id.classId?.asSingleFqName()?.asString() else id.asSingleFqName().asString()
    }

    /** The candidate parameter of [d]: the first parameter that is a non-empty collection of symbols only. */
    private fun candidates(d: KtDiagnostic): List<FirBasedSymbol<*>>? {
        val params: List<Any?> = when (d) {
            is KtDiagnosticWithParameters1<*> -> listOf(d.a)
            is KtDiagnosticWithParameters2<*, *> -> listOf(d.a, d.b)
            is KtDiagnosticWithParameters3<*, *, *> -> listOf(d.a, d.b, d.c)
            else -> return null
        }
        for (p in params) {
            if (p is Collection<*> && p.isNotEmpty() && p.all { it is FirBasedSymbol<*> }) return p.map { it as FirBasedSymbol<*> }
        }
        return null
    }
}
