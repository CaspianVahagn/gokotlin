package gokotlin.frontend

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.references.toResolvedPropertySymbol
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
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
 *
 * P-809: unique among the files that the file with the read can see. `layer` is 0 for the main sources, 1 for the test fixtures, 2 for the tests: a constant of a test does not make the main
 * code print the value of its own. A read that names a constant of a later layer is an error, which is found in [readsAcrossFiles] (P-827).
 */
internal object ConstReferences {
    private val TYPES = setOf("kotlin.String", "kotlin.Int", "kotlin.Long", "kotlin.Boolean", "kotlin.Double", "kotlin.Float")

    /** Never fails the build: whatever goes wrong (an unreadable source, a compiler without the `wasInlined` marker) leaves the constants folded, which is correct Go. */
    fun run(files: List<IrFile>, layer: (String) -> Int) {
        try { rewrite(files, layer) } catch (e: Exception) { /* folded */ } catch (e: LinkageError) { /* the marker is gone in this Kotlin version: folded */ }
    }

    /**
     * The reads in [files] of a constant that another file of the program declares, as they are written: at the top level or in an object, also where the value is part of a constant or an
     * annotation. The IR has only the value left. Read from the FIR, before fir2ir; in the order of the files and the text.
     */
    fun readsAcrossFiles(files: List<FirFile>): List<ConstRead> {
        val out = LinkedHashSet<ConstRead>()
        if (files.size > 1) for (f in files) {
            val path = f.sourceFile?.path ?: continue
            f.accept(object : FirVisitorVoid() {
                override fun visitElement(element: FirElement) {
                    val callee = (element as? FirPropertyAccessExpression)?.calleeReference
                    val p = callee?.toResolvedPropertySymbol()
                    if (p != null && p.isConst) {
                        val home = f.moduleData.session.firProvider.getFirCallableContainerFile(p)?.sourceFile?.path
                        val at = callee.source?.startOffset
                        if (home != null && home != path && at != null) out += ConstRead(path, at, home, (p.callableId?.className?.pathSegments().orEmpty() + p.name).map { it.asString() }.filter { it != "Companion" }.joinToString("."))
                    }
                    element.acceptChildren(this)
                }
            })
        }
        return out.toList()
    }

    private fun rewrite(files: List<IrFile>, layer: (String) -> Int) {
        val consts = HashMap<String, MutableList<Pair<IrProperty, Int>>>()
        for (f in files) for (d in f.declarations) {
            if (d is IrProperty && d.isConst && d.getter != null && d.backingField?.type?.classFqName?.asString() in TYPES && d.backingField?.initializer?.expression is IrConst)
                consts.getOrPut(d.name.asString()) { ArrayList() } += d to layer(f.fileEntry.name)
        }
        if (consts.isEmpty()) return
        for (f in files) {
            val text = runCatching { File(f.fileEntry.name).readText() }.getOrNull() ?: continue
            val t = Rewriter(text, layer(f.fileEntry.name), consts)
            for (d in f.declarations) if (!(d is IrProperty && d.isConst)) d.transformChildrenVoid(t)
        }
    }

    private class Rewriter(val text: String, val layer: Int, val consts: Map<String, List<Pair<IrProperty, Int>>>) : IrElementTransformerVoid() {
        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression =
            if (expression.type.classOrNull?.owner?.isAnnotationClass == true) expression else super.visitConstructorCall(expression)

        override fun visitConst(expression: IrConst): IrExpression {
            if (expression.wasInlined != true || expression.startOffset < 0 || expression.endOffset > text.length || expression.startOffset >= expression.endOffset) return expression
            // P-645 (GG-010): the text is only a key of the constants' names (Kotlin names have all letters: `π`; or are in backticks), never parsed
            val name = text.substring(expression.startOffset, expression.endOffset).trim().removeSurrounding("`")
            val p = consts[name]?.singleOrNull { it.second <= layer }?.first ?: return expression
            val same = (p.backingField?.initializer?.expression as? IrConst)?.let { it.value == expression.value && it.type.classFqName == expression.type.classFqName } == true
            if (!same) return expression
            return IrCallImpl(expression.startOffset, expression.endOffset, expression.type, p.getter!!.symbol, 0, IrStatementOrigin.GET_PROPERTY, null)
        }
    }
}
