package gokotlin.backend.lower

import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.expressions.IrBody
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
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetFieldImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.parentAsClass

/** The temporaries of a read that is only a value: `p.y++` (`<receiver>`) and `val (a, b) = p` (`<destruct>`, S3-02). */
private val SOURCE_TEMPS = setOf("<receiver>", "<destruct>")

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
            elide(tmp, expression.statements, expression)
            return expression
        }

        /** `val (a, b) = p` as statements of a function body (S3-02): fir2ir writes the `<destruct>` temporary there, not in a block. */
        override fun visitBlockBody(body: IrBlockBody): IrBody {
            body.transformChildrenVoid(this)
            for (tmp in body.statements.filterIsInstance<IrVariable>()) elide(tmp, body.statements, body)
            return body
        }

        /** Replaces the reads of the temporary [tmp] in [container] by its initialiser and drops it, when that is a read of a value that cannot change. */
        private fun elide(tmp: IrVariable, statements: MutableList<IrStatement>, container: IrElement) {
            val init = tmp.initializer as? IrGetValue ?: return
            if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || tmp.name.asString() !in SOURCE_TEMPS) return
            val source = init.symbol.owner
            if (source is IrVariable && source.isVar && source.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return
            statements.remove(tmp)
            container.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression =
                    if (expression.symbol == tmp.symbol) IrGetValueImpl(expression.startOffset, expression.endOffset, init.type, init.symbol, null) else expression
            })
        }
    }

    private sealed interface Item {
        class FieldInit(val property: IrProperty, val field: IrField, val value: IrExpression) : Item
        class Init(val block: IrAnonymousInitializer) : Item
        /** `I by b` (S3-16): the delegate field stores the expression, like a property initialiser. */
        class DelegateInit(val field: IrField, val value: IrExpression) : Item
    }

    private fun lowerClass(c: IrClass, ctx: GoktContext, anyClass: org.jetbrains.kotlin.ir.symbols.IrClassSymbol) {
        // an enum entry body keeps its initialisers too (P-21): the class is generated with the enum
        for (e in c.declarations.filterIsInstance<IrEnumEntry>()) e.correspondingClass?.let { initBlocksToFunctions(it, ctx) }
        // a companion object's initialisers are package variables (S3-03), not statements of a constructor nobody calls; its `init` blocks are functions in place (P-21)
        if (c.isCompanion) { initBlocksToFunctions(c, ctx); return }
        c.declarations.filterIsInstance<IrClass>().forEach { lowerClass(it, ctx, anyClass) }
        val items = ArrayList<Item>()
        for (d in c.declarations) when (d) {
            is IrProperty -> {
                val f = d.backingField
                val init = f?.initializer?.expression
                if (f != null && init != null && !f.isStatic && !d.isFakeOverride) items += Item.FieldInit(d, f, init)
            }
            is IrAnonymousInitializer -> if (!d.isStatic) items += Item.Init(d)
            is IrField -> if (d.origin == IrDeclarationOrigin.DELEGATE) d.initializer?.expression?.let { items += Item.DelegateInit(d, it) }
            else -> {}
        }
        dropDefaults(c, items)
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
        for (d in c.declarations) if (d is IrProperty && !d.isFakeOverride && d.backingField?.isStatic == false) d.backingField!!.initializer = null
        for (item in items) if (item is Item.DelegateInit) item.field.initializer = null
        c.declarations.removeAll { it is IrAnonymousInitializer }
    }

    /**
     * P-703 (Q1280): Kotlin/JVM makes no code for a property initialiser that is the default value of its field (`var n = 0`): what the constructor of the superclass or an `init`
     * block before it stored there, through a member function, stays. Such an [Item.FieldInit] goes here where something ran before it; otherwise the field is in the struct literal.
     */
    private fun dropDefaults(c: IrClass, items: MutableList<Item>) {
        var ran = c.superTypes.any { t -> t.classOrNull?.owner?.let { it.kind != ClassKind.INTERFACE && (it.fileOrNull?.let(UserCode::isUser) ?: !it.kotlinFqName.asString().startsWith("kotlin.")) } == true }
        val it = items.iterator()
        for (item in it) {
            if (ran && item is Item.FieldInit && isDefault(item.field, item.value)) it.remove()
            else if (item !is Item.FieldInit || item.value !is IrConst && item.value !is IrGetValue) ran = true
        }
    }

    /**
     * The `init { }` blocks of [c], a companion object or an enum entry body, become functions of origin [GoktOrigins.INIT_BLOCK] at the same place (P-21): the
     * later passes lower function bodies, and the code generator prints the statements of each where the block was, in order with the property initialisers.
     */
    private fun initBlocksToFunctions(c: IrClass, ctx: GoktContext) {
        for ((i, d) in c.declarations.withIndex().toList()) {
            if (d !is IrAnonymousInitializer) continue
            val fn = ctx.irBuiltIns.irFactory.buildFun {
                name = Name.identifier("<init-block>")
                origin = GoktOrigins.INIT_BLOCK
                visibility = DescriptorVisibilities.PRIVATE
                returnType = ctx.irBuiltIns.unitType
                startOffset = d.startOffset
                endOffset = d.endOffset
            }
            fn.parent = c
            fn.body = d.body
            c.declarations[i] = fn
        }
    }

    private fun expand(item: Item, c: IrClass, ctor: IrConstructor, ctx: GoktContext): List<IrStatement> = when (item) {
        is Item.DelegateInit -> {
            val self = c.thisReceiver!!
            val at = item.field
            val receiver = IrGetValueImpl(c.startOffset, c.endOffset, self.type, self.symbol, null)
            listOf(IrSetFieldImpl(c.startOffset, c.endOffset, item.field.symbol, receiver, item.value.deepCopyWithSymbols(ctor), ctx.irBuiltIns.unitType, null, null))
        }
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

/** P-703: true when [value], the initialiser of [field], is a constant that is the default of the type, which the JVM does not store: `0`, `0.0` (not `-0.0`), `false`, the null of a reference. */
internal fun isDefault(field: IrField, value: IrExpression): Boolean {
    val constant = value as? IrConst ?: if (isConstRead(value)) (value as IrCall).symbol.owner.correspondingPropertySymbol?.owner?.backingField?.initializer?.expression as? IrConst else null
    if (field.type.isMarkedNullable()) return constant != null && constant.value == null
    if (constant?.value == false) return field.type.fq() == "kotlin.Boolean"
    if (field.type.fq() !in NUMBERS) return false
    return GoConstants.of(value)?.isZero == true && GoConstants.isKotlinConstant(value)
}

private val NUMBERS = setOf("Int", "Long", "Short", "Byte", "Char", "Float", "Double", "UInt", "ULong", "UShort", "UByte").map { "kotlin.$it" }.toSet()
