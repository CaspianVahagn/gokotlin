package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.util.allOverridden
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.originalOfPreparedInlineFunctionCopy
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.FqName

/**
 * P-506 (ADR-0060, ADR-0064): the functions of the stdlib that work for a `Map` and a `LinkedHashMap` (a `Set` and a `LinkedHashSet`) have one inline body, whose receiver is declared as what
 * the two have in common, `MapLike<K, V>`. That has no Go type and no Go methods, so before inlining each call is pointed at a copy of the function made for the class of the argument:
 * `MapLike` is `Map`, `MutableMap` or `LinkedHashMap` in it, and so are the members and extensions that its body calls. The passes that follow see the function that would have been
 * written for that class.
 */
internal class LikeReceivers(private val inlined: (IrFunctionSymbol) -> IrFunction?) : IrElementTransformerVoid() {
    private val copies = HashMap<Pair<IrSimpleFunction, List<IrClass?>>, IrSimpleFunction>()

    fun lower(file: IrFile) = file.transformChildrenVoid(this)

    override fun visitCall(expression: IrCall): IrExpression {
        expression.transformChildrenVoid(this)
        val callee = inlined(expression.symbol) as? IrSimpleFunction ?: return expression
        specialized(callee, expression)?.let { expression.symbol = it.symbol }
        return expression
    }

    /** The copy of [callee] for the arguments of [call]; null when it has no such parameter, or an argument whose class is not known (a body that is not specialized itself). */
    private fun specialized(callee: IrSimpleFunction, call: IrCall): IrSimpleFunction? {
        val classes = callee.typeParameters.mapIndexed { i, tp -> if (tp.superTypes.any(::isLike)) classOf(call.typeArguments[i] ?: return null) ?: return null else null } +
            callee.parameters.mapIndexed { i, p -> if (isLike(p.type)) classOf(call.arguments[i] ?: return null) ?: return null else null }
        if (classes.all { it == null }) return null
        return copies.getOrPut(callee to classes) { copy(callee, classes) }
    }

    private fun copy(callee: IrSimpleFunction, classes: List<IrClass?>): IrSimpleFunction {
        val copy = callee.deepCopyWithSymbols(callee.parent)
        copy.originalOfPreparedInlineFunctionCopy = callee.originalOfPreparedInlineFunctionCopy ?: callee
        for ((i, tp) in copy.typeParameters.withIndex()) classes[i]?.let { c -> tp.superTypes = tp.superTypes.map { if (isLike(it)) withClass(it, c) else it } }
        val changed = HashSet<IrValueDeclaration>()
        for ((i, p) in copy.parameters.withIndex()) classes[copy.typeParameters.size + i]?.let { c ->
            p.type = withClass(p.type, c)
            changed += p
        }
        copy.body?.transformChildrenVoid(Body(changed))
        return copy
    }

    /** The body of a copy: what it reads from the parameters has the class of the argument, and the calls on it are the ones of that class. */
    private inner class Body(private val changed: MutableSet<IrValueDeclaration>) : IrElementTransformerVoid() {
        override fun visitGetValue(expression: IrGetValue): IrExpression {
            if (expression.symbol.owner in changed) expression.type = expression.symbol.owner.type
            return expression
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.transformChildrenVoid(this)
            if (isLike(declaration.type)) declaration.initializer?.let(::classOf)?.let {
                declaration.type = withClass(declaration.type, it)
                changed += declaration
            }
            return declaration
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.operator == IrTypeOperator.IMPLICIT_CAST && isLike(expression.typeOperand)) classOf(expression.argument)?.let {
                expression.typeOperand = withClass(expression.typeOperand, it)
                expression.type = expression.typeOperand
            }
            return expression
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val callee = expression.symbol.owner
            val c = expression.arguments.firstOrNull()?.let(::classOf)
            if (c != null && (callee.parent as? IrClass)?.let(::isLike) == true) {
                val member = members(c).first { m -> m.allOverridden().any { it === callee } }
                expression.symbol = member.symbol
                // `keys`, `values` and `entries` are an `Iterable` of the common type
                if (member.correspondingPropertySymbol != null) (expression.arguments[0]!!.type as? IrSimpleType)?.takeIf { it.classOrNull?.owner === c }?.let { receiver ->
                    expression.type = member.returnType.substitute(c.typeParameters.map { it.symbol }.zip(receiver.arguments.map { it.typeOrNull ?: return expression }).toMap())
                }
            } else if (inlined(expression.symbol) != null) {
                specialized(callee, expression)?.let { expression.symbol = it.symbol }
            } else if (c != null && callee.parameters.firstOrNull()?.type?.let(::isLike) == true) {
                extension(callee, c)?.let { expression.symbol = it.symbol }
            }
            return expression
        }
    }

    private fun members(c: IrClass): Sequence<IrSimpleFunction> =
        c.declarations.asSequence().mapNotNull { (it as? IrProperty)?.getter ?: it as? IrSimpleFunction }

    /** The function beside [f] with the same name for the class [c] or the nearest supertype that is no common type (`Map.iterator()` for a `MutableMap`). */
    private fun extension(f: IrSimpleFunction, c: IrClass): IrSimpleFunction? {
        val siblings = (f.parent as? IrPackageFragment)?.packageFqName?.let { pkg -> siblings.getOrPut(pkg to f.name.asString()) { (f.parent as IrFile).module.files.filter { it.packageFqName == pkg }
            .flatMap { file -> file.declarations.filterIsInstance<IrSimpleFunction>().filter { it.name == f.name && !it.hasAnnotation(WIDER) } } } } ?: return null
        var classes = listOf(c)
        while (classes.isNotEmpty()) {
            for (k in classes) siblings.firstOrNull { it.parameters.size == f.parameters.size && it.parameters.first().type.classOrNull?.owner === k }?.let { return it }
            classes = classes.flatMap { k -> k.superTypes.mapNotNull { it.classOrNull?.owner } }.filterNot(::isLike)
        }
        return null
    }

    private val siblings = HashMap<Pair<FqName, String>, List<IrSimpleFunction>>()

    /** The class of a map or set argument, null for a common type. An implicit cast to one says nothing, the value does. */
    private fun classOf(e: IrExpression): IrClass? = classOf(e.type) ?: (e as? IrTypeOperatorCall)?.takeIf { it.operator == IrTypeOperator.IMPLICIT_CAST }?.let { classOf(it.argument) }

    private fun classOf(t: IrType): IrClass? {
        val types = ArrayDeque(listOf(t))
        val seen = HashSet<Any>()
        while (types.isNotEmpty()) {
            val classifier = types.removeFirst().classifierOrNull ?: continue
            if (!seen.add(classifier)) continue
            if (classifier is IrTypeParameterSymbol) { types += classifier.owner.superTypes; continue }
            val c = classifier.owner as? IrClass ?: continue
            if (c.kotlinFqName.asString() in CONCRETE) return c
            types += c.superTypes // the stub of a Go map type
        }
        return null
    }

    private fun isLike(t: IrType): Boolean = t.classOrNull?.owner?.let(::isLike) == true

    private fun isLike(c: IrClass): Boolean = c.name.asString() in LIKE_NAMES && c.kotlinFqName.asString() in LIKE

    private fun withClass(t: IrType, c: IrClass): IrType = (t as IrSimpleType).let { IrSimpleTypeImpl(c.symbol, it.nullability, it.arguments, it.annotations) }

    companion object {
        private val WIDER = FqName("gokotlin.internal.WiderElement")
        private val LIKE_NAMES = setOf("MapLike", "MutableMapLike", "SetLike", "MutableSetLike", "LinkedCollection")
        val LIKE: Set<String> = LIKE_NAMES.map { "kotlin.collections.$it" }.toSet()
        private val CONCRETE = setOf("Map", "MutableMap", "LinkedHashMap", "Set", "MutableSet", "LinkedHashSet", "LinkedKeys", "LinkedValues", "LinkedEntries").map { "kotlin.collections.$it" }.toSet()
    }
}
