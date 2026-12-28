package gokotlin.frontend

import org.jetbrains.kotlin.ir.evaluation.wasInlined
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.isAnnotationClass
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import java.io.File

/**
 * P-125 (Q482). fir2ir's `ConstInliner` replaces every read of a `const val` by the value, so `db.exec(SCHEMA)` would print the SQL text a second time
 * next to the Go `const SCHEMA`. The folded constant is marked `wasInlined` and keeps the offsets of the read: this pass looks at the source text there, and
 * when it is the plain name of a top-level `const val` of the program (a String, Int, Long, Boolean, Double or Float one; P-542) with that very value, the read is put back
 * as the property's getter call, which the backend prints as the Go constant's name. Anything else (a const in an annotation, in another const's
 * initializer, a qualified `Obj.NAME`, a name that is not unique) stays folded; the value is the same either way.
 */
internal object ConstReferences {
    private val TYPES = setOf("kotlin.String", "kotlin.Int", "kotlin.Long", "kotlin.Boolean", "kotlin.Double", "kotlin.Float")

    /** Never fails the build: whatever goes wrong (an unreadable source, a compiler without the `wasInlined` marker) leaves the constants folded, which is correct Go. */
    fun run(files: List<IrFile>) {
        try { rewrite(files) } catch (e: Exception) { /* folded */ } catch (e: LinkageError) { /* the marker is gone in this Kotlin version: folded */ }
    }

    private fun rewrite(files: List<IrFile>) {
        val consts = HashMap<String, MutableList<IrProperty>>()
        for (f in files) for (d in f.declarations) {
            if (d is IrProperty && d.isConst && d.getter != null && d.backingField?.type?.classFqName?.asString() in TYPES && d.backingField?.initializer?.expression is IrConst)
                consts.getOrPut(d.name.asString()) { ArrayList() } += d
        }
        if (consts.isEmpty()) return
        for (f in files) {
            val text = runCatching { File(f.fileEntry.name).readText() }.getOrNull() ?: continue
            val t = Rewriter(text, consts)
            for (d in f.declarations) if (!(d is IrProperty && d.isConst)) d.transformChildrenVoid(t)
        }
    }

    private class Rewriter(val text: String, val consts: Map<String, List<IrProperty>>) : IrElementTransformerVoid() {
        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression =
            if (expression.type.classOrNull?.owner?.isAnnotationClass == true) expression else super.visitConstructorCall(expression)

        override fun visitConst(expression: IrConst): IrExpression {
            if (expression.wasInlined != true || expression.startOffset < 0 || expression.endOffset > text.length || expression.startOffset >= expression.endOffset) return expression
            // P-645 (GG-010): the text is only a key of the constants' names (Kotlin names have all letters: `π`; or are in backticks), never parsed
            val name = text.substring(expression.startOffset, expression.endOffset).trim().removeSurrounding("`")
            val p = consts[name]?.singleOrNull() ?: return expression
            val same = (p.backingField?.initializer?.expression as? IrConst)?.let { it.value == expression.value && it.type.classFqName == expression.type.classFqName } == true
            if (!same) return expression
            return IrCallImpl(expression.startOffset, expression.endOffset, expression.type, p.getter!!.symbol, 0, IrStatementOrigin.GET_PROPERTY, null)
        }
    }
}
