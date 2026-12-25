package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-504 (ADR-0063): `"..".format(a, b)` and `String.format("..", a, b)` become a string template where only plain `%s %d %c %b %n %%` (and the helpers of
 * `%f` without a width) are used, else one `fmt.Sprintf` whose arguments are basic values. The format is a constant, so a wrong one is a diagnostic here.
 * The arguments are evaluated once, left to right, before any of them is written: where the placeholders do not use them in that order, they get temporaries.
 */
class FormatLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val rewriter = Rewriter(ctx)
        for (file in module.files) {
            rewriter.enter(file)
            file.transformChildrenVoid(rewriter)
        }
    }

    /** One `%..` of the format: the index of its argument, its flags, width and precision (null when not written) and the conversion. */
    private class Spec(val index: Int, val flags: String, val width: Int?, val precision: Int?, val conversion: Char, val source: String)

    private class Rewriter(private val ctx: GoktContext) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)
        private var file: IrFile? = null
        private var parent: IrDeclarationParent? = null

        /** An inline function and every copy of its body report once. */
        private val reported = HashSet<GoktDiagnostic>()

        fun enter(declaration: IrFile) {
            file = declaration
            parent = declaration
        }

        override fun visitDeclaration(declaration: org.jetbrains.kotlin.ir.declarations.IrDeclarationBase): IrStatement {
            val saved = parent
            if (declaration is IrDeclarationParent) parent = declaration
            try { return super.visitDeclaration(declaration) } finally { parent = saved }
        }

        private fun unsupported(at: IrElement, message: String) {
            val fe = file!!.fileEntry
            val d = GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1, "unsupported: $message")
            if (reported.add(d)) ctx.diagnostics.report(d)
        }

        override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
            val f = expression.symbol.owner
            if (f.name.asString() == "format" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.text")
                unsupported(expression, "a reference to format: its format is translated at compile time, write a lambda with the call")
            return super.visitFunctionReference(expression)
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val f = expression.symbol.owner
            if (f.name.asString() != "format" || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.text") return expression
            val companion = f.parameters.size == 3
            val format = expression.arguments[if (companion) 1 else 0] ?: return expression
            val text = constantString(format)
            if (text == null) {
                unsupported(expression, "format needs a constant format string (a literal or a const val): for a format known at run time use go.fmt.sprintf, whose syntax is Go's")
                return expression
            }
            val vararg = expression.arguments[if (companion) 2 else 1]
            val args = when (vararg) {
                null -> emptyList()
                is IrVararg -> vararg.elements.map {
                    it as? IrExpression ?: run { unsupported(expression, "format takes its arguments one by one, not a spread array"); return expression }
                }
                else -> { unsupported(expression, "format takes its arguments one by one"); return expression }
            }
            return translate(expression, text, args) ?: expression
        }

        /** The value of a constant format: a literal, a `const val`, or `+` and templates of those. */
        private fun constantString(e: IrExpression): String? = when {
            e is IrConst -> e.value as? String
            e is IrStringConcatenation -> e.arguments.map { constantString(it) ?: return null }.joinToString("")
            e is IrCall && Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.StringPlus ->
                constantString(e.arguments[0]!!)?.let { a -> constantString(e.arguments[1]!!)?.let { a + it } }
            else -> GoConstants.of(e)?.value as? String
        }

        /** The format as literal texts ([String]) and [Spec]s, or null after a diagnostic. */
        private fun parse(at: IrElement, format: String, count: Int): List<Any>? {
            val parts = ArrayList<Any>()
            val text = StringBuilder()
            var next = 0
            var from = 0
            while (true) {
                val percent = format.indexOf('%', from)
                if (percent < 0) break
                text.append(format, from, percent)
                val m = SPEC.matchAt(format, percent)
                if (m == null) { unsupported(at, "format: `${format.substring(percent).take(8)}` is no conversion"); return null }
                from = m.range.last + 1
                val (explicit, flags, widthText, precisionText, letter) = m.destructured
                val conversion = letter[0]
                val source = m.value
                val width = widthText.toIntOrNull()
                val precision = precisionText.toIntOrNull()
                fun bad(why: String): List<Any>? { unsupported(at, "format: $why in `$source`"); return null }
                if (conversion == '%' || conversion == 'n') {
                    if (explicit.isNotEmpty() || flags.isNotEmpty() || width != null || precisionText.isNotEmpty()) return bad("`%$conversion` takes no flags and no width")
                    text.append(if (conversion == '%') "%" else "\n")
                    continue
                }
                val allowed = when (conversion) {
                    's', 'b', 'c' -> "-"
                    'd' -> "-0+,"
                    'x', 'X', 'o' -> "-0"
                    'e', 'E' -> "-0+"
                    'f' -> "-0+,"
                    else -> return bad("the conversion `%$conversion` is not supported (%s %d %c %b %x %X %o %f %e %E %n %%)")
                }
                flags.firstOrNull { it !in allowed }?.let { return bad("the flag `$it` is not supported with `%$conversion`") }
                if (flags.toSet().size != flags.length) return bad("a flag is written twice")
                if (('-' in flags || '0' in flags) && width == null) return bad("the flags `-` and `0` need a width")
                if ('-' in flags && '0' in flags) return bad("the flags `-` and `0` exclude each other")
                if (precisionText.isNotEmpty() && precision == null) return bad("the precision is no number")
                if (precision != null && conversion !in "sbfeE") return bad("`%$conversion` takes no precision")
                if ((widthText.isNotEmpty() && width == null) || (width ?: 0) > MAX_SIZE || (precision ?: 0) > MAX_SIZE) return bad("the width or precision is too large")
                val index = if (explicit.isEmpty()) next++ else explicit.dropLast(1).toIntOrNull()?.minus(1) ?: -1
                if (index < 0 || index >= count) return bad("there is no argument for this conversion")
                if (text.isNotEmpty()) { parts += text.toString(); text.clear() }
                parts += Spec(index, flags, width, precision, conversion, source)
            }
            text.append(format, from, format.length)
            if (text.isNotEmpty()) parts += text.toString()
            return parts
        }

        private fun translate(call: IrCall, format: String, args: List<IrExpression>): IrExpression? {
            val parts = parse(call, format, args.size) ?: return null
            val specs = parts.filterIsInstance<Spec>()
            for (s in specs) if (!accepts(s, args[s.index])) {
                unsupported(args[s.index], "format: `${s.source}` takes ${takes(s.conversion)}, not ${typeName(args[s.index].type)}")
                return null
            }
            val temps = ArrayList<IrStatement>()
            val values = evaluate(args, specs, temps)
            fun value(i: Int): IrExpression = values[i].deepCopyWithSymbols(parent)

            val useFmt = specs.any { needsFmt(it, args[it.index]) }
            val pieces = ArrayList<IrExpression>()
            val pattern = StringBuilder()
            for (part in parts) {
                if (part is String) {
                    if (useFmt) pattern.append(part.replace("%", "%%")) else pieces += string(part, call)
                    continue
                }
                val s = part as Spec
                val arg = args[s.index]
                val zero = '0' in s.flags
                val minus = if ('-' in s.flags) "-" else ""
                when {
                    s.conversion in "xXo" && !isNull(arg) -> {
                        pattern.append('%').append(s.flags).append(s.width ?: "").append(s.conversion)
                        pieces += bits(value(s.index), arg, call)
                    }
                    direct(s, arg) && useFmt -> {
                        pattern.append('%').append(s.flags).append(s.width ?: "").append('d')
                        pieces += value(s.index)
                    }
                    else -> {
                        val textual = textOf(s, value(s.index), arg, call)
                        if (useFmt) {
                            pattern.append('%').append(minus)
                            if (!zero) pattern.append(s.width ?: "")
                            if (s.precision != null && s.conversion in "sb") pattern.append('.').append(s.precision)
                            pattern.append('s')
                        }
                        pieces += textual
                    }
                }
            }
            val result = if (useFmt) {
                val vararg = IrVarargImpl(call.startOffset, call.endOffset, call.arguments.last()?.type ?: ctx.irBuiltIns.anyNType, ctx.irBuiltIns.anyNType, pieces)
                helper("formatSprintf", call, string(pattern.toString(), call), vararg)
            } else {
                IrStringConcatenationImpl(call.startOffset, call.endOffset, ctx.irBuiltIns.stringType, pieces)
            }
            return if (temps.isEmpty()) result else IrBlockImpl(call.startOffset, call.endOffset, ctx.irBuiltIns.stringType, null, temps + result)
        }

        /**
         * The expression that stands for each argument. A constant and a value that never changes may be read anywhere; the others are written where they are
         * only if the placeholders use each once and in order, and no text of an object is made after a later argument could have changed it.
         */
        private fun evaluate(args: List<IrExpression>, specs: List<Spec>, temps: MutableList<IrStatement>): List<IrExpression> {
            val moving = args.indices.filter { !isFixed(args[it]) }
            val used = specs.map { it.index }.filter { it in moving }
            // Java writes the texts after every argument is evaluated: an object before an argument that runs something could be changed by it
            val inPlace = used == moving && args.take(moving.lastOrNull() ?: 0).all { isNull(it) || fq(it.type) in IMMUTABLE }
            if (inPlace) return args
            return args.map { a ->
                if (isFixed(a)) a
                else if (specs.none { args[it.index] === a }) { temps += a; a }
                else {
                    val v: IrVariable = buildVariable(parent, a.startOffset, a.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), a.type, isVar = false)
                    v.initializer = a
                    temps += v
                    kit.read(v, a)
                }
            }
        }

        private fun isFixed(e: IrExpression): Boolean = when {
            GoConstants.of(e) != null -> true
            e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST -> isFixed(e.argument)
            else -> kit.isStable(e)
        }

        private fun fq(t: IrType): String? = t.fq()

        private fun typeName(t: IrType): String = (fq(t)?.substringAfterLast('.') ?: "a type parameter") + if (t.isMarkedNullable()) "?" else ""

        private fun isNull(e: IrExpression): Boolean = e is IrConst && e.value == null

        private fun accepts(s: Spec, arg: IrExpression): Boolean {
            if (isNull(arg)) return true
            val type = fq(arg.type)
            val nullable = arg.type.isMarkedNullable()
            return when (s.conversion) {
                's' -> true
                'd' -> type in INTEGERS
                'x', 'X', 'o' -> type in INTEGERS && !nullable
                'c' -> type == "kotlin.Char" || (type == "kotlin.Int" || type == "kotlin.Short" || type == "kotlin.Byte") && !nullable
                'b' -> type == "kotlin.Boolean"
                else -> type == "kotlin.Double" || type == "kotlin.Float"
            }
        }

        private fun takes(conversion: Char): String = when (conversion) {
            'd' -> "an Int, Long, Short or Byte"
            'x', 'X', 'o' -> "an Int, Long, Short or Byte that is not nullable"
            'c' -> "a Char or an Int"
            'b' -> "a Boolean"
            else -> "a Double or a Float"
        }

        /** `%d` of a number that Go's verb writes as Java does. */
        private fun direct(s: Spec, arg: IrExpression): Boolean = s.conversion == 'd' && ',' !in s.flags && !arg.type.isMarkedNullable() && !isNull(arg)

        private fun needsFmt(s: Spec, arg: IrExpression): Boolean = when {
            s.conversion in "xXo" && !isNull(arg) -> true
            direct(s, arg) -> s.flags.isNotEmpty() || s.width != null
            else -> s.width != null && '0' !in s.flags || s.precision != null && s.conversion in "sb"
        }

        /** The argument of `%x` / `%o`: a signed number as the unsigned number of its bits, so that no sign is written. */
        private fun bits(value: IrExpression, arg: IrExpression, at: IrCall): IrExpression {
            val type = fq(arg.type)
            val constant = GoConstants.of(arg)?.int
            if (constant != null && constant.signum() >= 0) return value
            if (constant != null) {
                val width = when (type) { "kotlin.Byte" -> 8; "kotlin.Short" -> 16; else -> 64 }
                return IrConstImpl.long(at.startOffset, at.endOffset, function("formatBitsLong").owner.returnType, constant.mod(java.math.BigInteger.ONE.shiftLeft(width)).toLong())
            }
            val name = when (type) { "kotlin.Byte" -> "formatBits"; "kotlin.Short" -> "formatBitsShort"; "kotlin.Long" -> "formatBitsLong"; else -> "formatBitsInt" }
            return helper(name, at, value)
        }

        /** The text of the argument of [s] without its width (with the zeros of the flag `0`, which are part of the number). */
        private fun textOf(s: Spec, value: IrExpression, arg: IrExpression, at: IrCall): IrExpression {
            val conversion = s.conversion
            if (isNull(arg)) {
                val written = when (conversion) { 'b' -> "false"; else -> "null" }
                val cut = when { conversion in "feE" -> s.precision ?: 6; conversion in "sb" -> s.precision ?: written.length; else -> written.length }
                val short = written.take(cut)
                // a `%s` or `%b` cuts in the Sprintf verb
                val cased = if (conversion in "EX") short.uppercase() else short
                return string(if ('0' in s.flags) cased.padStart(s.width!!) else if (conversion in "sb") written else cased, at) // `%05d` writes null with spaces
            }
            val nullable = arg.type.isMarkedNullable()
            fun template(e: IrExpression) = IrStringConcatenationImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.stringType, listOf(e))
            var out: IrExpression = when (conversion) {
                's' -> template(value)
                'b' -> template(if (nullable) isTrue(value, at) else value)
                'c' -> template(when (fq(arg.type)) {
                    "kotlin.Int" -> helper("formatCodePointInt", at, value)
                    "kotlin.Short" -> helper("formatCodePointShort", at, value)
                    "kotlin.Byte" -> helper("formatCodePoint", at, value)
                    else -> value
                })
                'd' -> template(value)
                else -> {
                    val base = if (conversion == 'f') "formatFixed" else "formatExp"
                    val name = base + (if (fq(arg.type) == "kotlin.Float") "Float" else "") + (if (nullable) "OrNull" else "")
                    helper(name, at, value, int(s.precision ?: 6, at))
                }
            }
            if (conversion == 'E') out = helper("formatUpper", at, out)
            if (',' in s.flags) out = helper("formatGroup", at, out)
            if ('+' in s.flags) out = helper("formatPlus", at, out)
            if ('0' in s.flags) out = helper("formatZeroPad", at, out, int(s.width!!, at))
            return out
        }

        private fun isTrue(value: IrExpression, at: IrElement): IrExpression {
            val eq = IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.eqeqSymbol, 0, IrStatementOrigin.EQEQ, null)
            eq.arguments[0] = value
            eq.arguments[1] = kit.bool(true, at)
            return eq
        }

        private fun string(s: String, at: IrElement) = IrConstImpl.string(at.startOffset, at.endOffset, ctx.irBuiltIns.stringType, s)

        private fun int(v: Int, at: IrElement) = IrConstImpl.int(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, v)

        @OptIn(InternalSymbolFinderAPI::class)
        private fun function(name: String): IrSimpleFunctionSymbol =
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("gokotlin.internal"), Name.identifier(name))).single()

        private fun helper(name: String, at: IrElement, vararg args: IrExpression): IrExpression {
            val symbol = function(name)
            val call = IrCallImpl(at.startOffset, at.endOffset, symbol.owner.returnType, symbol, 0, null, null)
            args.forEachIndexed { i, a -> call.arguments[i] = a }
            return call
        }

        companion object {
            private val SPEC = Regex("""%(\d+\$)?([-#+ 0,(<]*)(\d*)(?:\.(\d*))?([a-zA-Z%])""")
            private const val MAX_SIZE = 10_000
            private val INTEGERS = setOf("kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte")
            private val IMMUTABLE = INTEGERS + setOf("kotlin.String", "kotlin.Char", "kotlin.Boolean", "kotlin.Double", "kotlin.Float", "kotlin.UInt", "kotlin.ULong", "kotlin.UByte", "kotlin.UShort")
        }
    }
}
