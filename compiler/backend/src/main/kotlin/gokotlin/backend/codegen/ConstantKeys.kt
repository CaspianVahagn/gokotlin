package gokotlin.backend.codegen

import gokotlin.backend.GoConstants
import gokotlin.backend.TypeMapper
import gokotlin.backend.lower.UserCode
import gokotlin.goast.BasicLit
import gokotlin.goast.Binary
import gokotlin.goast.Call
import gokotlin.goast.CompositeLit
import gokotlin.goast.Conversion
import gokotlin.goast.GoExpr
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Index
import gokotlin.goast.Paren
import gokotlin.goast.Selector
import gokotlin.goast.Unary
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFieldAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrValueAccessExpression
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * The constant keys of a map or set literal (P-479, P-540, P-572). Kotlin stores the entries of `mapOf(k to "x", 1 to "y")` in their order, so the last entry of a key wins. Go
 * gives no order for the entries of a map literal with one key: its compiler stores the entries with a constant key and a constant value first and the others after them, and it
 * rejects a constant key written twice. [arrange] finds the constant keys that this could reach.
 */
object ConstantKeys {
    /** Calls that are constants in Go when their arguments are, and conversions written as a call. */
    private val CONSTANT_CALLS = setOf(
        "len", "cap", "min", "max", "string", "bool", "rune", "byte", "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "float32", "float64",
    )

    /** The value of the key [e] as text when it is known here: the same text is the same key. Null for anything else, also for a constant expression whose value only Go knows. */
    fun valueOf(e: IrExpression): String? = when (e) {
        is IrGetEnumValue -> "enum " + e.symbol.owner.name.asString()
        else -> constant(e)?.let { "const $it" }
    }

    private fun constant(e: IrExpression): Any? = GoConstants.of(e)?.value ?: goScalar(e) ?: text(e) ?: when (e) {
        is IrConst -> e.value as? Boolean
        is IrCall -> ordinal(e)
        else -> null
    }

    /** The value of [e], a constant of a defined Go type (`time.January`) or the conversion of a constant to one (`Month(1)`, `Name("a")`), P-540, P-571. */
    private fun goScalar(e: IrExpression): String? {
        if (!TypeMapper.isGoScalarKey(e.type)) return null
        return when (e) {
            is IrCall -> GoStub.ofFunction(e.symbol.owner)?.value?.ifEmpty { null }
            is IrConstructorCall -> e.arguments.singleOrNull()?.let { constant(it) }?.toString()
            else -> null
        }
    }

    /** The text of a `+` of strings or a template over constants (`A + "b"`, `"${A}b"`): Go computes it, so two spellings of one text are one key. */
    private fun text(e: IrExpression): String? = when {
        e is IrStringConcatenation -> joined(e.arguments)
        e is IrCall && e.symbol.owner.name.asString() == "plus" && TypeMapper.fqName(e.type) == "kotlin.String" && e.arguments.firstOrNull()?.type?.let { TypeMapper.fqName(it) } == "kotlin.String" ->
            joined(e.arguments.map { it ?: return null })
        else -> null
    }

    private fun joined(parts: List<IrExpression>): String? {
        val out = StringBuilder()
        for (p in parts) {
            val c = GoConstants.of(p)
            when {
                c == null -> out.append(text(p) ?: return null)
                c.isFloat -> return null
                c.fq == "kotlin.Char" -> out.appendCodePoint(c.int!!.toInt())
                else -> out.append(c.value)
            }
        }
        return out.toString()
    }

    /** `Color.RED.ordinal` is the constant `int(ColorRed)`. */
    private fun ordinal(e: IrCall): String? {
        if (e.symbol.owner.name.asString() != "<get-ordinal>") return null
        val entry = (e.arguments.singleOrNull() as? IrGetEnumValue)?.symbol?.owner ?: return null
        return entry.parentAsClass.declarations.filterIsInstance<IrEnumEntry>().indexOf(entry).takeIf { it >= 0 }?.toString()
    }

    /** One element of a literal: the source of its key and of its value (a set has none), their Go, and the Go type of the values. */
    class Element(val key: IrExpression, val goKey: GoExpr, val value: IrExpression?, val goValue: GoExpr?, val valueType: GoType?)

    /**
     * The indices of [elements] whose key is written as a value that Go does not see as a constant (`rt.Variable(1)`), so that Go stores it in its place:
     * - a constant key of a map after a key whose value is not known here, unless its value is computed in any case ([computed]);
     * - a constant key that an earlier entry has too whose value has an effect ([droppable] says no), so both entries stay;
     * - every constant key where Go could see two equal ones that are not known to be equal here: a constant expression over constants of Go (`2 * time.Second`) beside another constant.
     */
    fun arrange(elements: List<Element>, isMap: Boolean, droppable: (GoExpr) -> Boolean): Set<Int> {
        val values = elements.map { valueOf(it.key) }
        val constants = elements.map { isConstant(it.goKey) && !readsVariable(it.key) }
        val all = elements.indices.any { values[it] == null && constants[it] } && constants.count { it } > 1
        val firstVariable = elements.indices.firstOrNull { values[it] == null } ?: elements.size
        return elements.indices.filterTo(LinkedHashSet()) { i ->
            val e = elements[i]
            when {
                !constants[i] -> false
                all -> true
                !isMap -> false
                i > firstVariable && !computed(e) -> true
                else -> (0 until i).any { values[it] != null && values[it] == values[i] && !droppable(elements[it].goValue!!) }
            }
        }
    }

    /**
     * True when the value of the entry [e] is no constant for any Go compiler: the result of a call, a new slice, map or object, or a variable, stored as it is. A value that is converted to an interface does not
     * count, Go replaces a variable there by the constant it holds.
     */
    private fun computed(e: Element): Boolean {
        val type = e.valueType ?: return false
        val concrete = type is GoType.Pointer || type is GoType.Slice || type is GoType.Map || type is GoType.Func || type is GoType.Named && type.pkg == null && type.name in GO_BASIC
        val v = e.goValue ?: return false
        return concrete && when (v) {
            is Call -> !isConstant(v)
            is Index -> true
            is CompositeLit -> v.type is GoType.Slice || v.type is GoType.Map
            is Unary if v.op == "&" -> true
            is Ident, is Selector, is Binary, is Unary, is Conversion -> e.value?.let(::readsVariable) == true
            else -> false
        }
    }

    private val GO_BASIC = setOf("string", "bool", "rune", "byte", "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "float32", "float64")

    /** True when [g] can be a constant expression in Go: names count, since only the source knows them ([readsVariable]). */
    fun isConstant(g: GoExpr): Boolean = when (g) {
        is BasicLit, is Ident -> true
        is Selector -> g.x is Ident
        is Paren -> isConstant(g.x)
        is Unary -> g.op != "&" && g.op != "<-" && isConstant(g.x)
        is Binary -> isConstant(g.l) && isConstant(g.r)
        is Conversion -> isConstant(g.x)
        is Call -> (g.fn as? Ident)?.name in CONSTANT_CALLS && g.args.all(::isConstant)
        else -> false
    }

    /** True when [e] reads a local, a parameter, a field or a property that is no constant, so that its Go is no constant expression. */
    private fun readsVariable(e: IrExpression): Boolean {
        var found = false
        e.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
            override fun visitValueAccess(expression: IrValueAccessExpression) { found = true }
            override fun visitFieldAccess(expression: IrFieldAccessExpression) { found = true }
            override fun visitCall(expression: IrCall) {
                val property = expression.symbol.owner.correspondingPropertySymbol?.owner
                if (property != null && !property.isConst && property.backingField != null && property.fileOrNull?.let { UserCode.isUser(it) } == true) found = true
                else visitElement(expression)
            }
        })
        return found
    }
}
