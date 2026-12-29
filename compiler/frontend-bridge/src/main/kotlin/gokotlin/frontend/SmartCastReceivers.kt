package gokotlin.frontend

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.types.canBeNull
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-514: the receiver `x` of `x.f()` where `x: T?` is known not to be null. fir2ir of 2.4 gave it an `IMPLICIT_CAST` to `T & Any` (and one to `Nothing?` where `x` is known
 * to be null); 2.5 leaves it out unless the class changes, so an extension of `Any?` or of a type parameter gets the box (`rt.HashCode(b)`) instead of the value in it
 * (`rt.HashCode(b.Value())`). The FIR still has the smart cast: it is read before fir2ir, by the end of its source range ([place]), and put back onto the IR.
 */
internal object SmartCastReceivers {
    internal enum class Known { NOT_NULL, NULL }

    class Found(private val byFile: Map<String, Map<Int, Known>>) {
        fun of(file: IrFile): Map<Int, Known>? = byFile[file.fileEntry.name]
    }

    /** The smart casts of the receivers in [files] that change only what is known of null. */
    fun read(files: List<FirFile>): Found {
        val out = HashMap<String, Map<Int, Known>>() // lookups only
        for (f in files) {
            val found = HashMap<Int, Known>()
            val session = f.moduleData.session
            f.accept(object : FirVisitorVoid() {
                override fun visitElement(element: FirElement) {
                    if (element is FirQualifiedAccessExpression) for (r in listOf(element.dispatchReceiver, element.extensionReceiver)) {
                        if (r !is FirSmartCastExpression || !r.isStable) continue
                        val end = place(r.source?.endOffset ?: continue, (r.originalExpression as? FirThisReceiverExpression)?.isImplicit == true)
                        if (r.smartcastTypeWithoutNullableNothing != null) found[end] = Known.NULL
                        else if (!r.resolvedType.canBeNull(session)) found[end] = Known.NOT_NULL
                    }
                    element.acceptChildren(this)
                }
            })
            if (found.isNotEmpty()) f.sourceFile?.path?.let { out[it] = found }
        }
        return Found(out)
    }

    /** In `v.f()` with a member `v`, `v` and its implicit `this` have the same range: both can have a smart cast. */
    private fun place(end: Int, implicitThis: Boolean): Int = end * 2 + (if (implicitThis) 1 else 0)

    fun mark(files: List<IrFile>, found: Found, builtIns: IrBuiltIns) {
        for (f in files) {
            val here = found.of(f) ?: continue
            f.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    element.acceptChildrenVoid(this)
                    if (element is IrMemberAccessExpression<*>) receivers(element, here, builtIns)
                }
            })
        }
    }

    private fun receivers(call: IrMemberAccessExpression<*>, here: Map<Int, Known>, builtIns: IrBuiltIns) {
        val parameters = (call.symbol as? IrFunctionSymbol)?.owner?.parameters ?: return
        for ((i, p) in parameters.withIndex()) {
            if (p.kind != IrParameterKind.DispatchReceiver && p.kind != IrParameterKind.ExtensionReceiver) continue
            val x: IrExpression = call.arguments.getOrNull(i) ?: continue
            val read = generateSequence(x) { (it as? IrTypeOperatorCall)?.takeIf { c -> c.operator == IrTypeOperator.IMPLICIT_CAST }?.argument }.last() // fir2ir casts where the class changes
            val type = when (here[place(x.endOffset, (read as? IrGetValue)?.origin == IrStatementOrigin.IMPLICIT_ARGUMENT)]) {
                Known.NOT_NULL -> if (x.type.isNullable()) x.type.makeNotNull() else continue
                Known.NULL -> if (x.type.isNullableNothing()) continue else builtIns.nothingNType
                else -> continue
            }
            call.arguments[i] = IrTypeOperatorCallImpl(x.startOffset, x.endOffset, type, IrTypeOperator.IMPLICIT_CAST, type, x)
        }
    }
}
