package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.StdlibMembers
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-706: an exception class may override `message` as a `String` and `cause` as a narrower type, but the methods of `rt.Throwable` are `Message() *string` and
 * `Cause() rt.Throwable`. The getter of such an override gets the type of `Throwable`'s property, and each call of it is cast back to the declared type
 * (`*e.Message()`, `e.Cause().(*Inner)`). A default getter becomes a getter with a body (`return &e.message`), so that reads go through the method.
 */
class NarrowedThrowableLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        // the declared type of each getter that was widened; lookups only. A getter of a library is widened at its first call, as its own build widened it
        val declared = java.util.IdentityHashMap<IrSimpleFunction, IrType>()
        fun widen(f: IrSimpleFunction): IrType? {
            declared[f]?.let { return it }
            if (f.correspondingPropertySymbol?.owner?.getter !== f || !StdlibMembers.overridesThrowable(f)) return null
            // `GoError.message` is a `String` that rt and the intrinsics know
            if (inLibraryPackage(if (f.isFakeOverride) f.resolveFakeOverride() ?: f else f)) return null
            val own = f.returnType
            val cause = f.correspondingPropertySymbol?.owner?.name?.asString() == "cause"
            val root = if (cause) throwable(f) ?: return null else ctx.irBuiltIns.stringType
            // `Throwable` and `Throwable?` are one Go type
            if (own.classFqName == root.classFqName && (cause || own.isMarkedNullable())) return null
            declared[f] = own
            f.returnType = root.makeNullable()
            if (f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && f.correspondingPropertySymbol?.owner?.isLateinit != true) f.origin = IrDeclarationOrigin.DEFINED
            // `val cause: Nothing? = null`: the field is an `any` in Go, so the getter returns the constant
            if (own.classFqName?.asString() == "kotlin.Nothing") (f.body as? IrBlockBody)?.statements?.filterIsInstance<IrReturn>()?.forEach { r ->
                if (r.value is IrGetField) r.value = IrConstImpl.constNull(r.value.startOffset, r.value.endOffset, f.returnType)
            }
            return own
        }
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                declaration.acceptChildrenVoid(this)
                if (widen(declaration) != null && declaration.correspondingPropertySymbol?.owner?.isLateinit == true) {
                    val file = declaration.file
                    val at = maxOf(declaration.startOffset, 0)
                    ctx.diagnostics.report(GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(at) + 1, file.fileEntry.getColumnNumber(at) + 1,
                        "unsupported: lateinit override of message or cause with a narrower type than Throwable's (declare the type of Throwable's property)"))
                }
            }
        })
        if (ctx.diagnostics.hasErrors) return
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                val own = widen(expression.symbol.owner) ?: return expression
                val wide = expression.symbol.owner.returnType
                expression.type = wide
                // `Nothing?`: null, which the wide type holds
                if (own.classFqName?.asString() == "kotlin.Nothing") return expression
                return IrTypeOperatorCallImpl(expression.startOffset, expression.endOffset, own, IrTypeOperator.IMPLICIT_CAST, own, expression)
            }
        })
    }

    /** `kotlin.Throwable?` as the root of the chain of [f] declares it. */
    private fun throwable(f: IrSimpleFunction): IrType? =
        if ((f.parent as? IrClass)?.let { it.name.asString() == "Throwable" && it.parent.let { p -> (p as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin" } } == true) f.returnType
        else f.overriddenSymbols.firstNotNullOfOrNull { throwable(it.owner) }
}
