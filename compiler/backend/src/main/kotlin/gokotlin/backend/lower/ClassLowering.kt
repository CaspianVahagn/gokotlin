package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetFieldImpl
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.parentAsClass

/**
 * S3-01: the constructor of a class runs the property initialisers and `init` blocks in declaration order (spec 04-type-system.md#final-class-s3-01).
 * fir2ir keeps them apart from the constructors (`IrField.initializer`, `IrAnonymousInitializer`) and marks the place with an
 * `IrInstanceInitializerCall` in every constructor that does not delegate to another one of the same class. This pass is the part of
 * Kotlin's `InitializersLowering` that matters here (the real one needs a JVM/Wasm backend context): that call is replaced by the
 * initialisers in order, a property initialiser becoming `this.field = value`, an `init` block its statements; then the
 * initialisers leave the class. Several constructors that all run the initialisers (a class without a primary constructor) each get a
 * copy. The delegation to `Any()` carries no information in Go and goes.
 *
 * Runs right after the inliner: the passes after it only look at function and constructor bodies, so what was an `init` block or a
 * field initialiser must be a constructor statement by then. IrToGo prints a constructor as `func NewX(...) *X` (see `ClassCodegen`).
 */
class ClassLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val anyClass = ctx.irBuiltIns.anyClass
        for (file in module.files) for (d in file.declarations) if (d is IrClass) lowerClass(d, ctx, anyClass)
        for (file in module.files) file.transformChildrenVoid(ReceiverTemps)
    }

    /**
     * `p.y++` and `p.y += 2` evaluate their receiver once: fir2ir writes `{ val <receiver> = p; ... <receiver>.y ... }`. When the receiver is a
     * plain read of a value that cannot change (`val`, parameter, `this`) the temporary is the value itself, and `p.y++` stays `p.Y++`.
     */
    private object ReceiverTemps : IrElementTransformerVoid() {
        override fun visitBlock(expression: IrBlock): IrExpression {
            expression.transformChildrenVoid(this)
            val tmp = expression.statements.firstOrNull() as? IrVariable ?: return expression
            val init = tmp.initializer as? IrGetValue ?: return expression
            if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || tmp.name.asString() != "<receiver>") return expression
            val source = init.symbol.owner
            if (source is IrVariable && source.isVar && source.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return expression
            expression.statements.removeAt(0)
            expression.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression =
                    if (expression.symbol == tmp.symbol) IrGetValueImpl(expression.startOffset, expression.endOffset, init.type, init.symbol, null) else expression
            })
            return expression
        }
    }

    private sealed interface Item {
        class FieldInit(val property: IrProperty, val field: IrField, val value: IrExpression) : Item
        class Init(val block: IrAnonymousInitializer) : Item
    }

    private fun lowerClass(c: IrClass, ctx: GoktContext, anyClass: org.jetbrains.kotlin.ir.symbols.IrClassSymbol) {
        // a companion object's initialisers are package variables (S3-03), not statements of a constructor nobody calls
        if (c.isCompanion) return
        c.declarations.filterIsInstance<IrClass>().forEach { lowerClass(it, ctx, anyClass) }
        val items = ArrayList<Item>()
        for (d in c.declarations) when (d) {
            is IrProperty -> {
                val f = d.backingField
                val init = f?.initializer?.expression
                if (f != null && init != null && !f.isStatic && !d.isFakeOverride) items += Item.FieldInit(d, f, init)
            }
            is IrAnonymousInitializer -> if (!d.isStatic) items += Item.Init(d)
            else -> {}
        }
        for (ctor in c.declarations.filterIsInstance<IrConstructor>()) {
            val body = ctor.body as? IrBlockBody ?: continue
            val out = ArrayList<IrStatement>()
            for (s in body.statements) when {
                s is IrDelegatingConstructorCall && s.symbol.owner.parentAsClass.symbol == anyClass -> {}
                s is IrEnumConstructorCall && s.symbol.owner.parentAsClass.kotlinFqName.asString() == "kotlin.Enum" -> {} // the entry's name and ordinal are its Go value
                s is IrInstanceInitializerCall -> for (item in items) out += expand(item, c, ctor, ctx)
                else -> out += s
            }
            body.statements.clear()
            body.statements.addAll(out)
        }
        for (item in items) if (item is Item.FieldInit) item.field.initializer = null
        c.declarations.removeAll { it is IrAnonymousInitializer }
    }

    private fun expand(item: Item, c: IrClass, ctor: IrConstructor, ctx: GoktContext): List<IrStatement> = when (item) {
        is Item.FieldInit -> {
            val self = c.thisReceiver!!
            val at = item.property
            val receiver = IrGetValueImpl(at.startOffset, at.endOffset, self.type, self.symbol, null)
            val value = item.value.deepCopyWithSymbols(ctor)
            listOf(IrSetFieldImpl(at.startOffset, at.endOffset, item.field.symbol, receiver, value, ctx.irBuiltIns.unitType, null, null))
        }
        // one copy of the whole block: a local declared by one statement is read by the next
        is Item.Init -> item.block.body.deepCopyWithSymbols(ctor).statements.toList()
    }
}
