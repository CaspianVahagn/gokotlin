package gokotlin.frontend

import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters4
import org.jetbrains.kotlin.fir.types.ConeClassLikeType

/**
 * P-506 (ADR-0060): a `LinkedHashMap` keeps insertion order in a type of its own and is no `Map`, a `LinkedHashSet` no `Set`. Where one is given to the other, the mismatch names
 * the copy.
 */
internal object LinkedMismatch {
    private val LINKED = setOf("LinkedHashMap", "LinkedHashSet", "LinkedKeys", "LinkedValues", "LinkedEntries")
    private val COPIES = mapOf(
        "Map" to "toMap()", "MutableMap" to "toMutableMap()", "Set" to "toSet()", "MutableSet" to "toMutableSet()", "List" to "toList()", "Collection" to "toList()",
        "MutableList" to "toMutableList()", "MutableCollection" to "toMutableList()",
    )

    fun render(d: KtDiagnostic): String? {
        if (!d.factoryName.endsWith("TYPE_MISMATCH")) return null
        val types = when (d) {
            is KtDiagnosticWithParameters2<*, *> -> listOf(d.a, d.b)
            is KtDiagnosticWithParameters3<*, *, *> -> listOf(d.a, d.b, d.c)
            is KtDiagnosticWithParameters4<*, *, *, *> -> listOf(d.a, d.b, d.c, d.d) // the one of a `return`
            else -> return null
        }.filterIsInstance<ConeClassLikeType>().map { t -> t.lookupTag.classId.takeIf { it.packageFqName.asString() == "kotlin.collections" }?.relativeClassName?.asString() ?: return null }
        if (types.size != 2) return null
        val (expected, actual) = if (d.factoryName.startsWith("ARGUMENT")) types.reversed() else types
        if (actual in LINKED) COPIES[expected]?.let { copy ->
            val same = actual.removePrefix("LinkedHash") == expected.removePrefix("Mutable")
            val keep = if (same) "declare it as a $actual to keep the order, or copy it with `$copy`" else "copy it with `$copy`"
            return d.renderMessage() + " (a $actual is no $expected here, ADR-0060: $keep)"
        }
        if (expected.startsWith("LinkedHash") && actual in COPIES) return d.renderMessage() + " (a $actual is no $expected here, ADR-0060: copy it with `$expected(...)`)"
        return null
    }
}
