package gokotlin.backend.codegen

import gokotlin.goast.BINARY_PRECEDENCE
import gokotlin.goast.BasicLit
import gokotlin.goast.Call
import gokotlin.goast.CompositeLit
import gokotlin.goast.Conversion
import gokotlin.goast.GoExpr
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.ImportRegistry
import gokotlin.goast.Index
import gokotlin.goast.KeyValue
import gokotlin.goast.LitKind
import gokotlin.goast.Paren
import gokotlin.goast.Selector
import gokotlin.goast.Slice
import gokotlin.goast.SourcePos
import gokotlin.goast.Star
import gokotlin.goast.TypeExpr
import gokotlin.goast.UNARY_OPS
import gokotlin.goast.Unary
import gokotlin.goast.Binary

/** A `@GoIntrinsic` template that cannot be expanded (malformed, or an argument it needs is missing); the caller reports it as a diagnostic. */
class IntrinsicException(message: String) : Exception(message)

/**
 * S2-06: the parsed form of one `@GoIntrinsic(target, into)` annotation (see `stdlib/README.md#goIntrinsic` for the template language).
 *
 * [target] is a Go expression; [into] (when not null) makes the call the statement `into = target`; [statement] marks a Go call statement
 * without a value (`delete(m, k)`). A target that is only a (qualified)
 * function name is a call with all arguments (`fmt.Println` is `fmt.Println($*)`).
 */
class IntrinsicSpec(target: String, val into: String?, val statement: Boolean = false, val refTarget: String? = null, val unorderedTarget: String? = null, val unitTarget: String? = null, val equalsTarget: String? = null, val scalarTarget: String? = null) {
    // `ctx` alone is the context of the calling suspend function (a value, `goContext()` of P-34), not a function to call
    val target: String = if (target != "ctx" && FUNCTION_NAME.matches(target)) "$target($*)" else target

    /** The placeholders in the order Go evaluates them (the assigned place first); -1 stands for `$*` (every argument, in order). */
    val holeOrder: List<Int> by lazy {
        val out = ArrayList<Int>()
        for (text in listOfNotNull(into, this.target)) for (t in IntrinsicLexer.lex(text)) {
            when (t) {
                is Tok.Hole -> out += t.n
                is Tok.HoleAll -> out += -1
                else -> {}
            }
        }
        out
    }

    /** How many times argument [n] (of [argCount]) is written by the template. */
    fun uses(n: Int, argCount: Int): Int = holeOrder.count { it == n || it == -1 && n < argCount }

    /** True when the arguments are written in call order (so evaluation order of the Kotlin call is kept without temporaries). */
    fun inCallOrder(argCount: Int): Boolean {
        val expanded = holeOrder.flatMap { if (it == -1) (0 until argCount).toList() else listOf(it) }
        return expanded.zipWithNext().all { (a, b) -> a <= b }
    }

    /** Placeholders that name an argument beyond the [argCount] the call has. */
    fun missing(argCount: Int): Int? = holeOrder.firstOrNull { it >= argCount }

    /** The spec to use when the call's result is a nullable class reference or interface (see `GoIntrinsic.refTarget`): [refTarget] as the target. */
    fun forReference(): IntrinsicSpec = if (refTarget == null) this else IntrinsicSpec(refTarget, into, statement)

    /** The spec to use when the first type argument has no Go order (see `GoIntrinsic.unorderedTarget`): [unorderedTarget] as the target. */
    fun forUnordered(): IntrinsicSpec = if (unorderedTarget == null) this else IntrinsicSpec(unorderedTarget, into, statement)

    /** The spec to use when the first type argument is `Unit` (see `GoIntrinsic.unitTarget`): [unitTarget] as the target. */
    fun forUnit(): IntrinsicSpec = if (unitTarget == null) this else IntrinsicSpec(unitTarget, into, statement)

    /** The spec to use when the elements of the receiver do not compare with Go's `==` (see `GoIntrinsic.equalsTarget`, P-176): [equalsTarget] as the target. */
    fun forEquals(): IntrinsicSpec = if (equalsTarget == null) this else IntrinsicSpec(equalsTarget, into, statement)

    /** The spec to use when the elements of the receiver hold no pointer (see `GoIntrinsic.scalarTarget`, P-477): [scalarTarget] as the target. */
    fun forScalar(): IntrinsicSpec = if (scalarTarget == null) this else IntrinsicSpec(scalarTarget, into, statement)

    val isStatement: Boolean get() = into != null || statement

    /**
     * P-275: true when every Go form of this intrinsic (the target and each alternative target) is an expression that runs no code of its own: operators,
     * an index, a field, a composite literal, the built-ins `len` / `cap` / `make` / `new` / `min` / `max` and conversions to a predeclared type, but no call
     * of a function, a method or a function value and no receive. The expression lowering counts such a call as no call (a read next to it keeps its place).
     * A `(` after a name, a placeholder, `)` or `]` is a call, so a conversion to any other type or a generic instantiation counts as one: a call too many,
     * never one too few.
     */
    val isCallFree: Boolean by lazy {
        !isStatement && listOfNotNull(target, refTarget, unorderedTarget, unitTarget, equalsTarget, scalarTarget).all { form ->
            val toks = runCatching { IntrinsicLexer.lex(if (form != "ctx" && FUNCTION_NAME.matches(form)) "$form(\$*)" else form) }.getOrNull() ?: return@all false
            toks.withIndex().none { (i, t) ->
                (t is Tok.Op && t.text == "<-") || (t is Tok.Op && t.text == "(" && i > 0 && toks[i - 1].let { b ->
                    (b is Tok.Ident && (b.text !in CALL_FREE_NAMES || (i > 1 && toks[i - 2].let { q -> q is Tok.Op && q.text == "." }))) || b is Tok.Hole || b is Tok.HoleAll || b is Tok.HoleResult || b is Tok.HoleType || b is Tok.Path ||
                        (b is Tok.Op && (b.text == ")" || b.text == "]"))
                })
            }
        }
    }

    /**
     * P-543: true when every Go form of this intrinsic only makes a value of the arguments and cannot fail: operators but the division, `len`, a literal, and calls of the functions of
     * [TOTAL_FUNCTIONS]. No index or slice, no dereference, no field or variable of a Go package.
     */
    val isTotal: Boolean by lazy {
        !isStatement && listOfNotNull(target, refTarget, unorderedTarget, unitTarget, equalsTarget, scalarTarget).all { form ->
            val toks = runCatching { IntrinsicLexer.lex(if (form != "ctx" && FUNCTION_NAME.matches(form)) "$form(\$*)" else form) }.getOrNull() ?: return@all false
            fun op(i: Int, text: String) = (toks.getOrNull(i) as? Tok.Op)?.text == text
            toks.withIndex().all { (i, t) ->
                val before = toks.getOrNull(i - 1)
                when {
                    t is Tok.Ident && t.text == "ctx" -> false
                    t is Tok.Ident && op(i - 1, ".") -> {
                        val pkg = when (val p = toks.getOrNull(i - 2)) { is Tok.Path -> p.path.substringAfterLast('/'); is Tok.Ident -> p.text; else -> null }
                        op(i + 1, "(") && "$pkg.${t.text}" in TOTAL_FUNCTIONS
                    }
                    t is Tok.Ident -> op(i + 1, ".") || t.text in TOTAL_NAMES
                    t !is Tok.Op -> true
                    t.text == "(" -> before == null || before is Tok.Op && before.text != ")" && before.text != "]" || before is Tok.Ident
                    // `[]T{...}` is a literal, `$0[$1]` an index
                    t.text == "[" -> op(i + 1, "]")
                    t.text == "*" || t.text == "&" -> before != null && before !is Tok.Op
                    else -> t.text !in PARTIAL_OPS
                }
            }
        }
    }

    /** P-875: no Go form of this intrinsic can throw, whatever its arguments are: more than [isTotal], also what makes, changes or reads a collection or an object of `rt`. */
    val neverFails: Boolean by lazy { harmless(emptySet()) }

    /** P-875: [neverFails] when its `Int` arguments are not negative: `make([]int, n)`, a check of a size. */
    val neverFailsOfSize: Boolean by lazy { harmless(SIZED_FUNCTIONS) }

    /** P-875: [neverFails] when what is indexed is a Go map, a map or a set: `$0[$1] = $2`. */
    val neverFailsOnMap: Boolean by lazy { harmless(emptySet(), ofMap = true) }

    private fun harmless(sized: Set<String>, ofMap: Boolean = false): Boolean = listOfNotNull(target, into, refTarget, unorderedTarget, unitTarget, equalsTarget, scalarTarget).all { form ->
        val toks = runCatching { IntrinsicLexer.lex(if (form != "ctx" && FUNCTION_NAME.matches(form)) "$form(\$*)" else form) }.getOrNull() ?: return@all false
        fun op(i: Int, text: String) = (toks.getOrNull(i) as? Tok.Op)?.text == text
        /** The `]` of the `[` at [i]. */
        fun end(i: Int): Int { var depth = 0; for (k in i until toks.size) { if (op(k, "[")) depth++ else if (op(k, "]") && --depth == 0) return k }; return toks.size }
        toks.withIndex().all { (i, t) ->
            val before = toks.getOrNull(i - 1)
            when {
                t is Tok.Ident && op(i - 1, ".") -> {
                    val of = toks.getOrNull(i - 2)
                    val called = op(i + 1, "(") || op(i + 1, "[") && op(end(i + 1) + 1, "(")
                    val name = when (of) { is Tok.Path -> of.path.substringAfterLast('/'); is Tok.Ident -> of.text; else -> null }?.let { "$it.${t.text}" }
                    if (name == null) !called || t.text in HARMLESS_METHODS else !called || name in TOTAL_FUNCTIONS || name in HARMLESS_FUNCTIONS || name in sized || EXCEPTION.matches(name)
                }
                // the field of a literal `Pair{First: $0}`; `make([]int, 0, n)` of lengths, `make(map[K]V)`
                t is Tok.Ident -> op(i + 1, ".") || op(i + 1, ":") || t.text in TOTAL_NAMES || t.text == "new" || t.text == "clear" || t.text == "delete" || t.text == "struct" || t.text == "map" ||
                    t.text == "make" && (sized.isNotEmpty() || !op(i + 3, ",") || (toks.getOrNull(i + 4) as? Tok.Num)?.text == "0")
                t !is Tok.Op -> true
                t.text == "(" -> before == null || before is Tok.Op && before.text != ")" || before is Tok.Ident
                // `[]T{...}` is a literal, `rt.LinkedSetOf[T]()` an instance, `$0[$1]` an index
                t.text == "[" -> op(i + 1, "]") || before is Tok.Ident || ofMap
                t.text == "*" -> before != null && before !is Tok.Op || (toks.getOrNull(i + 1) as? Tok.Ident)?.text == "new"
                else -> t.text !in PARTIAL_OPS
            }
        }
    }

    /**
     * P-644 (GG-003): the package and the name of the Go function that this intrinsic is, when a call of it with [argCount] arguments is `math.Sqrt($0)`: one function of
     * [PLAIN_PACKAGES], with every argument once and in order. Null for any other form (a conversion, an operator, another target for some types).
     */
    fun goFunction(argCount: Int): Pair<String, String>? {
        if (isStatement || listOfNotNull(refTarget, unorderedTarget, unitTarget, equalsTarget, scalarTarget).isNotEmpty()) return null
        val toks = runCatching { IntrinsicLexer.lex(target) }.getOrNull()?.filter { it != Tok.Eof } ?: return null
        fun op(i: Int, text: String) = (toks.getOrNull(i) as? Tok.Op)?.text == text
        val path = when (val p = toks.firstOrNull()) { is Tok.Path -> p.path; is Tok.Ident -> p.text; else -> return null }
        val name = (toks.getOrNull(2) as? Tok.Ident)?.text ?: return null
        // `math . Sqrt (`, then `$0 , $1 )`
        if (path !in PLAIN_PACKAGES || !op(1, ".") || !op(3, "(") || toks.size != 4 + maxOf(2 * argCount, 1) || !op(toks.size - 1, ")")) return null
        for (i in 0 until argCount) if ((toks[4 + 2 * i] as? Tok.Hole)?.n != i || i > 0 && !op(3 + 2 * i, ",")) return null
        return path to name
    }

    override fun toString(): String = if (into == null) target else "$into = $target"

    private companion object {
        /** Packages of Go whose functions have no type parameters, so that a function is a value without more. */
        val PLAIN_PACKAGES: Set<String> = linkedSetOf("math", "strings", "unicode", "unicode/utf8")

        /** The operators of a template that may fail (a division by zero, a negative shift), and a receive. */
        val PARTIAL_OPS = setOf("/", "%", "<<", ">>", "<-")

        /** The built-ins and predeclared types whose `name(...)` cannot fail, and the constants (`append` to a new literal copies a list). */
        val TOTAL_NAMES: Set<String> = linkedSetOf(
            "len", "append", "min", "max", "nil", "true", "false",
            "bool", "string", "byte", "rune", "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "float32", "float64",
        )

        /** Functions of Go and `rt` that compute a value of strings and numbers, for every argument, and do nothing else. A function that may panic is not in the list. */
        val TOTAL_FUNCTIONS: Set<String> = linkedSetOf<String>().apply {
            fun add(pkg: String, names: String) { for (n in names.split(' ')) add("$pkg.$n") }
            add("strings", "HasPrefix HasSuffix Contains ContainsRune ContainsAny Index IndexRune IndexByte LastIndex ToUpper ToLower Trim TrimLeft TrimRight TrimPrefix TrimSuffix TrimSpace Replace ReplaceAll Split Join EqualFold")
            add("strconv", "Itoa FormatBool")
            add("unicode", "ToUpper ToTitle ToLower IsUpper IsLower IsLetter IsDigit IsControl")
            add("utf8", "RuneCountInString")
            add("math", "Abs Ceil Floor RoundToEven Sqrt Pow Exp Log Log2 Log10 Hypot Sin Cos Tan Asin Acos Atan Atan2 Sinh Cosh Tanh Asinh Acosh Atanh IsNaN IsInf Inf NaN Float64bits Float64frombits Float32bits Float32frombits")
            add("strutil", "LastChar Trim TrimStart TrimEnd IsWhitespace IsBlank IsNotBlank Lines EqualIgnoreCase HasPrefixIgnoreCase HasSuffixIgnoreCase LastIndexIgnoreCase ContainsIgnoreCase ReplaceIgnoreCase " +
                "EqualsOrNil LastIndex AtoiOrNil ParseInt64OrNil ParseUint64OrNil ParseFloatOrNil ParseFloat32OrNil ParseBoolStrictOrNil TrimIndent PrependIndent UTF16Length")
            add("rt", "FormatDouble FormatFloat HashInt HashString HashDouble")
        }

        /** P-875: functions of Go and `rt`, besides [TOTAL_FUNCTIONS], that never panic. One that is not in the list makes a companion start at its first use: too careful, never wrong. */
        val HARMLESS_FUNCTIONS: Set<String> = linkedSetOf<String>().apply {
            fun add(pkg: String, names: String) { for (n in names.split(' ')) add("$pkg.$n") }
            add("rt", "LinkedMapOf LinkedSetOf NewArrayDeque NewLazy NewLazyUnsynchronized LazyOf NewFlow NewGrouping NewRandom NewMutexLocked NewAutoCloseable Ptr ResultSuccess ResultFailure " +
                "Entries Keys Values EntriesPlus EntriesMinus EntriesIntersect Sorted SortedOrdered SortedDescendingOrdered SortedKeys HasKey Lookup GetOrDefault EncodeToByteArray DecodeToString " +
                "SeqMap SeqMapIndexed SeqFilter SeqFilterNot SeqFlatMap SeqFlatMapIterable SeqFlatMapSet SeqFlatMapSlice SeqFlatten SeqConcat SeqPlus SeqOfBlock SeqOfIterable SeqOfMap SeqOfSet " +
                "SeqOnEach SeqNever SeqWithIndex SeqZip SeqZipWith SeqTakeWhile SeqDropWhile RangeCap RangeLen UntilLen UntilFirst UntilLast UntilFirstChar UntilLastChar ProgressionLast ReversedArray " +
                "CountOneBits CountLeadingZeroBits CountTrailingZeroBits TakeHighestOneBit TakeLowestOneBit WidenList Bytes UnsafeString UnsafeBytes")
            add("strutil", "NewBuilder Bytes Strings Reverse Replace SplitAny SplitAnyRunes IndexFrom LastIndexFrom IndexIgnoreCaseFrom CommonPrefix CommonSuffix DigitToIntOrNil ReplaceIndent ParseInt8OrNil ParseInt16OrNil ParseUint8OrNil ParseUint16OrNil ParseUintOrNil")
            add("regex", "Escape EscapeReplacement")
            // the size that it is given is one of a collection: `ensureCapacity`
            add("slices", "Grow Clone Contains Index Equal Reverse Sort Values SortStableFunc DeleteFunc")
            add("maps", "Clone Keys")
            add("math", "Cbrt Trunc Expm1 Log1p Copysign")
            add("strconv", "FormatInt")
        }

        /** P-875: functions that fail for a negative size or count only. */
        val SIZED_FUNCTIONS: Set<String> = setOf(
            "rt.CheckElementCount", "rt.CheckInitialCapacity", "rt.CheckCapacity", "rt.CheckRepeatCount", "rt.CheckCharCount", "rt.NewByteBuilder", "rt.NewArrayDequeWithCapacity", "rt.Resize",
            "strutil.NewBuilderCapacity", "strutil.PadStart", "strutil.PadEnd", "strutil.Take", "strutil.TakeLast", "strutil.Drop", "strutil.DropLast", "strings.Repeat", "rt.SeqTake", "rt.SeqDrop",
        )

        /** P-875: methods of the objects of `rt` and of a `strings.Builder` that never panic. */
        val HARMLESS_METHODS: Set<String> = setOf(
            "Len", "Copy", "Has", "Set", "Put", "Add", "AddFirst", "AddLast", "Clear", "String", "WriteString", "WriteRune", "AppendByte", "AppendBytes", "AppendString", "Bytes", "Pattern", "Options",
            "KeyView", "ValueView", "EntryView", "IndexOf", "Lookup", "GetOrDefault", "IsInitialized", "IsFailure", "Exception", "Message", "Cause", "Int", "Long", "Double", "Bool", "Float",
        )

        /** Making an exception of the stdlib is no failure. */
        val EXCEPTION = Regex("rt\\.New\\w*(Exception|Error|Throwable)(Cause|Default)?")

        /** `fmt.Println`, `` `math/rand`.Intn ``: a function name alone means a call with all the arguments. */
        val FUNCTION_NAME = Regex("[`\\w/]+(\\.\\w+)*")

        /** The built-ins and predeclared types whose `name(...)` in a template runs no code (P-275, [isCallFree]). */
        val CALL_FREE_NAMES: Set<String> = linkedSetOf(
            "len", "cap", "make", "new", "min", "max",
            "bool", "string", "byte", "rune", "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "float32", "float64",
        )
    }
}

/** What the template stands for at one call site; the caller supplies the Go form of the arguments and types. */
interface IntrinsicHoles {
    val argCount: Int

    /** The Go expressions of argument [n]; a `vararg` parameter yields one per element (a `Pair` element of a map literal yields one `k: v`). */
    fun args(n: Int): List<GoExpr>

    /**
     * P-393 (Q940), P-394 (Q945): the Go expressions of argument [n] where the template passes it to a function of a Go package (`slices.Insert(x, 0, $2)`,
     * `rt.GetOrDefault(m, $1, $2)`), which may infer a type parameter from it: Go infers no interface from a typed `int64(3)`, a `Long` local or a `*Circle`, so a
     * value of another Go type than the interface its element is (`MutableList<Any>`, `MutableList<Shape>`) is converted there (`any(l)`, `Shape(c)`). A builtin
     * (`append`), an index (`$0[$1] = $2`), a method, or a function whose parameter is `any` itself ([ANY_PARAMETER_FUNCTIONS]) takes [args] as they are.
     */
    fun packageCallArgs(n: Int): List<GoExpr> = args(n)

    /**
     * P-308: the `vararg` argument [n] as one Go slice when it has a spread (`*xs`), else null, for the last argument of a builtin `append(...)` (`append(x, xs...)`) or, P-871, of
     * another Go function (`rt.LinkedSetOf[string](xs...)`): neither keeps a hold of the slice, so a single spread is the array as it is, no copy of its own.
     */
    fun spread(n: Int): GoExpr? = null

    /** P-871: the `vararg` argument [n] when it has a spread, as the slice that stands for the literal `[]T{$n}` of a template (`listOf(*xs)`), else null. */
    fun spreadLiteral(n: Int): GoExpr? = null

    /** P-479: what Go knows the key or element [e] of a literal as, when it is a constant there (`ONE`, `1`, an enum entry): Go rejects the same one twice. */
    fun constantKey(e: GoExpr): String? = null

    /** `$R`: the Go type of the call's result. */
    fun resultType(): GoType

    /** `$Tn`: the Go type of type argument [n]. */
    fun typeArg(n: Int): GoType
}

class Expansion(val value: GoExpr, val place: GoExpr?)

/** Expands [IntrinsicSpec] templates into Go AST: a small Go expression parser whose placeholders are replaced while it parses. */
object IntrinsicCodegen {
    /** True when the entry of a literal with the value [v] can be dropped: a literal, a name or an empty literal, nothing that runs. */
    fun isPlainValue(v: GoExpr): Boolean = v is BasicLit || v is Ident || v is CompositeLit && v.elts.isEmpty()

    fun expand(spec: IntrinsicSpec, holes: IntrinsicHoles, imports: ImportRegistry, pos: SourcePos?): Expansion {
        spec.missing(holes.argCount)?.let { throw IntrinsicException("template '$spec' uses \$$it but the call has ${holes.argCount} arguments") }
        val place = spec.into?.let { TemplateParser(it, holes, imports, pos).parseAll() }
        return Expansion(TemplateParser(spec.target, holes, imports, pos).parseAll(), place)
    }

    /**
     * The slice inside the new box [g] of a `MutableList` (ADR-0004), where the slice itself is wanted (a list that stays a bare slice, a Go slice field): `&[]T{...}`, or
     * the `rt.Ptr(f(x))` that a template's `&f(x)` is (P-197; [rt] is the file's qualifier of the runtime package). `*rt.Ptr(v)` is `v`, so this is never a change of
     * meaning. Null for any other expression.
     */
    fun boxedSlice(g: GoExpr, rt: String): GoExpr? = when {
        g is Unary && g.op == "&" -> g.x
        g is Call && g.args.size == 1 && !g.ellipsis && g.targs.isEmpty() && (g.fn as? Selector)?.let { it.sel == "Ptr" && (it.x as? Ident)?.name == rt } == true -> g.args[0]
        else -> null
    }
}

internal sealed interface Tok {
    data class Ident(val text: String) : Tok
    data class Num(val text: String) : Tok
    data class Str(val text: String) : Tok
    data class Chr(val text: String) : Tok
    data class Path(val path: String) : Tok
    data class Hole(val n: Int) : Tok
    data object HoleAll : Tok
    data object HoleResult : Tok
    data class HoleType(val n: Int) : Tok
    data class Op(val text: String) : Tok
    data object Eof : Tok
}

internal object IntrinsicLexer {
    private val OPS3 = listOf("...")
    private val OPS2 = listOf("&&", "||", "==", "!=", "<=", ">=", "<<", ">>", "&^", "<-")

    fun lex(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c == '$' -> {
                    i++
                    when {
                        i < s.length && s[i] == '*' -> { out += Tok.HoleAll; i++ }
                        i < s.length && s[i] == 'R' -> { out += Tok.HoleResult; i++ }
                        i < s.length && s[i] == 'T' && i + 1 < s.length && s[i + 1].isDigit() -> {
                            val start = ++i
                            while (i < s.length && s[i].isDigit()) i++
                            out += Tok.HoleType(s.substring(start, i).toInt())
                        }
                        i < s.length && s[i].isDigit() -> {
                            val start = i
                            while (i < s.length && s[i].isDigit()) i++
                            out += Tok.Hole(s.substring(start, i).toInt())
                        }
                        else -> throw IntrinsicException("bad placeholder in template '$s'")
                    }
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
                    out += Tok.Ident(s.substring(start, i))
                }
                c.isDigit() -> {
                    val start = i
                    while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '.' && i + 1 < s.length && s[i + 1].isDigit())) i++
                    out += Tok.Num(s.substring(start, i))
                }
                c == '"' || c == '\'' -> {
                    val start = i++
                    while (i < s.length && s[i] != c) { if (s[i] == '\\') i++; i++ }
                    if (i >= s.length) throw IntrinsicException("unterminated literal in template '$s'")
                    i++
                    val text = s.substring(start, i)
                    out += if (c == '"') Tok.Str(text) else Tok.Chr(text)
                }
                c == '`' -> {
                    val end = s.indexOf('`', i + 1)
                    if (end < 0) throw IntrinsicException("unterminated import path in template '$s'")
                    out += Tok.Path(s.substring(i + 1, end))
                    i = end + 1
                }
                else -> {
                    val op = OPS3.firstOrNull { s.startsWith(it, i) } ?: OPS2.firstOrNull { s.startsWith(it, i) } ?: c.toString()
                    if (op.length == 1 && op[0] !in "+-*/%&|^<>=!()[]{},.:") throw IntrinsicException("unexpected '$c' in template '$s'")
                    out += Tok.Op(op)
                    i += op.length
                }
            }
        }
        out += Tok.Eof
        return out
    }
}

/**
 * P-394 (Q945): the functions of a Go package that templates call whose element parameter is `any` itself, not a type parameter (`rt.ListContains[E any](xs []E, x any)`,
 * the equality of `==`): Go infers nothing from the value given there, so [IntrinsicHoles.packageCallArgs] does not convert it (`rt.ListContains(xs, l)`, not
 * `rt.ListContains(xs, any(l))`). A function missing here costs a conversion, never a build; IntrinsicPackageCallTest checks the signatures in `rt`.
 */
internal val ANY_PARAMETER_FUNCTIONS: Set<Pair<String, String>> =
    listOf("ListContains", "ListIndexOf", "ListLastIndexOf", "ListContainsNulls", "ListIndexOfNulls", "ListLastIndexOfNulls").map { Templates.RT to it }.toSet()

private class TemplateParser(
    private val text: String,
    private val holes: IntrinsicHoles,
    private val imports: ImportRegistry,
    private val pos: SourcePos?,
) {
    private val toks = IntrinsicLexer.lex(text)
    private var i = 0

    /**
     * P-393: the `pkg.Name` selectors that [primary] read (by identity): a call of one of them passes its holes as [IntrinsicHoles.packageCallArgs]; P-394: not one of
     * [ANY_PARAMETER_FUNCTIONS], which infer nothing from the value they compare.
     */
    private val packageFunctions: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    private fun packageFunction(path: String, name: String): Selector =
        Selector(Ident(imports.use(path), pos), name, pos).also { if ((path to name) !in ANY_PARAMETER_FUNCTIONS) packageFunctions += it }

    private fun peek(k: Int = 0): Tok = toks.getOrElse(i + k) { Tok.Eof }
    private fun next(): Tok = toks[i].also { if (it != Tok.Eof) i++ }
    private fun isOp(t: Tok, op: String) = t is Tok.Op && t.text == op
    private fun fail(msg: String): Nothing = throw IntrinsicException("template '$text': $msg")

    private fun expect(op: String) {
        val t = next()
        if (!isOp(t, op)) fail("expected '$op'")
    }

    fun parseAll(): GoExpr {
        val e = expr(1)
        if (peek() != Tok.Eof) fail("unexpected ${peek()}")
        return e
    }

    private fun expr(minPrec: Int): GoExpr {
        var left = unary()
        while (true) {
            val t = peek()
            val prec = if (t is Tok.Op) BINARY_PRECEDENCE[t.text] else null
            if (t !is Tok.Op || prec == null || prec < minPrec) return left
            next()
            left = fold(Binary(t.text, left, expr(prec + 1), pos))
        }
    }

    /** `0 + 1` (a placeholder that was a constant) is written `1`. */
    private fun fold(b: Binary): GoExpr {
        val l = (b.l as? BasicLit)?.intValue
        val r = (b.r as? BasicLit)?.intValue
        if (l == null || r == null || l < 0 || r < 0) return b
        val v = when (b.op) { "+" -> l + r; "-" -> l - r; else -> return b }
        return if (v < 0) b else BasicLit.int(v, pos)
    }

    private fun unary(): GoExpr {
        val t = peek()
        // `&f(x)` written in the template (P-197: `&append([]$T0{}, $0...)`, a fresh MutableList made by a call): Go takes no address of a call, so it is the box
        // `rt.Ptr(f(x))`; a list that stays a bare slice (`MutableLists`) unwraps it again. `&$0` (the argument itself) and `&T{...}` keep Go's `&`.
        if (t is Tok.Op && t.text == "&" && peek(1) !is Tok.Hole) {
            next()
            val x = unary()
            return if (x is Call) Call(Selector(Ident(imports.use(Templates.RT), pos), "Ptr", pos), listOf(x), pos = pos) else Unary("&", x, pos)
        }
        if (t is Tok.Op && t.text in UNARY_OPS) { next(); return Unary(t.text, unary(), pos) }
        if (t is Tok.Op && t.text == "*") { next(); return Star(unary(), pos) }
        return postfix(primary())
    }

    private fun postfix(start: GoExpr): GoExpr {
        var e = start
        while (true) {
            val t = peek()
            if (t !is Tok.Op) return e
            when (t.text) {
                "." -> { next(); val n = next() as? Tok.Ident ?: fail("expected a name after '.'"); e = Selector(e, n.text, pos) }
                "(" -> {
                    next()
                    val append = (e as? Ident)?.name == "append"
                    val args = items(")", spreadable = append || e in packageFunctions, packageCall = e in packageFunctions, leading = append)
                    val ellipsis = isOp(peek(), "...") || spreadTail
                    if (isOp(peek(), "...")) next()
                    spreadTail = false
                    expect(")")
                    // P-308: `append(f())` of no element (an empty vararg) is `f()` itself (the same slice; `go vet` reports an append of no values). Only a call: `&append(x)`
                    // is the box of a new list, and `&x` would be the address of the variable
                    e = if (append && args.size == 1 && !ellipsis && args[0] is Call) args[0] else Call(e, args, ellipsis = ellipsis, pos = pos)
                }
                "[" -> { next(); e = indexOrSlice(e) }
                else -> return e
            }
        }
    }

    private fun indexOrSlice(x: GoExpr): GoExpr {
        val lo = if (isOp(peek(), ":")) null else expr(1)
        if (!isOp(peek(), ":")) { expect("]"); return Index(x, listOf(lo!!), pos) }
        next()
        val hi = if (isOp(peek(), "]") || isOp(peek(), ":")) null else expr(1)
        var max: GoExpr? = null
        if (isOp(peek(), ":")) { next(); max = expr(1) }
        expect("]")
        return Slice(x, lo, hi, max, pos)
    }

    /** P-308: the last item of the call that [items] just read is the slice of a spread vararg ([IntrinsicHoles.spread]): the call takes it with `...`. */
    private var spreadTail = false

    /**
     * Comma separated items up to [close] (not consumed); a vararg placeholder or `$*` contributes several. [spreadable]: the items of a builtin `append(...)`, whose last
     * placeholder may be a vararg with a spread ([spreadTail]), and of a function of a package; [leading]: it cannot be the only item (`append`).
     */
    private fun items(close: String, spreadable: Boolean = false, packageCall: Boolean = false, leading: Boolean = false): List<GoExpr> {
        val out = ArrayList<GoExpr>()
        while (!isOp(peek(), close) && !isOp(peek(), "...") && peek() != Tok.Eof) {
            val t = peek()
            val after = peek(1)
            val last = isOp(after, ",") || isOp(after, close) || isOp(after, "...")
            when {
                t is Tok.Hole && isOp(after, ":") -> { // `$0: {}`: every element is a key (a set literal)
                    next(); next()
                    val v = expr(1)
                    out += holes.args(t.n).map { KeyValue(it, v, pos) }
                }
                t is Tok.Hole && spreadable && isOp(after, close) && !(leading && out.isEmpty()) && holes.spread(t.n) != null -> { next(); out += holes.spread(t.n)!!; spreadTail = true }
                t is Tok.Hole && last -> { next(); out += if (packageCall) holes.packageCallArgs(t.n) else holes.args(t.n) }
                t is Tok.HoleAll && last -> { next(); for (n in 0 until holes.argCount) out += if (packageCall) holes.packageCallArgs(n) else holes.args(n) }
                else -> {
                    val e = expr(1)
                    out += if (isOp(peek(), ":")) { next(); KeyValue(e, expr(1), pos) } else e
                }
            }
            if (isOp(peek(), ",")) next() else break
        }
        return out
    }

    /**
     * Go rejects a constant key written twice in a map literal, Kotlin keeps the last value (`setOf(1, 1)`, `mapOf("a" to 1, "a" to 2)`):
     * an earlier entry with the same literal key and a value without effect is dropped. One whose value has an effect stays: the later key is then a value
     * that Go does not see as a constant ([ConstantKeys.arrange]).
     */
    private fun dedupe(elts: List<GoExpr>): List<GoExpr> {
        fun key(e: GoExpr): String? = (e as? KeyValue)?.key?.let { k -> holes.constantKey(k) ?: (k as? BasicLit)?.let { it.kind.name + it.value } }
        val keys = elts.map(::key)
        val last = HashMap<String, Int>()
        keys.forEachIndexed { i, k -> if (k != null) last[k] = i }
        if (last.size == keys.count { it != null }) return elts
        return elts.filterIndexed { i, e ->
            val k = keys[i] ?: return@filterIndexed true
            if (last[k] == i || !IntrinsicCodegen.isPlainValue((e as KeyValue).value) && !ConstantKeys.isConstant((elts[last.getValue(k)] as KeyValue).key)) return@filterIndexed true
            if (!IntrinsicCodegen.isPlainValue(e.value)) fail("the key ${((e.key as? BasicLit)?.value ?: (e.key as? Ident)?.name) ?: k} is written twice and an earlier value has an effect")
            false
        }
    }

    private fun isTypeStart(t: Tok): Boolean =
        t is Tok.HoleResult || t is Tok.HoleType || isOp(t, "[") || (t is Tok.Ident && (t.text == "map" || t.text == "struct"))

    private fun primary(): GoExpr {
        val t = peek()
        // `pkg`.Name[$T0, $T1]{...}: a literal of a generic type of another package (`&`rt`.Pair[$T0, $T1]{First: $0}`)
        if (isTypeStart(t) || (t is Tok.Path && isOp(peek(1), ".") && peek(2) is Tok.Ident && isOp(peek(3), "["))) return typeOperand()
        next()
        return when (t) {
            is Tok.Num -> BasicLit(if ('.' in t.text) LitKind.FLOAT else LitKind.INT, t.text, pos)
            is Tok.Str -> BasicLit(LitKind.STRING, t.text, pos)
            is Tok.Chr -> BasicLit(LitKind.CHAR, t.text, pos)
            is Tok.Hole -> holes.args(t.n).singleOrNull() ?: fail("\$${t.n} is a vararg (or empty) parameter, allowed only as a list item")
            is Tok.HoleAll -> fail("\$* is allowed only as a list item")
            is Tok.Path -> {
                if (!isOp(peek(), ".")) fail("an import path must be followed by '.Name'")
                next()
                val n = next() as? Tok.Ident ?: fail("expected a name after the import path")
                packageFunction(t.path, n.text)
            }
            is Tok.Ident -> {
                val dot = peek()
                val member = peek(1)
                if (isOp(dot, ".") && member is Tok.Ident && member.text.first().isUpperCase()) {
                    next(); next()
                    packageFunction(t.text, member.text)
                } else ident(t.text)
            }
            is Tok.Op -> when (t.text) {
                "(" -> { val e = expr(1); expect(")"); Paren(e, pos) }
                "{" -> { val elts = items("}"); expect("}"); CompositeLit(null, elts, pos) } // an elided literal `{}` (the value of a set entry)
                else -> fail("unexpected '${t.text}'")
            }
            else -> fail("unexpected $t")
        }
    }

    private fun ident(name: String): Ident = try { Ident(name, pos) } catch (e: IllegalArgumentException) { fail("'$name' is not a Go identifier") }

    /** A type used as an operand: `T{...}`, `T(x)` or the bare type (`make([]int, 0)`). */
    private fun typeOperand(): GoExpr {
        val type = type()
        return when {
            isOp(peek(), "{") -> {
                next()
                val whole = (peek() as? Tok.Hole)?.takeIf { type is GoType.Slice && isOp(peek(1), "}") }?.let { holes.spreadLiteral(it.n) }
                if (whole != null) { next(); next(); return whole }
                val elts = items("}")
                expect("}")
                CompositeLit(type, dedupe(elts), pos)
            }
            isOp(peek(), "(") -> {
                next()
                val args = items(")", spreadable = true)
                expect(")")
                if (spreadTail) { spreadTail = false; return Call(TypeExpr(type, pos), args, ellipsis = true, pos = pos) }
                // `rt.Name[$T0](x)` of one argument is printed like a conversion; none or several arguments (a vararg `rt.HashSetOf[$T0]($0)`) are a call
                if (args.size == 1) Conversion(type, args[0], pos) else Call(TypeExpr(type, pos), args, pos = pos)
            }
            else -> TypeExpr(type, pos)
        }
    }

    private fun type(): GoType {
        val t = next()
        return when {
            t is Tok.HoleResult -> holes.resultType()
            t is Tok.HoleType -> holes.typeArg(t.n)
            isOp(t, "[") -> { expect("]"); GoType.Slice(type(), pos) }
            isOp(t, "*") -> GoType.Pointer(type(), pos)
            t is Tok.Ident && t.text == "map" -> { expect("["); val k = type(); expect("]"); GoType.Map(k, type(), pos) }
            t is Tok.Ident && t.text == "struct" -> { expect("{"); expect("}"); GoType.Struct(emptyList(), pos) }
            t is Tok.Ident && t.text == "any" -> GoType.Any(pos)
            t is Tok.Path -> {
                expect(".")
                val n = next() as? Tok.Ident ?: fail("expected a name after the import path")
                val targs = ArrayList<GoType>()
                if (isOp(peek(), "[")) {
                    next()
                    while (true) { targs += type(); if (isOp(peek(), ",")) next() else break }
                    expect("]")
                }
                GoType.Named(imports.use(t.path), n.text, targs, pos = pos)
            }
            t is Tok.Ident -> {
                if (isOp(peek(), ".") && peek(1) is Tok.Ident) { next(); val n = next() as Tok.Ident; GoType.Named(imports.use(t.text), n.text, pos = pos) }
                else GoType.Named(null, t.text, pos = pos)
            }
            else -> fail("expected a type, found $t")
        }
    }
}
