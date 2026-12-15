package gokotlin.backend.codegen

import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFieldAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection

/**
 * P-240 (GK-069): a local class (a class declared in a function, S3-17) that is still local (it captures something; P-317 lifts the others to the file) is reported once, at its declaration. What its uses run into after that (`unsupported: type
 * g.Denied`, `call to g.Denied.<get-v> has no Go mapping`, an `is` or a cast to it, `==` on it) is a consequence of that report and reads like another problem (a class
 * outside of the user's code). IrToGo asks [mentioned] for the local classes that the element of a diagnostic names and keeps the diagnostic only while none of them has
 * been reported (one reported later takes the earlier ones back: a function's return type is seen before the class in its body).
 *
 * A local class is known by its position and name ([Key]): the inliner copies a local class of an inlined lambda (`run { class L; L() }`), and the copy that the body
 * declares and the original that a type still names are two classes at one position.
 */
object LocalClassUses {
    data class Key(val start: Int, val end: Int, val name: String)

    fun key(c: IrClass): Key = Key(c.startOffset, c.endOffset, c.name.asString())

    /** True for a class declared in a function (also a class nested in one). */
    fun isLocal(c: IrClass): Boolean {
        if (c.visibility == DescriptorVisibilities.LOCAL) return true
        var p: IrDeclarationParent? = c.parent
        while (p != null) {
            if (p is IrFunction) return true
            p = (p as? IrDeclaration)?.parent
        }
        return false
    }

    /** The local classes that [e] names: its type, the class of the member it calls or reads, the target of a type operator; empty for a declaration of a class. */
    fun mentioned(e: IrElement): Set<Key> {
        val out = LinkedHashSet<Key>()
        fun cls(c: IrClass) {
            var k: IrDeclarationParent? = c
            while (k is IrClass) {
                if (isLocal(k)) out += key(k)
                k = k.parent
            }
        }
        fun type(t: IrType?) {
            val s = t as? IrSimpleType ?: return
            (s.classifier.takeIf { it.isBound }?.owner as? IrClass)?.let(::cls)
            for (a in s.arguments) (a as? IrTypeProjection)?.type?.let(::type)
        }
        when (e) {
            is IrClass -> {}
            is IrFunction -> { type(e.returnType); e.parameters.forEach { type(it.type) } }
            is IrValueDeclaration -> type(e.type)
            is IrField -> type(e.type)
            is IrMemberAccessExpression<*> -> {
                type(e.type)
                val callee = e.symbol.takeIf { it.isBound }?.owner as? IrDeclaration
                (callee?.parent as? IrClass)?.let(::cls)
                if (callee is IrFunction) {
                    // an operator of the IR (`EQEQ` of a safe call) names its operands' types; a member call its receiver's
                    val operator = (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir"
                    callee.parameters.forEachIndexed { i, p -> if (operator || p.kind == IrParameterKind.DispatchReceiver) type(e.arguments.getOrNull(i)?.type) }
                }
            }
            is IrTypeOperatorCall -> { type(e.typeOperand); type(e.argument.type); type(e.type) }
            is IrFieldAccessExpression -> { (e.symbol.takeIf { it.isBound }?.owner?.parent as? IrClass)?.let(::cls); type(e.type) }
            is IrClassReference -> type(e.classType)
            is IrGetObjectValue -> e.symbol.takeIf { it.isBound }?.owner?.let(::cls)
            is IrExpression -> type(e.type)
            else -> {}
        }
        return out
    }
}
