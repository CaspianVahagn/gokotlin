package gokotlin.backend

import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-293 (spec 08 U6, Q704): a warning for a Kotlin `Pair` given where a key-value function of Go's `log/slog` expects a key. `log.info("m", "k" to v)` compiles (the stub member is
 * `info(msg: String, vararg args: Any?)`, Go's `...any`), but the `Pair` is one Go value (`*rt.Pair`), not a key and a value: slog logs it as `!BADKEY="(k, v)"` and `go vet` fails
 * ("should be a string or a slog.Attr"). The warning is at the `Pair`, with Go's own form (`"k", v`) and `attr("k", v)`; the build goes on.
 *
 * Only the key-value functions count: those that `go vet`'s slog analyzer checks ([KEY_VALUE], package functions, `Logger` and `Record` methods) plus the package function
 * `slog.With`, which vet leaves out but which logs the same way. Any other Go `...any` is not a key-value list: `fmt.Println("k" to 1)` prints `(k, 1)` as Kotlin does, so it is no
 * finding (option (b) of the P-293 brief, `docs/dialect.md` "Key-value logging").
 *
 * Which argument is in a key position follows slog's own reading of the list (`argsToAttr`): a Go `string` is a key and takes the next argument as its value, a `slog.Attr` is a whole
 * attribute, anything else is one `!BADKEY` value. A value whose Go form may or may not be a string or an Attr (`Any`, an interface, a nullable `String?`, a type parameter) leaves the
 * position unknown, and a `Pair` at an unknown position is not reported (no false positive: it may be the value of a key). A spread `*arrayOf(..)` is read element by element; a spread
 * of another array whose elements are `Pair`s is reported when it starts at a key position (`fun kv(vararg ps: Pair<String, Any?>) = log.info("m", *ps)`). One warning per call, at
 * the first `Pair`.
 *
 * It runs on the IR of the program's files before any lowering, like [LibraryBoundary] and [TestBoundary]: each call is seen once, where it is written (a call in an `inline`
 * function is reported at the function, not at each place it is inlined).
 */
object KeyValuePairs {
    private const val SLOG = "log/slog"

    /** Go name of the receiver type ("" for a package function) to the key-value functions: `go vet`'s list (x/tools `passes/slog`, `kvFuncs`) plus `slog.With`. */
    private val KEY_VALUE: Map<String, Set<String>> = mapOf(
        "" to setOf("Debug", "Info", "Warn", "Error", "DebugContext", "InfoContext", "WarnContext", "ErrorContext", "Log", "Group", "With"),
        "Logger" to setOf("Debug", "Info", "Warn", "Error", "DebugContext", "InfoContext", "WarnContext", "ErrorContext", "Log", "With"),
        "Record" to setOf("Add"),
    )

    /** What slog can tell about an argument from its Kotlin type. */
    enum class Arg {
        /** A Go `string` (Kotlin `String`): a key. */
        STRING,
        /** A `slog.Attr`: a whole attribute. */
        ATTR,
        /** A Kotlin `Pair` (also `Pair?`): never a key. */
        PAIR,
        /** May be a string or an Attr at run time (`Any`, an interface, `String?`, a type parameter). */
        DYNAMIC,
        /** Never a string or an Attr (a number, another class): one `!BADKEY` value at a key position. */
        OTHER,
        /** A spread of an array whose elements are not `Pair`s: an unknown number of arguments. */
        RUN,
        /** A spread of an array of `Pair`s. */
        PAIR_RUN,
    }

    private enum class Position { KEY, VALUE, UNKNOWN }

    /**
     * The index in [args] of the first `Pair` (or spread of `Pair`s) that is certainly at a key position, null when there is none. The positions are those of slog's `argsToAttr`; UNKNOWN
     * stands for "a key or a value" (after a [Arg.DYNAMIC] or a run).
     */
    fun pairAtKey(args: List<Arg>): Int? {
        var at = Position.KEY
        for ((i, a) in args.withIndex()) {
            at = when (at) {
                Position.KEY -> when (a) {
                    Arg.PAIR, Arg.PAIR_RUN -> return i
                    Arg.STRING -> Position.VALUE
                    Arg.ATTR, Arg.OTHER -> Position.KEY
                    Arg.DYNAMIC, Arg.RUN -> Position.UNKNOWN
                }
                Position.VALUE -> when (a) {
                    Arg.RUN, Arg.PAIR_RUN -> Position.UNKNOWN
                    else -> Position.KEY
                }
                // from a key or from a value: a string is a key or a value; an Attr, a Pair or another value is followed by a key either way
                Position.UNKNOWN -> when (a) {
                    Arg.STRING, Arg.DYNAMIC, Arg.RUN, Arg.PAIR_RUN -> Position.UNKNOWN
                    Arg.ATTR, Arg.PAIR, Arg.OTHER -> Position.KEY
                }
            }
        }
        return null
    }

    fun check(files: List<IrFile>, diagnostics: GoktDiagnostics) {
        for (file in files) file.acceptChildrenVoid(Scanner(file, diagnostics))
    }

    /** One argument of the `...any` (an element of a spread `arrayOf` is one too), where it is written, and whether it reaches Go in a spread (`f(xs...)`). */
    private data class Item(val arg: Arg, val at: IrElement, val spread: Boolean)

    private class Scanner(private val file: IrFile, private val diagnostics: GoktDiagnostics) : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitCall(expression: IrCall) {
            check(expression)
            super.visitCall(expression)
        }

        private fun check(c: IrCall) {
            val callee = c.symbol.owner.let { if (it.isFakeOverride) it.resolveFakeOverride() ?: it else it }
            val goName = goName(callee) ?: return
            val index = callee.parameters.indexOfFirst { it.kind == IrParameterKind.Regular && it.varargElementType != null }
            val vararg = c.arguments.getOrNull(index) as? IrVararg ?: return
            val items = ArrayList<Item>()
            for (e in vararg.elements) {
                when (e) {
                    is IrSpreadElement -> spread(e, items)
                    is IrExpression -> items += Item(kind(e), e, spread = false)
                }
            }
            val i = pairAtKey(items.map { it.arg }) ?: return
            val (arg, at, spread) = items[i]
            val offset = at.startOffset.takeIf { it >= 0 } ?: c.startOffset
            val fe = file.fileEntry
            // go vet checks the arguments of a call that has no spread (Go's `f(xs...)`), and not `slog.With`
            val vet = if (spread || goName == "slog.With") "" else " and go vet fails"
            val what = if (arg == Arg.PAIR_RUN) "the spread array holds Kotlin Pairs, and each is one value in the ...any of $goName, not a key and a value: slog logs it as !BADKEY"
                else "a Kotlin Pair is one value in the ...any of $goName, not a key and a value: slog logs it as !BADKEY$vet"
            diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(offset) + 1, fe.getColumnNumber(offset) + 1,
                "$what; pass the key and the value as two arguments (\"k\", v) or as attr(\"k\", v) of gokotlin.slog", warning = true))
        }

        /** `*arrayOf(a, b)` is its elements; another spread is a run of unknown length. */
        private fun spread(s: IrSpreadElement, into: MutableList<Item>) {
            val x = s.expression
            if (x is IrCall && x.symbol.owner.kotlinFqName.asString() == "kotlin.arrayOf") {
                val inner = x.arguments.singleOrNull() as? IrVararg
                if (inner != null) {
                    for (e in inner.elements) when (e) {
                        is IrSpreadElement -> spread(e, into)
                        is IrExpression -> into += Item(kind(e), e, spread = true)
                    }
                    return
                }
            }
            val element = ((x.type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type
            into += Item(if (element != null && isPair(element)) Arg.PAIR_RUN else Arg.RUN, x, spread = true)
        }
    }

    /** `slog.Logger.Info` for a key-value function of slog, null for any other function. */
    private fun goName(f: IrSimpleFunction): String? {
        val stub = GoStub.ofFunction(f) ?: return null
        val cls = f.parent as? IrClass
        val owner = if (f.dispatchReceiverParameter != null) cls?.let { GoStub.of(it) } ?: return null else null
        val pkg = owner?.pkg ?: stub.pkg
        if (pkg != SLOG) return null
        val recv = owner?.name.orEmpty()
        if (stub.name !in KEY_VALUE[recv].orEmpty()) return null
        return listOf("slog", recv, stub.name).filter { it.isNotEmpty() }.joinToString(".")
    }

    /** The [Arg] of [e]; an implicit cast to `Any` (or to another type that tells nothing) is looked through. */
    private fun kind(e: IrExpression): Arg {
        val k = kind(e.type)
        if (k == Arg.DYNAMIC && e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) return kind(e.argument)
        return k
    }

    private fun isPair(t: IrType): Boolean = t.classFqName?.asString() == "kotlin.Pair"

    private fun kind(t: IrType): Arg {
        if (isPair(t)) return Arg.PAIR
        val c = ((t as? IrSimpleType)?.classifier as? IrClassSymbol)?.owner ?: return Arg.DYNAMIC // a type parameter
        if (c.kind == ClassKind.INTERFACE) return Arg.DYNAMIC
        return when {
            c.kotlinFqName.asString() == "kotlin.Any" || c.kotlinFqName.asString() == "kotlin.Nothing" -> Arg.DYNAMIC
            c.kotlinFqName.asString() == "kotlin.String" -> if (t.isMarkedNullable()) Arg.DYNAMIC else Arg.STRING
            GoStub.of(c)?.let { it.pkg == SLOG && it.name == "Attr" } == true -> if (t.isMarkedNullable()) Arg.DYNAMIC else Arg.ATTR
            else -> Arg.OTHER // `null` of a nullable type is no string either
        }
    }
}
