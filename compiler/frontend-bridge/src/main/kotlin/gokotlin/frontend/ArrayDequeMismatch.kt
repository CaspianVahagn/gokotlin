package gokotlin.frontend

import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeKotlinType

/**
 * P-499 (ADR-0060): an `ArrayDeque` is a ring buffer and no `List`. Where one is given to a `List` or a `Collection`, the mismatch names the copy.
 */
internal object ArrayDequeMismatch {
    private val LISTS = setOf("List", "MutableList", "Collection", "MutableCollection")

    fun render(d: KtDiagnostic): String? {
        if (!d.factoryName.endsWith("TYPE_MISMATCH")) return null
        val types = when (d) {
            is KtDiagnosticWithParameters2<*, *> -> listOf(d.a, d.b)
            is KtDiagnosticWithParameters3<*, *, *> -> listOf(d.a, d.b, d.c)
            else -> return null
        }.filterIsInstance<ConeKotlinType>().mapNotNull { (it as? ConeClassLikeType)?.lookupTag?.classId }.filter { it.packageFqName.asString() == "kotlin.collections" }
            .map { it.shortClassName.asString() }
        if ("ArrayDeque" !in types || types.none { it in LISTS }) return null
        return d.renderMessage() + " (an ArrayDeque is no List here: copy it with `toList()` or `toMutableList()`)"
    }
}
