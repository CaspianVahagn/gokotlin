package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFieldAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-387 (Q888): a `private` property of an open class read or written through another instance (`fun sum(other: Counter) = other.n + n`).
 *
 * An open class is a Go interface and a struct (ADR-0002); a private property has no accessor method ([GoNameRules.hasAccessorMethods]), it is the field of the
 * struct, and `other` is a value of the interface, which has no field. The interface of such a class gets the unexported method `counterBase() *CounterBase`
 * ([GoNaming.baseAccessor]) that the struct implements with `return c`, and the use is `other.counterBase().n`: a field of the struct, so a read, an assignment,
 * a compound assignment and an element of a fixed-size table (P-380) are Go's own. A subclass embeds the struct, so it has the method through the embedding,
 * also in another Go package (the method of an unexported name is promoted from the embedded struct of its package, as the marker `isCounter()` is).
 *
 * Only the classes whose private property the program reaches through another instance get the method ([scan]); `this` (also captured by a lambda or an
 * anonymous object of the class) is the struct pointer of the class's own level and keeps the field (`c.n`).
 */
object BaseReads {
    /**
     * True when the field of [property] at a use with the receiver [receiver] is reached through the base accessor: [property] is a private property of an open
     * class stored in its field, and [receiver] is not `this` of that class. Kotlin lets a private member through a value typed as the class itself or a type
     * parameter bounded by it (not through a subclass type: "invisible (private in a supertype)"); both are values that have the class's method set.
     */
    fun viaBase(property: IrProperty, receiver: IrExpression?): Boolean {
        val own = property.parent as? IrClass ?: return false
        if (receiver == null || !TypeMapper.isOpenClass(own) || property.visibility != DescriptorVisibilities.PRIVATE) return false
        if (property.backingField == null || GoNameRules.hasAccessorMethods(property)) return false
        return thisClassOf(receiver) !== own
    }

    /** A final property of an open class with default accessors, read or written in the class itself ([inside] is the class whose `this` is the receiver): the field, as in a final class. */
    fun isOwnField(property: IrProperty, inside: IrClass?): Boolean {
        val own = property.parent as? IrClass ?: return false
        return TypeMapper.isOpenClass(own) && inside === own && property.modality == Modality.FINAL && !property.isFakeOverride &&
            property.backingField != null && !property.isLateinit && property.getter?.overriddenSymbols.isNullOrEmpty() && property.setter?.overriddenSymbols.isNullOrEmpty() &&
            listOfNotNull(property.getter, property.setter).all { it.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }
    }

    /** The class whose `this` [e] reads (the dispatch receiver of a member, or the receiver of the class itself in its initialisers), else null. */
    fun thisClassOf(e: IrExpression): IrClass? {
        val p = (e as? IrGetValue)?.symbol?.owner as? IrValueParameter ?: return null
        if (p.kind != IrParameterKind.DispatchReceiver) return null
        val owner = p.parent
        return owner as? IrClass ?: ((owner as? IrFunction)?.parent as? IrClass)
    }

    /** The open classes whose private property the program reaches through another instance ([viaBase]), in the order they are met. */
    fun scan(files: List<IrFile>): Set<IrClass> {
        val found = LinkedHashSet<IrClass>()
        fun use(property: IrProperty?, receiver: IrExpression?) {
            if (property != null && viaBase(property, receiver)) found += property.parent as IrClass
        }
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                if (callee.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) use(callee.correspondingPropertySymbol?.owner, expression.arguments.getOrNull(0))
                super.visitCall(expression)
            }
            override fun visitFieldAccess(expression: IrFieldAccessExpression) {
                use(expression.symbol.owner.correspondingPropertySymbol?.owner, expression.receiver)
                super.visitFieldAccess(expression)
            }
        }, null)
        return found
    }
}
