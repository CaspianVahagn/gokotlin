package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.VariantDemand
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.declarations.IrValueParameterBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSpreadElementImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.IrTypeParameterRemapper
import org.jetbrains.kotlin.ir.util.copyTypeParameters
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-826: the body of an `internal inline` function is copied to its callers, and it may use `private` declarations of its file or class, which Go does not show to another package.
 * Kotlin/JVM writes a synthetic accessor for each; so does this pass, where a caller in another Kotlin package needs one:
 *
 * ```
 * package a; private fun make(): Int = 5; internal inline fun v(f: () -> Unit) { println(make()); f() }
 * // in a, after `make`:                func MakeForInline() int { return make_() }
 * // `v { }` in package main:           fmt.Println(a.MakeForInline())
 * ```
 *
 * - The private declaration keeps its Go name: exporting it would let a struct satisfy interfaces that it does not (`private fun close()` as `Close`), and show a private property to Go's
 *   reflection (`encoding/json`). The accessor is listed as `// internal` for `gokt api-dump`, like the helper of a default argument ([DefaultArgHelpers], P-230).
 * - One accessor per declaration, made for the first use in another package and placed after its top-level declaration. Name: `<fun>ForInline`, `<Receiver>_<fun>ForInline` of an extension,
 *   `<Class>_<fun>ForInline` of a member, `new<Class>ForInline` of a constructor, the name of a property for its getter and `set<Property>` for its setter.
 * - Its parameters are those of the declaration, the receivers in front; the receiver of an `object` or companion member is not a parameter. The type parameters are those of the class and the function.
 * - A `private const val` is its value.
 * - Evaluation order: a call takes the place of a call. A read of a field becomes one too, which is why this runs before [ReturnableBlocks] and the passes behind it, which move reads, and after [DefaultArgsLowering], when
 *   no call leaves out an argument.
 * - What Kotlin refuses is not here: a `private` type (P-819) and a callable reference to a `private` declaration in such a body.
 */
class InlineAccessLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val accessors = InlineAccessors(ctx)
        for (file in module.files) if (UserCode.isUser(file)) file.transformChildrenVoid(Rewriter(file, accessors))
        // P-483 (Q584): the call may be in a file of another selection than the one that writes the callee's file
        ctx.variantDemand?.inlineAccess?.takeIf { it.isNotEmpty() }?.let { demanded ->
            for (d in VariantDemand.declarations(module.files.filter(UserCode::isUser)).toList()) {
                val functions = when (d) {
                    is IrFunction -> listOf(d)
                    is org.jetbrains.kotlin.ir.declarations.IrProperty -> listOfNotNull(d.getter, d.setter)
                    else -> emptyList()
                }
                for (f in functions) if (VariantDemand.function(f) in demanded) accessors.of(f)
            }
        }
        accessors.place()
    }

    private class Rewriter(private val file: IrFile, private val accessors: InlineAccessors) : IrElementTransformerVoid() {
        /** The call in [file] whose inlined body is walked: the nodes of the body have the offsets of the file of the function. */
        private var inlinedAt = -1

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            if (expression !is IrInlinedFunctionBlock || inlinedAt >= 0) return super.visitContainerExpression(expression)
            inlinedAt = expression.startOffset
            try { return super.visitContainerExpression(expression) } finally { inlinedAt = -1 }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            return replaced(expression)
        }

        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            return replaced(expression)
        }

        /** The read of a component of a data class ([DataClassLowering]). */
        override fun visitGetField(expression: IrGetField): IrExpression {
            expression.transformChildrenVoid(this)
            val getter = expression.symbol.owner.correspondingPropertySymbol?.owner?.getter ?: return expression
            if (!hiddenFrom(getter)) return expression
            val read = IrCallImpl.fromSymbolOwner(expression.startOffset, expression.endOffset, expression.type, getter.symbol)
            read.arguments.indices.firstOrNull()?.let { read.arguments[it] = expression.receiver }
            return replaced(read)
        }

        private fun replaced(call: IrFunctionAccessExpression): IrExpression {
            val callee = call.symbol.takeIf { it.isBound }?.owner ?: return call
            return if (hiddenFrom(callee)) accessors.call(file, if (inlinedAt >= 0) inlinedAt else call.startOffset, call, callee) else call
        }

        private fun hiddenFrom(callee: IrFunction): Boolean {
            if (!isHidden(callee)) return false
            val home = callee.fileOrNull ?: return false
            return home !== file && home.packageFqName != file.packageFqName && UserCode.isUser(home)
        }
    }

    private companion object {
        /** True when the Go name of [f] is unexported in a project of several packages ([gokotlin.backend.codegen.GoNaming]). */
        fun isHidden(f: IrFunction): Boolean {
            if (f is IrConstructor) return unexported(f.visibility) || f.visibility == DescriptorVisibilities.PROTECTED
            val property = (f as IrSimpleFunction).correspondingPropertySymbol?.owner ?: return unexported(f.visibility)
            if (unexported(property.visibility)) return true
            // `private set`: the setter of a member and a plain write of a package variable have the case of the property
            val member = (f.parent as? IrClass)?.isCompanion == false
            return !member && f.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && unexported(f.visibility)
        }

        fun unexported(v: DescriptorVisibility): Boolean = v == DescriptorVisibilities.PRIVATE || v == DescriptorVisibilities.PRIVATE_TO_THIS
    }
}

/** The accessors of [InlineAccessLowering], one per declaration. */
private class InlineAccessors(private val ctx: GoktContext) {
    private val accessors = HashMap<IrFunction, IrSimpleFunction>() // lookups only
    private val pending = ArrayList<Triple<IrFile, IrDeclaration, IrSimpleFunction>>() // creation order
    private val reported = HashSet<Triple<IrFile, Int, IrDeclaration>>() // one report for all uses in an inlined body

    /** What takes the place of [call] of [callee] in [file]; a problem is reported at the offset [at]. */
    fun call(file: IrFile, at: Int, call: IrFunctionAccessExpression, callee: IrFunction): IrExpression {
        val s = call.startOffset
        val e = call.endOffset
        val property = (callee as? IrSimpleFunction)?.correspondingPropertySymbol?.owner
        if (property?.isConst == true) (property.backingField?.initializer?.expression as? IrConst)?.let { return irConst(s, e, call.type, it.kind, it.value) }
        val owner = callee.parent as? IrClass
        val classArguments = classTypeArguments(call, callee)
        if (classArguments == null || TypeMapper.isGoValueClass(callee.returnType) && property?.getter === callee) {
            val name = "`${(property?.name ?: owner?.name.takeIf { callee is IrConstructor } ?: callee.name).asString()}`"
            val why = if (classArguments == null) "which it uses with a `${owner!!.name.asString()}<*>`" else "which holds a Go value that another package can only copy"
            if (reported.add(Triple(file, at, property ?: callee))) ctx.diagnostics.report(GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(at) + 1, file.fileEntry.getColumnNumber(at) + 1,
                "the `internal inline` function called here uses the private $name of ${home(callee)}, $why; make $name internal"))
            return call
        }
        val accessor = of(callee)
        val result = IrCallImpl(s, e, call.type, accessor.symbol, accessor.typeParameters.size, null, null)
        val own = if (callee is IrConstructor) emptyList() else call.typeArguments.toList()
        for ((k, t) in (classArguments + own).withIndex()) result.typeArguments[k] = t
        var i = 0
        for ((j, p) in callee.parameters.withIndex()) if (objectReceiver(p) == null) result.arguments[i++] = call.arguments[j]
        return result
    }

    /** The type arguments of the class of [callee]; null when the receiver of the call does not tell them. */
    private fun classTypeArguments(call: IrFunctionAccessExpression, callee: IrFunction): List<IrType?>? {
        val n = classTypeParameters(callee).size
        if (n == 0) return emptyList()
        if (callee is IrConstructor) return call.typeArguments.take(n)
        val self = call.arguments[0]?.type?.let { supertypeOf(it, callee.parent as IrClass) } as? IrSimpleType ?: return null
        return self.arguments.map { (it as? IrTypeProjection)?.type ?: return null }
    }

    fun of(callee: IrFunction): IrSimpleFunction = accessors.getOrPut(callee) { make(callee) }

    /** Puts every accessor after the top-level declaration it belongs to, in the order made. */
    fun place() {
        val last = HashMap<IrDeclaration, IrDeclaration>() // lookups only: the anchor -> the declaration the next accessor goes after
        for ((file, anchor, accessor) in pending) {
            file.declarations.add(file.declarations.indexOf(last[anchor] ?: anchor) + 1, accessor)
            last[anchor] = accessor
        }
        pending.clear()
    }

    private fun make(callee: IrFunction): IrSimpleFunction {
        ctx.inlineAccess += VariantDemand.function(callee)
        val file = callee.fileOrNull!!
        val anchor = topLevel(callee)
        val at = if (callee.startOffset >= 0) callee else anchor // a default accessor has the place of its property
        val start = at.startOffset
        val end = at.endOffset
        val accessor = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier(accessorName(callee))
            origin = GoktOrigins.INLINE_ACCESS
            visibility = DescriptorVisibilities.PUBLIC
            modality = Modality.FINAL
            returnType = callee.returnType
            isSuspend = (callee as? IrSimpleFunction)?.isSuspend == true
            startOffset = start
            endOffset = end
        }
        accessor.parent = file
        val classTps = classTypeParameters(callee)
        val tps = classTps + callee.typeParameters
        val copied = accessor.copyTypeParameters(tps, GoktOrigins.INLINE_ACCESS)

        val taken = HashSet<String>()
        for (p in callee.parameters) if (p.kind == IrParameterKind.Regular) taken += p.name.asString()
        val arguments = callee.parameters.map<IrValueParameter, IrExpression> { p ->
            objectReceiver(p)?.let { return@map IrGetObjectValueImpl(start, end, it.defaultType, it.symbol) }
            val builder = IrValueParameterBuilder().also {
                it.name = if (p.kind != IrParameterKind.Regular) Name.identifier(receiverName(p, taken)) else if (p.name.isSpecial) Name.identifier("value") else p.name
                it.type = p.type
                it.kind = IrParameterKind.Regular
                it.varargElementType = p.varargElementType
                it.startOffset = start
                it.endOffset = end
                it.origin = IrDeclarationOrigin.DEFINED
            }
            val copy = ctx.irBuiltIns.irFactory.buildValueParameter(builder, accessor).also { accessor.parameters += it }
            val read = IrGetValueImpl(start, end, copy.type, copy.symbol, null)
            p.varargElementType?.let { IrVarargImpl(start, end, p.type, it, listOf(IrSpreadElementImpl(start, end, read))) } ?: read
        }
        val call: IrFunctionAccessExpression = when (callee) {
            is IrConstructor -> IrConstructorCallImpl.fromSymbolOwner(start, end, callee.returnType, callee.symbol)
            is IrSimpleFunction -> IrCallImpl(start, end, callee.returnType, callee.symbol, callee.typeParameters.size, null, null)
        }
        for ((k, tp) in (if (callee is IrConstructor) tps else callee.typeParameters).withIndex()) call.typeArguments[k] = tp.defaultType
        for ((i, a) in arguments.withIndex()) call.arguments[i] = a
        val body = ctx.irBuiltIns.irFactory.createBlockBody(start, end)
        body.statements += if (callee.returnType.isUnit() || callee.returnType.isNothing()) call else IrReturnImpl(start, end, ctx.irBuiltIns.nothingType, accessor.symbol, call)
        accessor.body = body
        if (tps.isNotEmpty()) accessor.remapTypes(IrTypeParameterRemapper(tps.zip(copied).toMap()))
        pending += Triple(file, anchor, accessor)
        return accessor
    }

    /** `makeForInline`, `String_twiceForInline` (extension), `Counter_stepForInline`, `Counter_setNForInline` (members), `newCounterForInline` (constructor); exported by its visibility. */
    private fun accessorName(callee: IrFunction): String {
        val owner = callee.parent as? IrClass
        if (callee is IrConstructor) return "new" + className(owner!!) + SUFFIX
        val property = (callee as IrSimpleFunction).correspondingPropertySymbol?.owner
        val own = property?.name?.asString()?.let { if (property.setter === callee) "set" + it.replaceFirstChar { c -> c.uppercaseChar() } else it } ?: callee.name.asString()
        val receiver = owner ?: callee.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classOrNull?.owner
        return (if (receiver != null) className(receiver) + "_" else "") + own + SUFFIX
    }

    /** `Counter`, or the package of a top-level declaration, for a message. */
    private fun home(callee: IrFunction): String =
        (callee.parent as? IrClass)?.let { c -> "`${(if (c.isCompanion) c.parent as? IrClass ?: c else c).name.asString()}`" } ?: "package `${callee.fileOrNull!!.packageFqName.asString()}`"

    private companion object {
        const val SUFFIX = "ForInline"
    }
}
