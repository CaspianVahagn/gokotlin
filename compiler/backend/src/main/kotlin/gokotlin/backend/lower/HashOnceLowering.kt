package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.HashedCollections.asksKeys
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-876: functions of the stdlib ask a key for its `hashCode` as often as on the JVM, where the map or set is an `rt.HashMap` / `rt.HashSet` (ADR-0043). Their inlined bodies are written for a
 * Go map, whose lookups run no code of the program. Each one less is a lookup less, too: a hash and an `equals`.
 *
 * - `getOrPut`, also in `groupByTo`: `if !m.Has(k) { m.Put(k, v) }; m.GetRef(k)` becomes `value := m.GetRef(k); if value == nil { value = v; m.Put(k, value) }`. Where nothing reads the result the
 *   test alone stays: it asks once already.
 * - `groupBy`: `groups.Put(key, append(groups.GetRef(key), x))` becomes `rt.AppendTo(groups, key, x)`, see [Rewriter.appended].
 * - `toSet`, `toMap`: the new set or map is an `rt.ReadOnlyHashSet` / `rt.ReadOnlyHashMap`, which does not ask its only key. Not of a class of the program that is an `Iterable` only, where the JVM
 *   does ask, and so not of a value of the type `Iterable`, which may be one. `toMap` of a sequence asks on the JVM as well.
 *
 * `put` and `remove` are no inlined functions, see [gokotlin.backend.codegen.HashedCollections.oldValue].
 *
 * Right after the inliner, as [NewElementLowering]: the blocks still say which function they are, and the maps have the types of the call.
 */
class HashOnceLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = TypeMapper.withIdentityNames {
        for (file in module.files) if (UserCode.isUser(file)) file.transformChildrenVoid(Rewriter(ctx))
    }

    private class Rewriter(private val ctx: GoktContext) : IrElementTransformerVoid() {
        /** The name of the innermost function of the stdlib whose inlined body is visited; the body of its lambda is a block of its own. */
        private var inside: String? = null

        /** The expressions whose value nothing reads. Lookups only. */
        private val dropped: MutableSet<IrElement> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        override fun visitBody(body: IrBody): IrBody {
            if (body is IrBlockBody) dropped += body.statements
            return super.visitBody(body)
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT || expression in dropped) dropped += expression.argument
            return super.visitTypeOperator(expression)
        }

        override fun visitWhen(expression: IrWhen): IrExpression {
            if (expression in dropped) expression.branches.forEach { dropped += it.result }
            return super.visitWhen(expression)
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            dropped += if (expression in dropped) expression.statements else expression.statements.dropLast(1)
            if (expression !is IrInlinedFunctionBlock) return super.visitContainerExpression(expression)
            val saved = inside
            val f = expression.inlinedFunctionSymbol?.owner as? IrSimpleFunction
            val name = f?.name?.asString()?.takeIf { (f.parent as? IrPackageFragment)?.packageFqName?.asString() in PACKAGES }
            // `toSet()` is the body of `toMutableSet()`, `toMap()` of a map that of `toMutableMap()`
            inside = if (saved == "toSet" && name == "toMutableSet" || saved == "toMap" && name == "toMutableMap") saved else name
            if ((inside == "toSet" || inside == "toMap") && inside == name && !isCollection(expression)) inside = null
            try {
                if (name == "getOrPut" && expression !in dropped) getOrPut(expression)
                return super.visitContainerExpression(expression)
            } finally {
                inside = saved
            }
        }

        /** True when the receiver of the `toSet()` or `toMap()` in [block] has its size on the JVM, which makes the set of one element without a hash; a sequence does so for `toSet()`. */
        private fun isCollection(block: IrInlinedFunctionBlock): Boolean {
            val receiver = passed((block.statements.firstOrNull() as? IrVariable)?.initializer ?: return false)
            if (receiver is IrCall && receiver.symbol.owner.name.asString() == "walk") return false
            val type = receiver.type as? IrSimpleType ?: return false
            return if (TypeMapper.isSequence(type)) inside == "toSet" else type.classFqName?.asString()?.let { it.startsWith("kotlin.collections.") && it !in ITERABLES } == true
        }

        /** What the call passed for a parameter of an inlined function: [e] without the temporaries of the inliner and the casts to the type of the parameter. */
        private tailrec fun passed(e: IrExpression): IrExpression = when {
            e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST -> passed(e.argument)
            e is IrGetValue -> passed((e.symbol.owner as? IrVariable)?.takeIf { it.origin in TEMPORARIES }?.initializer ?: return e)
            else -> e
        }

        override fun visitCall(expression: IrCall): IrExpression {
            super.visitCall(expression)
            return when (inside) {
                "toSet" -> if (expression.symbol.owner.name.asString() == "mutableSetOf" && asksKeys(expression.type)) made(readOnlySet, expression) else expression
                "toMap" -> if (expression.symbol.owner.name.asString() == "mutableMapOf" && asksKeys(expression.type)) made(readOnlyMap, expression) else expression
                else -> appended(expression) ?: expression
            }
        }

        private fun made(f: IrSimpleFunctionSymbol, c: IrCall): IrExpression = IrCallImpl(c.startOffset, c.endOffset, c.type, f, c.typeArguments.size, c.origin).also { for (i in c.typeArguments.indices) it.typeArguments[i] = c.typeArguments[i] }

        /**
         * `appendTo(groups, key, x)` for [c] = `groups.set(key, listWithAppended(groups.getOrZero(key), x))`, the step of `groupBy`, also in a fused chain. Kotlin finds the list before it
         * runs the lambda of the value, so an `x` that runs code is added to the list found before: `group := rt.GroupOf(groups, key); *group = append(*group, f(x))`.
         */
        private fun appended(c: IrCall): IrExpression? {
            if (c.symbol.owner.name.asString() != "set" || c.arguments.size != 3 || !asksKeys(c.arguments[0]?.type ?: return null)) return null
            val list = (c.arguments[2] as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "listWithAppended" } ?: return null
            val old = (list.arguments[0] as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "getOrZero" } ?: return null
            if (!reads(old.arguments[0], c.arguments[0]) || !reads(old.arguments[1], c.arguments[1])) return null
            val element = list.arguments[1] ?: return null
            val (start, end) = c.startOffset to c.endOffset
            val elementType = list.typeArguments[0] ?: return null
            fun find(f: IrSimpleFunctionSymbol, type: IrType) = IrCallImpl(start, end, type, f, 2, null).also {
                it.typeArguments[0] = c.typeArguments[0]
                it.typeArguments[1] = elementType
                it.arguments[0] = c.arguments[0]
                it.arguments[1] = c.arguments[1]
            }
            val unit = ctx.irBuiltIns.unitType
            if (readsOnly(element)) return find(appendTo, unit).also { it.arguments[2] = element }
            val lists = ctx.irBuiltIns.mutableListClass
            val add = lists.owner.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "add" && it.parameters.size == 2 }?.symbol ?: return null
            val group = buildVariable((c.arguments[1] as IrGetValue).symbol.owner.parent, start, end, IrDeclarationOrigin.DEFINED, Name.identifier("group"), lists.typeWith(elementType))
            group.initializer = find(groupOf, group.type)
            val added = IrCallImpl(start, end, ctx.irBuiltIns.booleanType, add, 0, null).also {
                it.arguments[0] = IrGetValueImpl(start, end, group.type, group.symbol)
                it.arguments[1] = element
            }
            return IrBlockImpl(start, end, unit, null, listOf(group, IrTypeOperatorCallImpl(start, end, unit, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, unit, added)))
        }

        /** True for a variable, a constant or a stable field (`it.name`), also as the result of an inlined lambda: no code of the program runs. */
        private fun readsOnly(e: IrExpression): Boolean = when (e) {
            is IrGetValue, is IrConst -> true
            is IrReturnableBlock -> e.statements.singleOrNull().let { it is IrInlinedFunctionBlock && readsOnly(it) }
            is IrInlinedFunctionBlock -> e.statements.dropLast(1).all { it is IrVariable && it.initializer is IrGetValue } && (e.statements.last() as? IrReturn)?.let { readsOnly(it.value) } == true
            is IrContainerExpression -> e.statements.dropLast(1).all { it is IrVariable && it.initializer is IrGetValue } && (e.statements.lastOrNull() as? IrExpression)?.let(::readsOnly) == true
            else -> isStableField(e)
        }

        /** The body of `getOrPut` in [block]: `if (<the key is missing>) this[key] = <default>` and `return getOrZero(key)`. */
        private fun getOrPut(block: IrInlinedFunctionBlock) {
            val statements = block.statements
            val test = (statements.getOrNull(statements.lastIndex - 1) as? IrWhen) ?: return
            val result = statements.lastOrNull() as? IrReturn ?: return
            val read = (result.value as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "getOrZero" } ?: return
            val (map, key) = (read.arguments[0] as? IrGetValue ?: return) to (read.arguments[1] as? IrGetValue ?: return)
            if (!asksKeys(passed(map).type)) return // in `groupByTo` the type of the parameter is a `MutableMap<in K, …>`
            val branch = test.branches.singleOrNull() ?: return
            val put = ((branch.result as? IrBlock)?.statements?.singleOrNull() as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "set" && reads(it.arguments[0], map) && reads(it.arguments[1], key) } ?: return
            val get = member(map.type, "get") ?: return
            val parent = (statements.firstOrNull() as? IrVariable)?.parent ?: return
            val (start, end) = test.startOffset to test.endOffset
            val type = read.type
            val value = buildVariable(parent, start, end, IrDeclarationOrigin.DEFINED, Name.identifier("value"), type.makeNullable(), isVar = true)
            value.initializer = IrCallImpl(start, end, value.type, get, 0, IrStatementOrigin.GET_ARRAY_ELEMENT).also {
                it.arguments[0] = copy(map)
                it.arguments[1] = copy(key)
            }
            fun value(): IrExpression {
                val v = IrGetValueImpl(start, end, value.type, value.symbol)
                return if (type.isMarkedNullable()) v else IrTypeOperatorCallImpl(start, end, type, IrTypeOperator.IMPLICIT_CAST, type, v)
            }
            val default = put.arguments[2] ?: return
            put.arguments[2] = value()
            (branch.result as IrBlock).statements.add(0, IrSetValueImpl(default.startOffset, default.endOffset, ctx.irBuiltIns.unitType, value.symbol, default, null))
            branch.condition = IrCallImpl(start, end, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.eqeqSymbol, 0, IrStatementOrigin.EQEQ).also {
                it.arguments[0] = IrGetValueImpl(start, end, value.type, value.symbol)
                it.arguments[1] = IrConstImpl.constNull(start, end, ctx.irBuiltIns.nothingNType)
            }
            result.value = value()
            statements.add(statements.lastIndex - 1, value)
        }

        private fun copy(v: IrGetValue) = IrGetValueImpl(v.startOffset, v.endOffset, v.type, v.symbol)

        private fun reads(e: IrExpression?, v: IrExpression?): Boolean = e is IrGetValue && v is IrGetValue && e.symbol == v.symbol

        private fun member(t: IrType, name: String): IrSimpleFunctionSymbol? {
            val c = (t as? IrSimpleType)?.classifier?.owner as? IrClass ?: return null
            return c.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == name && it.parameters.size == 2 }?.symbol
        }

        @OptIn(InternalSymbolFinderAPI::class)
        private fun helper(name: String) = ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("gokotlin.internal"), Name.identifier(name))).single()

        private val appendTo by lazy { helper("appendTo") }
        private val groupOf by lazy { helper("groupOf") }
        private val readOnlySet by lazy { helper("readOnlyHashSet") }
        private val readOnlyMap by lazy { helper("readOnlyHashMap") }
    }

    private companion object {
        val PACKAGES = setOf("kotlin.collections", "kotlin.sequences")
        val TEMPORARIES = setOf(IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER)
        val ITERABLES = setOf("kotlin.collections.Iterable", "kotlin.collections.MutableIterable")
    }
}
