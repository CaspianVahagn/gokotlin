package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-871: the literal of a set or a map with a spread, `setOf(*xs)`, `mutableMapOf("a" to 1, *pairs)`. Go writes the keys of a map literal one by one, so the elements are added in a loop,
 * as the program would write it:
 *
 * - a set is `xs.toMutableSet()`;
 * - a map is `pairs.asList().toMap(mutableMapOf())`, where a later pair wins, as in Kotlin;
 * - several parts are first put into one array, `arrayOf("a", *xs)`, which keeps their order of evaluation.
 *
 * A list, a sequence, a `LinkedHashSet` and a set of keys that Go cannot compare take the slice as it is (`IntrinsicHoles.spread`, `spreadLiteral`).
 *
 * It runs after the program's own inline functions are in place (their `T` is the type of the call then) and before the inliner of the stdlib, whose functions it calls.
 */
class SpreadLiterals : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = TypeMapper.withIdentityNames {
        for (file in module.files) file.transformChildrenVoid(Rewriter(ctx, file.fileEntry))
    }

    private class Rewriter(private val ctx: GoktContext, private val entry: IrFileEntry) : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression {
            super.visitCall(expression)
            val callee = expression.symbol.owner
            val name = callee.name.asString()
            if (name !in SETS && name !in MAPS || callee.parent !is IrFile || (callee.parent as IrPackageFragment).packageFqName != COLLECTIONS) return expression
            val elements = expression.arguments.singleOrNull() as? IrVararg ?: return expression
            if (elements.elements.none { it is IrSpreadElement }) return expression
            return (if (name in SETS) set(expression, elements) else map(expression, elements, name)) ?: expression
        }

        private fun set(c: IrCall, elements: IrVararg): IrExpression? {
            if (TypeMapper.isHashed(c.type)) return null
            val element = c.typeArguments[0] ?: return null
            val single = spreadAlone(elements)?.takeIf { xs -> ProgramGenerics.arrayElement(xs.type)?.let { !ProgramGenerics.argumentsDiffer(it, element) } == true }
            val target = function(COLLECTIONS, "toMutableSet", "kotlin.ArraySource") ?: return null
            return call(c, target, c.type, listOf(element), listOf(single ?: array(elements, element) ?: return null))
        }

        private fun map(c: IrCall, elements: IrVararg, name: String): IrExpression? {
            val pair = elements.varargElementType
            val single = spreadAlone(elements)
            // the pairs of one array are read as they are: the key and the value are converted where they are stored
            val own = single?.let { ProgramGenerics.arrayElement(it.type) } ?: pair
            if (single == null) for (e in elements.elements) {
                val spread = (e as? IrSpreadElement)?.expression ?: continue
                if (ProgramGenerics.arrayElement(spread.type)?.let { ProgramGenerics.argumentsDiffer(it, pair) } != true) continue
                ctx.diagnostics.report(GoktDiagnostic(entry.name, entry.getLineNumber(e.startOffset) + 1, entry.getColumnNumber(e.startOffset) + 1,
                    "unsupported: a spread of an ${TypeMapper.typeText(spread.type)} next to other entries of a ${TypeMapper.typeText(c.type)} (the Go types of the pairs differ); " +
                        "add them to the map on their own: `m.putAll(xs)` of a MutableMap `m`"))
                return null
            }
            val asList = function(KOTLIN, "asList", "kotlin.ArraySource") ?: return null
            val toMap = overloads(COLLECTIONS, "toMap").firstOrNull { f -> f.owner.parameters.size == 2 && f.owner.parameters[0].type.classFqName?.asString() == "kotlin.collections.Iterable" } ?: return null
            // `toMap` writes to its destination, which a `mapOf()` is not for Kotlin
            val empty = overloads(COLLECTIONS, if (name == "mapOf") "mutableMapOf" else name).firstOrNull() ?: return null
            val list = call(c, asList, asList.owner.returnType.substitute(asList.owner.typeParameters, listOf(own)), listOf(own), listOf(single ?: array(elements, pair) ?: return null))
            val entry = listOf(c.typeArguments[0] ?: return null, c.typeArguments[1] ?: return null)
            val type = empty.owner.returnType.substitute(empty.owner.typeParameters, entry)
            val from = listOf(ProgramGenerics.argument(own, 0) ?: return null, ProgramGenerics.argument(own, 1) ?: return null, type)
            return call(c, toMap, c.type, from, listOf(list, call(c, empty, type, entry, listOf(null))))
        }

        /** The array `xs` of `setOf(*xs)`, or null when there are other elements. */
        private fun spreadAlone(elements: IrVararg): IrExpression? = (elements.elements.singleOrNull() as? IrSpreadElement)?.expression

        private fun array(elements: IrVararg, element: IrType): IrExpression? {
            val arrayOf = overloads(KOTLIN, "arrayOf").firstOrNull() ?: return null
            return call(elements, arrayOf, ctx.irBuiltIns.arrayClass.typeWith(element), listOf(element), listOf(elements))
        }

        private fun call(at: IrExpression, f: IrSimpleFunctionSymbol, type: IrType, typeArguments: List<IrType>, arguments: List<IrExpression?>): IrExpression =
            IrCallImpl.fromSymbolOwner(at.startOffset, at.endOffset, type, f).also { c ->
                typeArguments.forEachIndexed { i, t -> c.typeArguments[i] = t }
                arguments.forEachIndexed { i, a -> c.arguments[i] = a }
            }

        private fun function(pkg: FqName, name: String, receiver: String): IrSimpleFunctionSymbol? = overloads(pkg, name).firstOrNull { f ->
            f.owner.parameters.singleOrNull()?.let { it.kind == IrParameterKind.ExtensionReceiver && it.type.classFqName?.asString() == receiver } == true
        }

        @OptIn(InternalSymbolFinderAPI::class)
        private fun overloads(pkg: FqName, name: String): List<IrSimpleFunctionSymbol> = ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(pkg, Name.identifier(name))).toList()
    }

    private companion object {
        val COLLECTIONS = FqName("kotlin.collections")
        val KOTLIN = FqName("kotlin")
        val SETS = setOf("setOf", "mutableSetOf", "hashSetOf")
        val MAPS = setOf("mapOf", "mutableMapOf", "hashMapOf", "linkedMapOf")
    }
}
