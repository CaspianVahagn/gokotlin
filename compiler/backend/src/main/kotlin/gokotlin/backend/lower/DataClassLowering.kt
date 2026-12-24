package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.NullableHash
import gokotlin.backend.codegen.isGeneratedMember
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrGetFieldImpl
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * S3-02: the members that fir2ir generates for a `data class` (`equals`, `hashCode`, `toString`, `copy`, `componentN`, origin
 * GENERATED_DATA_CLASS_MEMBER) are ordinary functions of the class, and [gokotlin.backend.codegen.ClassCodegen] emits them through the method
 * path like the user's own members. The same holds for the `equals`, `hashCode` and `toString` of a value class (S3-14, origin
 * GENERATED_INLINE_CLASS_MEMBER; P-347: GENERATED_FULL_VALUE_CLASS_MEMBER, every value class with Kotlin's `FullValueClasses` on) and for the forwarders of an interface delegation (S3-16, origin DELEGATED_MEMBER). This pass makes the three
 * adjustments the backend needs:
 * - the members and every element of their bodies get the position of the class (fir2ir leaves them without offsets; each Go line of
 *   them maps to the Kotlin line of the class, DoD 4);
 * - `componentN()` is a read of the field it returns (`p.X`), at every call site, and the `componentN` members are dropped, so the Go
 *   output has no method that nothing calls (the destructuring `val (a, b) = p` reads the fields directly);
 * - P-472: `if (this.x == null) 0 else this.x.hashCode()` in the generated `hashCode` is `this.x.hashCode()` where the Go of that call answers 0 for null itself
 *   ([gokotlin.backend.codegen.NullableHash]): one Go expression (`rt.HashPtr(p.X, rt.HashInt)`), no temporary and no `if`;
 * - nothing else changes: the bodies of equals / hashCode / toString / copy are the Kotlin ones (`hashCode` of a primitive is an rt helper,
 *   `===` with `Any?` is the Go comparison, both in the codegen).
 *
 * Runs after the inliner and [ClassLowering], before the expression pass: the calls it replaces may be in inlined bodies.
 */
class DataClassLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) for (d in file.declarations) if (d is IrClass) dropComponents(d)
        for (file in module.files) for (d in file.declarations) if (d is IrClass) dropObjectIdentity(d)
        for (file in module.files) {
            for (d in file.declarations) if (d is IrClass) place(d)
            file.transformChildrenVoid(Components())
        }
    }

    /**
     * The members that fir2ir generated for a data class (`componentN` ones included) or a value class (S3-14: equals, hashCode, toString), and the
     * forwarders of an interface delegation (S3-16, origin DELEGATED_MEMBER, in any class).
     */
    private fun generated(c: IrClass): List<IrSimpleFunction> =
        c.declarations.filterIsInstance<IrSimpleFunction>().filter { f ->
            f.origin == IrDeclarationOrigin.DELEGATED_MEMBER ||
                ((c.isData || c.isValue) && (f.origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER || f.origin == IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER ||
                    f.origin == IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER))
        }

    /** The `N` of `componentN`, or null for any other function. */
    private fun componentIndex(f: IrSimpleFunction): Int? =
        if (f.origin != IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER) null
        else Regex("component([1-9][0-9]*)").matchEntire(f.name.asString())?.groupValues?.get(1)?.toInt()

    /** The backing field that the generated `componentN` returns: its body is `return this.field`. */
    private fun componentField(f: IrSimpleFunction): org.jetbrains.kotlin.ir.declarations.IrField? {
        val ret = (f.body as? IrBlockBody)?.statements?.singleOrNull() as? IrReturn ?: return null
        return (ret.value as? IrGetField)?.symbol?.owner
    }

    /**
     * A `data object` is one instance: the generated `equals` (a type test that is always the identity) is dropped and the object keeps the
     * identity one of any object; the generated `hashCode` (a constant) and `toString` (its name) stay (P-16).
     */
    private fun dropObjectIdentity(c: IrClass) {
        if (c.isData && c.kind == org.jetbrains.kotlin.descriptors.ClassKind.OBJECT)
            c.declarations.removeAll { it is IrSimpleFunction && it.origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER && it.name.asString() == "equals" }
        for (d in c.declarations) if (d is IrClass) dropObjectIdentity(d)
    }

    private fun dropComponents(c: IrClass) {
        c.declarations.removeAll { it is IrSimpleFunction && componentIndex(it) != null }
        for (d in c.declarations) if (d is IrClass) dropComponents(d)
    }

    /** Gives every element of the generated members that has no position the position of the class. */
    private fun place(c: IrClass) {
        for (f in generated(c)) {
            f.acceptChildrenVoidSelf(c.startOffset, c.endOffset)
            if (isGeneratedMember(f, "hashCode")) f.transformChildrenVoid(NullTests)
        }
        for (d in c.declarations) if (d is IrClass) place(d)
    }

    private fun IrElement.acceptChildrenVoidSelf(start: Int, end: Int) {
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element.startOffset < 0) element.startOffset = start
                if (element.endOffset < 0) element.endOffset = end
                element.acceptChildrenVoid(this)
            }
        }
        visitor.visitElement(this)
    }

    /** P-472: the null test of a property in a generated `hashCode`: the two reads of the test and of the call are the same field of `this`, which nothing writes in between. */
    private object NullTests : IrElementTransformerVoid() {
        override fun visitWhen(expression: IrWhen): IrExpression {
            expression.transformChildrenVoid(this)
            val (isNull, hash) = expression.branches.takeIf { it.size == 2 } ?: return expression
            if ((isNull.result as? IrConst)?.value != 0 || (hash.condition as? IrConst)?.value != true) return expression
            val test = isNull.condition as? IrCall ?: return expression
            if (test.symbol.owner.name.asString() != "EQEQ" || test.arguments.size != 2 || (test.arguments[1] as? IrConst)?.let { it.value == null } != true) return expression
            val tested = test.arguments[0] as? IrGetField ?: return expression
            val call = hash.result as? IrCall ?: return expression
            val hashed = call.arguments.singleOrNull() as? IrGetField ?: return expression
            if (hashed.symbol != tested.symbol || (hashed.receiver as? IrGetValue)?.symbol != (tested.receiver as? IrGetValue)?.symbol) return expression
            return if (NullableHash.nullSafe(tested.type)) call else expression
        }
    }

    /** `p.component1()` is `p.X`: the call's receiver read through the field of the component. */
    private inner class Components : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val f = expression.symbol.owner
            if (componentIndex(f) == null) return expression
            val field = componentField(f) ?: return expression
            val receiver = expression.arguments.getOrNull(0) ?: return expression
            return IrGetFieldImpl(expression.startOffset, expression.endOffset, field.symbol, field.type, receiver)
        }
    }
}
