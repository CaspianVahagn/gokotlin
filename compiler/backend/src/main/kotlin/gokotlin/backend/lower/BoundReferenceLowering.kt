package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.GoImplements
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSpreadElementImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.util.typeSubstitutionMap
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import java.util.IdentityHashMap

/**
 * P-644 (GG-002), P-661: the callable references that have no Go function or method value, as the lambda that Kotlin's reference stands for:
 * - `v::x` of a property with a getter is `{ v.x }`;
 * - `v::show` that is adapted (defaults left out, a `vararg`, the result dropped), which arrives as `{ fun adapter(receiver, p0) = receiver.show(p0); v::adapter }`, is `{ p0 -> v.show(p0) }`,
 *   and `::U` of a constructor or function with defaults `{ p0 -> U(p0) }`.
 *
 * - any other function that is no Go function or method value of the program ([hasGoValue]): `v::scaled` of an extension is `{ p0 -> v.scaled(p0) }`, `::V` is `{ p0 -> V(p0) }`,
 *   `::println` is `{ p0 -> println(p0) }`, a member with type parameters, a function of the standard library or of a Go package, a member that a class of the program only
 *   inherits from the library: `Level.MID::compareTo` is `{ p0 -> Level.MID.compareTo(p0) }` (P-865);
 * - `::limit` of a top-level property is `{ limit }`.
 *
 * `V::of` of a companion object loses its receiver: the function of a companion is a Go function of the package.
 *
 * Kotlin evaluates the receiver once, where the reference is: a receiver that a later read could find changed, or that runs code, is held in a temporary in front of the lambda
 * (`run { val t = make(); { t.show() } }`). The lambda keeps the origin `ADAPTED_FUNCTION_REFERENCE`: Kotlin finds two such references equal, two Go funcs never are, so
 * a comparison is reported as for any reference that is made at its use (P-461). A plain bound function reference is the Go method value (`v.Dot`), and an unbound property
 * reference has [PropertyReferenceLowering]. `::x.isInitialized` needs the reference itself.
 */
class BoundReferenceLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) Lowerer(ctx, file).let { file.transformChildrenVoid(it) }
    }

    private class Lowerer(ctx: GoktContext, private val file: IrFile) : IrElementTransformerVoid() {
        private val b = ctx.irBuiltIns
        private val parents = arrayListOf<IrDeclarationParent>(file)

        override fun visitFunction(declaration: IrFunction): IrStatement = within(declaration) { super.visitFunction(declaration) }

        override fun visitClass(declaration: IrClass): IrStatement = within(declaration) { super.visitClass(declaration) }

        private inline fun within(p: IrDeclarationParent, body: () -> IrStatement): IrStatement {
            parents += p
            try { return body() } finally { parents.removeAt(parents.size - 1) }
        }

        /**
         * The function type that the place of a reference asks for, whose parameters may be narrower than those of the function: `xs.forEach(::println)` of a list of `Int` is
         * `{ p0: Int -> println(p0) }`, as the lambda is that the user would write. Identity, lookups only.
         */
        private val expected = IdentityHashMap<IrFunctionReference, IrType>()

        private fun expect(value: IrExpression?, type: IrType) {
            if (value is IrFunctionReference && FuncTypes.isPlainFunctionType(type)) expected[value] = type
        }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression): IrExpression {
            val f = expression.symbol.owner
            val open = (f.parent as? IrClass)?.typeParameters?.isNotEmpty() == true && f is IrSimpleFunction // the arguments of the receiver's type are not looked up
            if (!open && expression.typeArguments.all { it != null }) {
                val map = expression.typeSubstitutionMap
                for ((i, p) in f.parameters.withIndex()) expect(expression.arguments[i], p.type.substitute(map))
            }
            return super.visitFunctionAccess(expression)
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            expect(declaration.initializer, declaration.type)
            return super.visitVariable(declaration)
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            // `sortedWith(::compareValues)`: the `compare` of a `Comparator<Int>` takes two `Int`
            if (expression.operator == IrTypeOperator.SAM_CONVERSION && TypeMapper.isComparator(expression.typeOperand))
                (expression.typeOperand as IrSimpleType).arguments.singleOrNull()?.typeOrNull?.let { t -> expect(expression.argument, b.functionN(2).typeWith(t, t, b.intType)) }
            return super.visitTypeOperator(expression)
        }

        override fun visitCall(expression: IrCall): IrExpression {
            val initialized = expression.symbol.owner.let { it.correspondingPropertySymbol?.owner?.name?.asString() == "isInitialized" && it.parent !is IrClass }
            return if (initialized && expression.arguments.any { it is IrPropertyReference }) expression else super.visitCall(expression)
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            super.visitContainerExpression(expression)
            if (expression !is IrBlock || expression.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE || expression.statements.size != 2) return expression
            val adapter = expression.statements[0] as? IrSimpleFunction ?: return expression
            val reference = expression.statements[1] as? IrFunctionReference ?: return expression
            val i = reference.arguments.indexOfFirst { it != null }
            if (adapter.isSuspend || reference.symbol != adapter.symbol || reference.arguments.count { it != null } > 1) return expression
            if (i < 0) {
                // `xs.map(::U)` of a constructor with defaults: no receiver, the adapter is the lambda, which an inline function takes in as any other
                adapter.name = SpecialNames.ANONYMOUS
                adapter.origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                return lambda(expression, adapter)
            }
            val receiver = adapter.parameters[i]
            return captured(reference.arguments[i]!!, receiver.type) { read ->
                adapter.parameters = adapter.parameters.filter { it !== receiver }
                adapter.name = SpecialNames.ANONYMOUS
                adapter.origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                adapter.body?.transformChildrenVoid(object : IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression = if (expression.symbol == receiver.symbol) read() else super.visitGetValue(expression)
                })
                lambda(expression, adapter)
            }
        }

        override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
            super.visitFunctionReference(expression)
            val target = expression.symbol.owner
            if ((target as? IrSimpleFunction)?.isSuspend == true) return expression
            val companion = (target.parent as? IrClass)?.isCompanion == true && (target as? IrSimpleFunction)?.isFakeOverride == false
            val dispatch = target.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val receiver = expression.arguments.getOrNull(dispatch) as? IrGetObjectValue
            if (companion && receiver != null && isUser(target) && target.parameters.none { it.kind == IrParameterKind.ExtensionReceiver }) {
                expression.arguments[dispatch] = null
                return initialised(receiver, expression)
            }
            if (hasGoValue(expression, target)) return expression
            val own = (expression.type as? IrSimpleType)?.arguments?.map { it.typeOrNull ?: return expression } ?: return expression
            val place = (expected.remove(expression) as? IrSimpleType)?.arguments?.map { it.typeOrNull }?.takeIf { it.size == own.size }
            val types = own.mapIndexed { i, t -> if (i < own.size - 1) place?.get(i) ?: t else t }
            val open = target.parameters.indices.filter { expression.arguments[it] == null }
            val bound = target.parameters.indices.filter { expression.arguments[it] != null }
            if (types.size != open.size + 1 || bound.size > 1 || (expression.type as IrSimpleType).classFqName?.asString()?.contains("Suspend") == true) return expression
            fun make(read: (() -> IrExpression)?): IrExpression {
                val fn = function(expression, types.last())
                for ((i, t) in types.dropLast(1).withIndex()) fn.addValueParameter("p$i", t)
                val call = when (target) {
                    is IrConstructor -> IrConstructorCallImpl(expression.startOffset, expression.endOffset, types.last(), target.symbol, target.parentAsClass.typeParameters.size, target.typeParameters.size)
                    is IrSimpleFunction -> IrCallImpl(expression.startOffset, expression.endOffset, types.last(), target.symbol, target.typeParameters.size, null, null)
                }
                for (i in call.typeArguments.indices) call.typeArguments[i] = expression.typeArguments.getOrNull(i)
                bound.singleOrNull()?.let { call.arguments[it] = read!!() }
                for ((i, p) in open.zip(fn.parameters)) {
                    val value = IrGetValueImpl(expression.startOffset, expression.endOffset, p.symbol)
                    val element = target.parameters[i].varargElementType
                    call.arguments[i] = if (element == null) value else IrVarargImpl(value.startOffset, value.endOffset, p.type, (p.type as? IrSimpleType)?.arguments?.singleOrNull()?.typeOrNull ?: element,
                        listOf(IrSpreadElementImpl(value.startOffset, value.endOffset, value)))
                }
                returning(fn, call)
                return lambda(expression, fn)
            }
            return bound.singleOrNull()?.let { captured(expression.arguments[it]!!, expression.arguments[it]!!.type, ::make) } ?: make(null)
        }

        private fun isUser(f: IrFunction): Boolean = f.fileOrNull?.let(UserCode::isUser) == true

        /**
         * True when IrToGo writes the reference [e] to [target] as a Go function or method value: a local function, a function of the program (`Id[int]` when it is generic), a
         * member of a class or object of the program without type parameters of its own, a function of the standard library that is one Go function (`math.Sqrt`).
         * Not one: a function whose Go function has other results than the function type, i.e. a `@Throws` function of another package (P-39), and a member that is a Go method with
         * several results (P-113), and a member that a class of the program only inherits from the library (`Level.MID::compareTo` of an enum, P-865), which is no Go method.
         */
        private fun hasGoValue(e: IrFunctionReference, target: IrFunction): Boolean {
            if (target !is IrSimpleFunction) return false
            if (target.visibility == DescriptorVisibilities.LOCAL || target.parent is IrFunction) return true
            val unbound = e.arguments.all { it == null }
            if (!isUser(target)) return unbound && Builtins.goFunction(target) != null
            if (target.fileOrNull?.packageFqName != file.packageFqName && target.annotations.any { it.type.classFqName?.asString() == "kotlin.Throws" }) return false
            if (GoImplements.stubMethod(target)?.let { GoImplements.directMulti(target, it) } == true) return false
            if (GoImplements.stubMethod(target) == null && !declaredByProgram(target)) return false
            val owner = target.parent as? IrClass ?: return unbound
            return !owner.isCompanion && target.typeParameters.isEmpty() && target.parameters.any { it.kind == IrParameterKind.DispatchReceiver }
        }

        /** True for a member that the program writes, also where a class or interface inherits it. */
        private fun declaredByProgram(f: IrSimpleFunction): Boolean = if (f.isFakeOverride) f.overriddenSymbols.any { declaredByProgram(it.owner) } else isUser(f)

        override fun visitPropertyReference(expression: IrPropertyReference): IrExpression {
            super.visitPropertyReference(expression)
            val getter = expression.getter?.owner ?: return expression
            val receivers = getter.parameters.filter { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }
            val to = (expression.type as? IrSimpleType)?.arguments?.singleOrNull()?.typeOrNull
            val bound = receivers.singleOrNull()?.let { expression.arguments.getOrNull(it.indexInParameters) }
            if (to == null || expression.origin == IrStatementOrigin.PROPERTY_REFERENCE_FOR_DELEGATE || bound == null && receivers.isNotEmpty()) return expression
            fun make(read: (() -> IrExpression)?): IrExpression {
                val fn = function(expression, to)
                val call = IrCallImpl(expression.startOffset, expression.endOffset, to, getter.symbol, getter.typeParameters.size, IrStatementOrigin.GET_PROPERTY, null)
                for (i in call.typeArguments.indices) call.typeArguments[i] = expression.typeArguments.getOrNull(i)
                if (read != null) call.arguments[receivers[0].indexInParameters] = read()
                returning(fn, call)
                return lambda(expression, fn)
            }
            return if (bound == null) make(null) else captured(bound, bound.type, ::make)
        }

        private fun function(at: IrExpression, result: IrType): IrSimpleFunction = b.irFactory.buildFun {
            name = SpecialNames.ANONYMOUS
            origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
            visibility = DescriptorVisibilities.LOCAL
            returnType = result
            startOffset = at.startOffset
            endOffset = at.endOffset
        }.also { it.parent = parents.last() }

        private fun returning(f: IrSimpleFunction, value: IrExpression) {
            f.body = b.irFactory.createBlockBody(value.startOffset, value.endOffset).also {
                // P-886: `E::values`: the call starts the class, as the one that [EntryStarts] sees
                listedEntries(value)?.let { comp -> it.statements += IrGetObjectValueImpl(value.startOffset, value.endOffset, comp.defaultType, comp.symbol) }
                it.statements += IrReturnImpl(value.startOffset, value.endOffset, b.nothingType, f.symbol, value)
            }
        }

        private fun lambda(at: IrExpression, f: IrSimpleFunction): IrExpression =
            IrFunctionExpressionImpl(at.startOffset, at.endOffset, b.functionN(f.parameters.size).typeWith(f.parameters.map { it.type } + f.returnType), f, IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE)

        /** The lambda that [make] builds, which reads the value of [receiver] by the expressions of its argument: [receiver] again when every read finds the same, else a temporary of [type]. */
        private fun captured(receiver: IrExpression, type: IrType, make: (() -> IrExpression) -> IrExpression): IrExpression {
            if (isStable(receiver)) return make { receiver.deepCopyWithSymbols() }
            if (receiver is IrGetObjectValue) return initialised(receiver, make { receiver.deepCopyWithSymbols().also { it.startedBefore = true } })
            val tmp = buildVariable(parents.last(), receiver.startOffset, receiver.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("receiver"), type)
            tmp.initializer = receiver
            val lambda = make { IrGetValueImpl(receiver.startOffset, receiver.endOffset, tmp.symbol) }
            return IrBlockImpl(receiver.startOffset, receiver.endOffset, lambda.type, null, listOf(tmp, lambda))
        }

        /** [value] after the first use of the object [receiver], which runs its initialiser: Kotlin initialises it where the reference is, not at the first call. */
        private fun initialised(receiver: IrGetObjectValue, value: IrExpression): IrExpression =
            if (isInertObject(receiver.symbol.owner)) value else IrBlockImpl(receiver.startOffset, receiver.endOffset, value.type, null, listOf(receiver, value))

        private fun isLambdaParameterName(name: String) = name.length > 1 && name[0] == 'p' && name.drop(1).all { it.isDigit() }

        private fun isStable(e: IrExpression): Boolean = when (e) {
            // a name that a parameter of the lambda has too (`p0`) would hide the receiver in Go
            is IrGetValue -> e.symbol.owner.let { (it is IrValueParameter || it is IrVariable && !it.isVar) && !isLambdaParameterName(it.name.asString()) }
            is IrConst, is IrGetEnumValue -> true
            is IrGetObjectValue -> isInertObject(e.symbol.owner) // else [initialised]
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isStable(e.argument)
            else -> false
        }
    }
}
