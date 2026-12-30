package gokotlin.backend.lower

import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.codegen.captureCopies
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
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetFieldImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.createDispatchReceiverParameterWithClassParent
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.patchDeclarationParents

/** The temporaries of a read that is only a value: `p.y++` (`<receiver>`) and `val (a, b) = p` (`<destruct>`, S3-02). */
private val SOURCE_TEMPS = setOf("<receiver>", "<destruct>")

/**
 * S3-01: the constructor of a class runs the property initialisers and `init` blocks in declaration order (spec 04-type-system.md#final-class-s3-01).
 * fir2ir keeps them apart from the constructors (`IrField.initializer`, `IrAnonymousInitializer`) and marks the place with an
 * `IrInstanceInitializerCall` in every constructor that does not delegate to another one of the same class. This pass is the part of
 * Kotlin's `InitializersLowering` that matters here (the real one needs a JVM/Wasm backend context): that call is replaced by the
 * initialisers in order, a property initialiser becoming `this.field = value`, an `init` block its statements; then the
 * initialisers leave the class. Several constructors that all run the initialisers (a class without a primary constructor) each get a
 * copy, a single one gets the statements themselves. The delegation to `Any()` carries no information in Go and goes.
 *
 * P-851: the anonymous objects are classes of the file already ([LocalObjectLowering]) and read the locals that they capture, so a copy of the code around an object leaves the
 * object with a variable that is in no function. What declares a variable or a local function that an object captures is therefore never copied: with several constructors it
 * is a member function that each of them calls ([shared]). An enum has no such function, its constructors are evaluated for each entry (`ClassCodegen`); there an object gets
 * the values as arguments ([CapturedValues]), which are copied with the call, and a `var` or local function that it shares is found by [captureCopies].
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
        val code: IrElement

        class FieldInit(val property: IrProperty, val field: IrField, val value: IrExpression) : Item { override val code get() = value }
        class Init(val block: IrAnonymousInitializer) : Item { override val code get() = block.body }
        /** `I by b` (S3-16): the delegate field stores the expression, like a property initialiser. */
        class DelegateInit(val field: IrField, val value: IrExpression) : Item { override val code get() = value }
        /** P-851: the call of the member [function] that has the code of an initialiser. */
        class Shared(val function: IrSimpleFunction, override val code: IrElement) : Item
    }

    private fun lowerClass(c: IrClass, ctx: GoktContext, anyClass: org.jetbrains.kotlin.ir.symbols.IrClassSymbol) {
        // an enum entry body keeps its initialisers too (P-21): the class is generated with the enum
        for (e in c.declarations.filterIsInstance<IrEnumEntry>()) e.correspondingClass?.let { initBlocksToFunctions(it, ctx) }
        // a companion object's initialisers are package variables (S3-03), not statements of a constructor nobody calls; its `init` blocks are functions in place (P-21)
        if (c.isCompanion) { initBlocksToFunctions(c, ctx); return }
        c.declarations.filterIsInstance<IrClass>().forEach { lowerClass(it, ctx, anyClass) }
        if (c.kind == ClassKind.ENUM_CLASS) for (d in c.declarations) when (d) {
            is IrProperty -> d.backingField?.initializer?.transformChildrenVoid(PassedCaptures)
            is IrAnonymousInitializer -> d.body.transformChildrenVoid(PassedCaptures)
            is IrConstructor -> d.body?.transformChildrenVoid(PassedCaptures)
            is IrEnumEntry -> d.initializerExpression?.transformChildrenVoid(PassedCaptures)
            else -> {}
        }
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
        val constructors = c.declarations.filterIsInstance<IrConstructor>()
        val initialising = constructors.count { k -> (k.body as? IrBlockBody)?.statements?.any { it is IrInstanceInitializerCall } == true }
        if (initialising > 1 && c.kind != ClassKind.ENUM_CLASS) for ((i, item) in items.withIndex()) if (capturesOwn(item)) items[i] = shared(item, c, ctx)
        for (ctor in constructors) {
            val body = ctor.body as? IrBlockBody ?: continue
            val out = ArrayList<IrStatement>()
            for (s in body.statements) when {
                s is IrDelegatingConstructorCall && s.symbol.owner.parentAsClass.symbol == anyClass -> {}
                s is IrEnumConstructorCall && s.symbol.owner.parentAsClass.kotlinFqName.asString() == "kotlin.Enum" -> {} // the entry's name and ordinal are its Go value
                s is IrInstanceInitializerCall -> for (item in items) out += expand(item, c, ctor, ctx, initialising > 1)
                else -> out += s
            }
            body.statements.clear()
            body.statements.addAll(out)
        }
        for (d in c.declarations) if (d is IrProperty && !d.isFakeOverride && d.backingField?.isStatic == false) d.backingField!!.initializer = null
        for (item in items) if (item is Item.DelegateInit) item.field.initializer = null
        c.declarations.removeAll { it is IrAnonymousInitializer }
    }

    /** P-851: the objects that the constructors of an enum make get what they capture as arguments: the code of the constructor is copied for each entry, with the entry's values. */
    private object PassedCaptures : IrElementTransformerVoid() {
        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            val c = expression.symbol.owner.parentAsClass
            return if (AnonymousObjects.isAnonymous(c)) CapturedValues.pass(c, expression, CapturedValues.values(c)) else expression
        }
    }

    /** True when an anonymous object that [item] makes captures a variable or a local function that [item] declares. */
    private fun capturesOwn(item: Item): Boolean {
        val objects = AnonymousObjects.madeIn(listOf(item.code))
        if (objects.isEmpty()) return false
        val declared = HashSet<IrDeclaration>() // lookups only
        item.code.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (element is IrDeclaration) declared += element; element.acceptChildren(this, null) }
        }, null)
        return objects.any { o -> AnonymousObjects.analyze(o).captures.any { it in declared } }
    }

    /** [base], or `base2`, `base3` ..., as the name of a new member of [c]: no other member (Go: in any case of the first letter) has it. */
    private fun freeMember(c: IrClass, base: String): String {
        val taken = c.declarations.mapNotNullTo(HashSet()) { (it as? IrDeclarationWithName)?.name?.asString()?.replaceFirstChar(Char::lowercaseChar) }
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { it !in taken }
    }

    /** The private member function of [c] with the code of [item], for the constructors that all run it. */
    private fun shared(item: Item, c: IrClass, ctx: GoktContext): Item {
        val at = item.code
        val fn = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier(freeMember(c, if (item is Item.FieldInit) "init" + item.property.name.asString().replaceFirstChar { it.uppercaseChar() } else "initBlock"))
            visibility = DescriptorVisibilities.PRIVATE
            returnType = ctx.irBuiltIns.unitType
            startOffset = at.startOffset
            endOffset = at.endOffset
        }
        fn.parent = c
        val self = fn.createDispatchReceiverParameterWithClassParent()
        fn.parameters = listOf(self)
        val body = ctx.irBuiltIns.irFactory.createBlockBody(at.startOffset, at.endOffset).also { it.statements += expand(item, c, fn, ctx, copy = false) }
        val reads = object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression =
                if (expression.symbol == c.thisReceiver!!.symbol) IrGetValueImpl(expression.startOffset, expression.endOffset, expression.type, self.symbol, expression.origin) else expression
        }
        body.transformChildrenVoid(reads)
        for (o in AnonymousObjects.madeIn(listOf(body))) o.transformChildrenVoid(reads)
        fn.body = body
        c.declarations += fn
        return Item.Shared(fn, at)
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

    /** The statements of [item] in [owner], the constructor (or the function of [shared]) that runs them; [copy]: another one runs them too. */
    private fun expand(item: Item, c: IrClass, owner: IrFunction, ctx: GoktContext, copy: Boolean): List<IrStatement> {
        fun self(at: IrElement) = c.thisReceiver!!.let { IrGetValueImpl(at.startOffset, at.endOffset, it.type, it.symbol, null) }
        fun own(e: IrElement): IrElement {
            if (!copy) return e.also { it.patchDeclarationParents(owner) }
            val made = e.deepCopyWithSymbols(owner)
            if (c.kind == ClassKind.ENUM_CLASS) {
                val copies = AnonymousObjects.copiesOf(e, made)
                made.accept(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                    override fun visitConstructorCall(expression: IrConstructorCall) {
                        if (AnonymousObjects.isAnonymous(expression.symbol.owner.parentAsClass)) expression.captureCopies = copies
                        super.visitConstructorCall(expression)
                    }
                }, null)
            }
            return made
        }
        fun store(field: IrField, value: IrExpression, at: IrElement) = listOf(IrSetFieldImpl(at.startOffset, at.endOffset, field.symbol, self(at), own(value) as IrExpression, ctx.irBuiltIns.unitType, null, null))
        return when (item) {
            is Item.DelegateInit -> store(item.field, item.value, c)
            is Item.FieldInit -> store(item.field, item.value, item.property)
            // the whole block at once: a local declared by one statement is read by the next
            is Item.Init -> (own(item.block.body) as IrBlockBody).statements.toList()
            is Item.Shared -> listOf(IrCallImpl(item.code.startOffset, item.code.endOffset, ctx.irBuiltIns.unitType, item.function.symbol, 0, null, null).also { it.arguments[0] = self(item.code) })
        }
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
