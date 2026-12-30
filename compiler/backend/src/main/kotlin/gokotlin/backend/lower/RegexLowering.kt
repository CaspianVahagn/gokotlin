package gokotlin.backend.lower

import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationBase
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-515 (ADR-0062), before every inliner:
 * - a constant pattern is checked ([RegexPattern]) and, with no option or one, compiled once (`regex.Constant`);
 * - `m.range` of a match or a group is `first..last`, so that all a range written at the call can do works with it (`s.substring(m.range)`);
 * - `find` / `findAll` with a start index, `matchAt`, `matchesAt` and `==` of two groups are diagnostics.
 */
class RegexLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val rewriter = Rewriter(ctx)
        for (file in module.files) {
            rewriter.enter(file)
            file.transformChildrenVoid(rewriter)
        }
    }

    private class Rewriter(private val ctx: GoktContext) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)
        private var file: IrFile? = null
        private var parent: IrDeclarationParent? = null

        fun enter(declaration: IrFile) {
            file = declaration
            parent = declaration
        }

        override fun visitDeclaration(declaration: IrDeclarationBase): IrStatement {
            val saved = parent
            if (declaration is IrDeclarationParent) parent = declaration
            try { return super.visitDeclaration(declaration) } finally { parent = saved }
        }

        private fun unsupported(at: IrElement, message: String) {
            val fe = file!!.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1, "unsupported: $message"))
        }

        /** The name of the function [f] with its class or package, for the ones of `kotlin.text`. */
        private fun textName(f: IrFunction): String? {
            val name = f.kotlinFqName.asString()
            return if (name.startsWith("kotlin.text.")) name.removePrefix("kotlin.text.") else null
        }

        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.symbol.owner.parent.let { it !is org.jetbrains.kotlin.ir.declarations.IrClass || it.kotlinFqName.asString() != "kotlin.text.Regex" }) return expression
            return construction(expression, expression.arguments.getOrNull(0), expression.arguments.getOrNull(1), fixed = false) ?: expression
        }

        override fun visitCall(expression: IrCall): IrExpression {
            val f = expression.symbol.owner
            // `m.range.first`: before the range itself is rewritten, so that the match is evaluated once
            bound(expression)?.let { return it }
            expression.transformChildrenVoid(this)
            // a MatchGroup is a data class on the JVM; its Go value is a pointer, which `==` would compare
            if (expression.symbol == ctx.irBuiltIns.eqeqSymbol && expression.arguments.all { it?.type?.classFqName?.asString() == "kotlin.text.MatchGroup" })
                unsupported(expression, "== of two MatchGroup: compare their `value` and `range.first`")
            val property = f.correspondingPropertySymbol?.owner
            if (property?.name?.asString() == "range") rangeOwner(expression)?.let { return range(expression, it) }
            val name = textName(f) ?: return expression
            when (name) {
                "toRegex" -> return construction(expression, expression.arguments.getOrNull(0), expression.arguments.getOrNull(1), fixed = false) ?: expression
                "Regex.Companion.fromLiteral" -> return expression
                "Regex.matchAt", "Regex.matchesAt" -> unsupported(expression, "Regex.${f.name}: Go has no search from an index that keeps the meaning of `^` and `\\b`; use find or findAll")
                "Regex.find", "Regex.findAll" -> if (expression.arguments.size > 2)
                    unsupported(expression, "Regex.${f.name} with a startIndex: Go has no search from an index that keeps the meaning of `^` and `\\b`; use findAll and skip the matches before it")
            }
            return expression
        }

        /** Checks a constant pattern and, when its options are a single constant one or none, compiles it once. */
        private fun construction(call: IrFunctionAccessExpression, pattern: IrExpression?, option: IrExpression?, fixed: Boolean): IrExpression? {
            val text = pattern?.let { constantString(it) } ?: return null
            val optionName = option?.let { optionName(it) }
            if (option == null || optionName != null && optionName != "LITERAL" || isSetWithoutLiteral(option)) {
                RegexPattern.problem(text)?.let { unsupported(call, "bad pattern `$text`: $it"); return null }
            }
            if (option != null && optionName == null) return null
            val symbol = function(if (option == null) "regexConstant" else "regexConstantOption")
            val constant = IrCallImpl(call.startOffset, call.endOffset, call.type, symbol, 0, null, null)
            constant.arguments[0] = pattern
            if (option != null) constant.arguments[1] = option
            return constant
        }

        private fun constantString(e: IrExpression): String? = if (e is IrConst) e.value as? String else if (isConstRead(e)) GoConstants.of(e)?.value as? String else null

        private fun optionName(e: IrExpression): String? =
            (e as? IrGetEnumValue)?.takeIf { it.type.classFqName?.asString() == "kotlin.text.RegexOption" }?.symbol?.owner?.name?.asString()

        /** `setOf(A, B)` of constant options, none of them LITERAL. */
        private fun isSetWithoutLiteral(e: IrExpression): Boolean {
            val call = e as? IrCall ?: return false
            if (call.symbol.owner.name.asString() != "setOf") return false
            val elements = call.arguments.flatMap { (it as? IrVararg)?.elements ?: listOfNotNull(it) }
            return elements.all { element -> (element as? IrExpression)?.let { optionName(it) }.let { it != null && it != "LITERAL" } }
        }

        /** "regexFirst" / "regexGroupFirst" prefix for the class whose `range` [call] reads, or null. */
        private fun rangeOwner(call: IrCall): String? {
            val property = call.symbol.owner.correspondingPropertySymbol?.owner ?: return null
            if (property.name.asString() != "range") return null
            return when ((property.parent as? org.jetbrains.kotlin.ir.declarations.IrClass)?.kotlinFqName?.asString()) {
                "kotlin.text.MatchResult" -> "regex"
                "kotlin.text.MatchGroup" -> "regexGroup"
                else -> null
            }
        }

        private fun bound(expression: IrCall): IrExpression? {
            val property = expression.symbol.owner.correspondingPropertySymbol?.owner?.name?.asString() ?: return null
            val suffix = when (property) { "first", "start" -> "First"; "last", "endInclusive" -> "Last"; else -> return null }
            val range = expression.arguments.singleOrNull() as? IrCall ?: return null
            val prefix = rangeOwner(range) ?: return null
            range.transformChildrenVoid(this)
            return helper(prefix + suffix, expression, range.arguments[0]!!)
        }

        /** `m.range` as `first..last`; a receiver that runs something is evaluated once, before. */
        private fun range(call: IrCall, prefix: String): IrExpression {
            var receiver = call.arguments[0]!!
            var temp: IrVariable? = null
            val cast = receiver as? IrTypeOperatorCall // the smart cast of a match that may be null
            if (!kit.isStable(if (cast?.operator == IrTypeOperator.IMPLICIT_CAST) cast.argument else receiver)) {
                temp = buildVariable(parent, receiver.startOffset, receiver.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), receiver.type, isVar = false)
                temp.initializer = receiver
                receiver = kit.read(temp, receiver)
            }
            val rangeTo = rangeTo()
            val range = IrCallImpl(call.startOffset, call.endOffset, call.type, rangeTo, 0, null, null)
            range.arguments[0] = helper(prefix + "First", call, receiver)
            range.arguments[1] = helper(prefix + "Last", call, receiver.deepCopyWithSymbols(parent))
            return if (temp == null) range else IrBlockImpl(call.startOffset, call.endOffset, call.type, null, listOf(temp, range))
        }

        private fun rangeTo(): IrSimpleFunctionSymbol = ctx.irBuiltIns.intClass.owner.declarations.filterIsInstance<org.jetbrains.kotlin.ir.declarations.IrSimpleFunction>().single {
            it.name.asString() == "rangeTo" && it.parameters.last().type.classFqName?.asString() == "kotlin.Int"
        }.symbol

        @OptIn(InternalSymbolFinderAPI::class)
        private fun function(name: String): IrSimpleFunctionSymbol =
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("gokotlin.internal"), Name.identifier(name))).single()

        private fun helper(name: String, at: IrElement, argument: IrExpression): IrExpression {
            val symbol = function(name)
            val call = IrCallImpl(at.startOffset, at.endOffset, symbol.owner.returnType, symbol, 0, null, null)
            call.arguments[0] = argument
            return call
        }
    }
}

/**
 * What Kotlin/JVM patterns have that Go's regexp (RE2) lacks, or reads differently without an error (ADR-0062). `rt/regex/pattern.go` is the same
 * scanner for patterns made at run time; `rt/regex/testdata/patterns.tsv` holds the test cases of both.
 */
object RegexPattern {
    private val BRACES = Regex("""\{\d+(,\d*)?}""")

    /** The first construct of [pattern] that is rejected, or null. */
    fun problem(pattern: String): String? {
        var inClass = false
        var quantified = false
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            val after = quantified
            quantified = false
            if (c == '\\') {
                if (i + 1 == pattern.length) return null
                val e = pattern[i + 1]
                when {
                    e == 'Q' && !inClass -> {
                        val end = pattern.indexOf("\\E", i + 2)
                        if (end < 0) return null
                        i = end + 2
                        continue
                    }
                    e in '1'..'9' -> return "`\\$e` is a back reference, which Go's regexp (RE2) does not have"
                    e == 'k' -> return "`\\k` is a back reference, which Go's regexp (RE2) does not have"
                    e == '0' -> return "`\\0` is an octal escape, which Go reads differently: write `\\x41`"
                    e == 'v' -> return "`\\v` is a vertical tab in Go and a class of line breaks on the JVM: write `\\x0B` or `[\\n\\x0B\\f\\r]`"
                    e == 'b' && pattern.startsWith("\\b{", i) -> return "`\\b{` is a boundary of the JVM, which Go reads differently"
                    e in "GZRXhHVuec" -> return "`\\$e` is not in Go's regexp (RE2)"
                }
                i += 2
                continue
            }
            if (inClass) {
                when {
                    c == ']' -> inClass = false
                    c == '[' -> return "a class inside a class is read as ordinary characters by Go (`[a-z[0-9]]`, `[[:alpha:]]`): write one class"
                    pattern.startsWith("&&", i) -> return "`&&` (intersection of classes) is read as ordinary characters by Go: write the class without it"
                }
                i++
                continue
            }
            when (c) {
                '[' -> {
                    inClass = true
                    // a `^` and a `]` that come first belong to the class
                    if (pattern.getOrNull(i + 1) == '^') i++
                    if (pattern.getOrNull(i + 1) == ']') i++
                }
                '(' -> {
                    groupProblem(pattern.substring(i))?.let { return it }
                    if (pattern.startsWith("(?", i)) i++
                }
                '*', '+', '?' -> if (after) {
                    if (c == '+') return "a possessive quantifier (`*+`, `++`, `?+`) is not in Go's regexp (RE2)"
                    // `*?` is the lazy form
                } else quantified = true
                '{' -> BRACES.matchAt(pattern, i)?.let {
                    i = it.range.last
                    quantified = true
                }
            }
            i++
        }
        return null
    }

    private fun groupProblem(s: String): String? {
        when {
            s.startsWith("(?=") || s.startsWith("(?!") -> return "`${s.take(3)}` is a lookahead, which Go's regexp (RE2) does not have"
            s.startsWith("(?<=") || s.startsWith("(?<!") -> return "`${s.take(4)}` is a lookbehind, which Go's regexp (RE2) does not have"
            s.startsWith("(?>") -> return "`(?>` is an atomic group, which Go's regexp (RE2) does not have"
            !s.startsWith("(?") -> return null
        }
        for (flag in s.drop(2)) {
            when (flag) {
                'i', 'm', 's', '-' -> continue
                'U' -> return "`(?U)` swaps greedy and lazy in Go and means Unicode classes on the JVM"
                'd', 'u', 'x' -> return "the flag `$flag` is not in Go's regexp (RE2)"
                else -> return null
            }
        }
        return null
    }
}
