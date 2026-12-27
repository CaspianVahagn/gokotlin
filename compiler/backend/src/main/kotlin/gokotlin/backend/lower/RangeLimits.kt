package gokotlin.backend.lower

import gokotlin.backend.GoConstants
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.symbols.IrFieldSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import java.math.BigInteger

/**
 * P-700 (Q44): whether the source shows that the end of a range may be the last value of its type, so that the counting loop `for i := a; i <= b; i++` would step past it and
 * never end. Kotlin's loop ends there for every value; here a loop over an end the source says nothing about (a parameter `n`, a field, the result of a call) stays the plain Go
 * loop, because the test would be in every loop of a program (docs/dialect.md, "Ranges").
 *
 * The source shows it by a constant that reaches the end through: a `val`, the initialiser and every assignment of a local `var`, the initialiser of a property, the default of a
 * parameter, the results of a function of the program or of a getter, the branches of an `if`, `when` or `?:`, `+` and `-`, a conversion between integers, a cast.
 */
internal class RangeLimits(private val file: IrFile) {
    /** The values assigned to each local `var` of the file. */
    private val writes: Map<IrValueSymbol, List<IrExpression>> by lazy {
        val found = HashMap<IrValueSymbol, MutableList<IrExpression>>() // lookups only
        file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitSetValue(expression: IrSetValue) {
                found.getOrPut(expression.symbol) { ArrayList() } += expression.value
                super.visitSetValue(expression)
            }
        })
        found
    }

    /** True when a constant that the source shows for the end of [prog] is so close to the limit of its type that the step after the last element wraps around. */
    fun mayPass(prog: Prog): Boolean {
        val fq = prog.last.type.fq()
        val (min, max) = when (fq) {
            "kotlin.Int", "kotlin.Long" -> MIN to MAX
            "kotlin.UInt", "kotlin.ULong" -> BigInteger.ZERO to UNSIGNED_MAX
            else -> return false
        }
        val s = BigInteger.valueOf(prog.step)
        return Walk().constants(prog.last, 0).any { v ->
            if (prog.down) v < min + s else if (prog.exclusive) prog.step > 1 && v > max - s + BigInteger.ONE else v > max - s
        }
    }

    private inner class Walk {
        private var left = MOST_NODES // a `var` assigned from itself has no end otherwise

        fun constants(e: IrExpression?, depth: Int): List<BigInteger> {
            if (e == null || depth > MOST_DEPTH || left-- <= 0) return emptyList()
            GoConstants.of(e)?.let { return listOfNotNull(it.int) }
            return when (e) {
                is IrGetValue -> when (val v = e.symbol.owner) {
                    is IrVariable -> constants(v.initializer, depth + 1) + if (v.isVar) writes[v.symbol].orEmpty().flatMap { constants(it, depth + 1) } else emptyList()
                    is IrValueParameter -> constants(v.defaultValue?.expression, depth + 1)
                    else -> emptyList()
                }
                is IrGetField -> field(e.symbol.owner, depth)
                is IrTypeOperatorCall -> constants(e.argument, depth + 1)
                is IrWhen -> e.branches.flatMap { constants(it.result, depth + 1) }
                is IrContainerExpression -> constants(e.statements.lastOrNull() as? IrExpression, depth + 1)
                is IrCall -> call(e, depth)
                else -> emptyList()
            }
        }

        /** A field of a class has its first value from a constructor by now ([ClassLowering]). */
        private fun field(f: IrField, depth: Int): List<BigInteger> =
            constants(f.initializer?.expression, depth + 1) + (f.parent as? IrClass)?.let { stores(it)[f.symbol] }.orEmpty().flatMap { constants(it, depth + 1) }

        private fun call(e: IrCall, depth: Int): List<BigInteger> {
            val f = e.symbol.owner
            val fq = e.type.fq() ?: return emptyList()
            val name = f.name.asString()
            if ((f.parent as? IrClass)?.kotlinFqName?.asString() in INTEGERS) {
                val a = constants(e.arguments.getOrNull(0), depth + 1)
                return when {
                    name in CONVERSIONS && e.arguments.size == 1 -> a
                    (name == "plus" || name == "minus") && e.arguments.size == 2 -> {
                        val b = constants(e.arguments[1], depth + 1)
                        if (b.isEmpty()) a // `Long.MAX_VALUE - n`: n may be 0
                        else if (a.isEmpty()) if (name == "plus") b else emptyList()
                        else a.flatMap { x -> b.map { y -> if (name == "plus") x + y else x - y } }
                    }
                    else -> emptyList()
                }.mapNotNull { GoConstants.wrap(it, fq) }.distinct()
            }
            val property = f.correspondingPropertySymbol?.owner
            if (property != null && (f.body == null || f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR)) {
                return if (property.getter === f) property.backingField?.let { field(it, depth) }.orEmpty() else emptyList()
            }
            return results(f).flatMap { constants(it, depth + 1) }
        }
    }

    private val stores = HashMap<IrClass, Map<IrFieldSymbol, List<IrExpression>>>() // lookups only

    /** The values that the constructors of [c] store in its fields. */
    private fun stores(c: IrClass): Map<IrFieldSymbol, List<IrExpression>> = stores.getOrPut(c) {
        val found = HashMap<IrFieldSymbol, MutableList<IrExpression>>() // lookups only
        for (d in c.declarations) if (d is IrConstructor) d.body?.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitSetField(expression: IrSetField) {
                found.getOrPut(expression.symbol) { ArrayList() } += expression.value
                super.visitSetField(expression)
            }
        })
        found
    }

    /** What the `return`s of [f] return. */
    private fun results(f: IrSimpleFunction): List<IrExpression> {
        val body = f.body ?: return emptyList()
        val out = ArrayList<IrExpression>()
        body.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitReturn(expression: IrReturn) {
                if (expression.returnTargetSymbol == f.symbol) out += expression.value
                super.visitReturn(expression)
            }
        })
        return out
    }

    private companion object {
        const val MOST_DEPTH = 8
        const val MOST_NODES = 200
        val MIN: BigInteger = BigInteger.valueOf(Long.MIN_VALUE)
        val MAX: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)
        val UNSIGNED_MAX: BigInteger = BigInteger.TWO.pow(64) - BigInteger.ONE
        val INTEGERS = setOf("kotlin.Int", "kotlin.Long", "kotlin.UInt", "kotlin.ULong")
        val CONVERSIONS = setOf("toInt", "toLong", "toUInt", "toULong")
    }
}
