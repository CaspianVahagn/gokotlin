package gokotlin.goast

/**
 * Typed model of Go syntax (spec 02-go-ast-and-emitter.md#model).
 *
 * Every node carries an optional [SourcePos] (the Kotlin origin) used by the `//line` emission (S0-07).
 * All collections are ordered `List`s; nothing in this model is hash-ordered.
 * Types live in [GoType] (see Types.kt); their nested names (`GoType.Slice`, `GoType.Map`, ...) avoid clashes
 * with the expression node [Slice] and with `kotlin.collections.Map`.
 */
data class SourcePos(val file: String, val line: Int, val col: Int)

sealed interface GoNode {
    val pos: SourcePos?
}

/** Go identifier rules. Escaping of Kotlin names that collide with keywords happens upstream (S1-10). */
object GoNames {
    /** All 25 Go keywords (includes everything listed in plan section 3.2). */
    val KEYWORDS: Set<String> = linkedSetOf(
        "break", "case", "chan", "const", "continue", "default", "defer", "else", "fallthrough",
        "for", "func", "go", "goto", "if", "import", "interface", "map", "package", "range",
        "return", "select", "struct", "switch", "type", "var",
    )

    fun isValidIdentifier(name: String): Boolean =
        name.isNotEmpty() &&
            (name[0].isLetter() || name[0] == '_') &&
            name.all { it.isLetterOrDigit() || it == '_' }

    /** Throws [IllegalArgumentException] when [name] is a Go keyword or not a valid identifier. */
    fun requireIdentifier(name: String, what: String = "identifier"): String {
        require(name !in KEYWORDS) { "'$name' is a Go keyword and cannot be used as $what (escape it upstream)" }
        require(isValidIdentifier(name)) { "'$name' is not a valid Go $what" }
        return name
    }
}

// ---------------------------------------------------------------- file level

data class GoFile(
    val pkg: String,
    val imports: List<GoImport> = emptyList(),
    val decls: List<GoDecl> = emptyList(),
    override val pos: SourcePos? = null,
    /** True for a test file (P-45): the driver writes it as `<name>_test.go`, which `go test` compiles with the package and `go build` leaves out. */
    val test: Boolean = false,
    /** A Go build constraint (`@file:GoBuild`, P-126): written as `//go:build <expr>` before the package clause. */
    val buildConstraint: String? = null,
    /** P-547: the comments of the source's function bodies, in source order; the printer writes each above the first statement it belongs to. */
    val comments: List<GoComment> = emptyList(),
) : GoNode {
    init { GoNames.requireIdentifier(pkg, "package name") }
}

/**
 * P-547: a comment for the statements of a function: it is written above the first statement whose position is on one of the source lines [target], in a declaration whose position is on one of
 * the lines [owner] (so the body of an inline function copied into another one has none); one that finds no such statement is left out. [text]: one entry per line, without the `//`.
 */
data class GoComment(val text: List<String>, val target: IntRange, val owner: IntRange)

/** Not a [GoNode] in the spec diagram's sense of statements/expressions, but kept ordered and positionless. */
data class GoImport(val path: String, val alias: String? = null) {
    init { alias?.let { require(it == "_" || it == "." || GoNames.isValidIdentifier(it)) { "bad import alias '$it'" } } }
}

// ---------------------------------------------------------------- declarations

sealed interface GoDecl : GoNode

data class TypeParam(val name: String, val constraint: GoType) {
    init { GoNames.requireIdentifier(name, "type parameter") }
}

data class Param(val name: String?, val type: GoType) {
    init { name?.let { GoNames.requireIdentifier(it, "parameter name") } }
}

/** For a variadic signature the last entry of [params] holds the element type; it is printed as `...T`. */
data class Signature(
    val params: List<Param> = emptyList(),
    val results: List<Param> = emptyList(),
    val variadic: Boolean = false,
) {
    init { require(!variadic || params.isNotEmpty()) { "variadic signature needs a parameter" } }
}

data class Receiver(val name: String?, val type: GoType) {
    init { name?.let { GoNames.requireIdentifier(it, "receiver name") } }
}

data class FuncDecl(
    val recv: Receiver?,
    val name: String,
    val tparams: List<TypeParam> = emptyList(),
    val sig: Signature = Signature(),
    val body: Block,
    override val pos: SourcePos? = null,
    /** The doc comment, one entry per line without the `//` (P-247): written directly above the declaration. */
    val doc: List<String> = emptyList(),
) : GoDecl {
    init { GoNames.requireIdentifier(name, "function name") }
}

data class TypeDecl(
    val name: String,
    val tparams: List<TypeParam> = emptyList(),
    val type: GoType,
    /** `type A = B` when true. */
    val alias: Boolean = false,
    override val pos: SourcePos? = null,
    /** The doc comment, one entry per line without the `//` (P-247): written directly above the declaration. */
    val doc: List<String> = emptyList(),
) : GoDecl {
    init { GoNames.requireIdentifier(name, "type name") }
}

data class VarDecl(
    val name: String,
    val type: GoType? = null,
    val init: GoExpr? = null,
    override val pos: SourcePos? = null,
    /** Compiler directives written on the lines before the declaration, without the `//` (`go:embed notes.txt`, P-117, ADR-0041). */
    val directives: List<String> = emptyList(),
    /** The doc comment, one entry per line without the `//` (P-247): written directly above the declaration. */
    val doc: List<String> = emptyList(),
    /** Further names after [name], `var a, b = f()`: one initialiser [init] with as many results (P-321). */
    val more: List<String> = emptyList(),
) : GoDecl {
    init {
        GoNames.requireIdentifier(name, "variable name")
        more.forEach { GoNames.requireIdentifier(it, "variable name") }
        require(type != null || init != null) { "var $name needs a type or an initializer" }
        require(more.isEmpty() || init != null) { "var $name, ${more.joinToString()} needs an initializer" }
    }
}

/**
 * `const name [type] = value`. [iota] documents that [value] refers to `iota`; it does not change printing
 * (one const per declaration, so iota is always 0 unless the user spells out an expression).
 */
data class ConstDecl(
    val name: String,
    val value: GoExpr,
    val iota: Boolean = false,
    val type: GoType? = null,
    override val pos: SourcePos? = null,
    /** The doc comment, one entry per line without the `//` (P-247): written directly above the declaration. */
    val doc: List<String> = emptyList(),
) : GoDecl {
    init { GoNames.requireIdentifier(name, "constant name") }
}

/** One line of a [ConstGroup]: `Name Type = value`; both [type] and [value] may be omitted (the line repeats the previous expression, with `iota` one higher). */
data class ConstSpec(val name: String, val type: GoType? = null, val value: GoExpr? = null, val doc: List<String> = emptyList()) {
    init { GoNames.requireIdentifier(name, "constant name") }
}

/** `const ( A T = iota; B; C )`: the only way to get consecutive `iota` values; [specs] are printed in order. */
data class ConstGroup(val specs: List<ConstSpec>, override val pos: SourcePos? = null) : GoDecl {
    init { require(specs.isNotEmpty()) { "empty const group" } }
}

// ---------------------------------------------------------------- statements

sealed interface GoStmt : GoNode

data class Block(val stmts: List<GoStmt> = emptyList(), override val pos: SourcePos? = null) : GoStmt
data class ExprStmt(val expr: GoExpr, override val pos: SourcePos? = null) : GoStmt

/** [op] is `=`, `:=` or a compound operator such as `+=`. */
data class Assign(
    val lhs: List<GoExpr>,
    val op: String,
    val rhs: List<GoExpr>,
    override val pos: SourcePos? = null,
) : GoStmt {
    init {
        require(op == "=" || op == ":=" || (op.endsWith("=") && op.dropLast(1) in BINARY_PRECEDENCE)) { "bad assign op '$op'" }
        require(lhs.isNotEmpty() && rhs.isNotEmpty()) { "assignment needs both sides" }
    }
}

data class IncDec(val x: GoExpr, val inc: Boolean, override val pos: SourcePos? = null) : GoStmt
/** `var name T = init`; [more]: further names of the same type without an initializer (`var a, b int`). */
data class VarStmt(
    val name: String,
    val type: GoType? = null,
    val init: GoExpr? = null,
    override val pos: SourcePos? = null,
    val more: List<String> = emptyList(),
) : GoStmt {
    init {
        GoNames.requireIdentifier(name, "variable name")
        more.forEach { GoNames.requireIdentifier(it, "variable name") }
        require(type != null || init != null) { "var $name needs a type or an initializer" }
        require(more.isEmpty() || (type != null && init == null)) { "var $name, ${more.joinToString()} needs a type and no initializer" }
    }
}

/** [els] is a [Block] or an [If]. */
data class If(
    val init: GoStmt? = null,
    val cond: GoExpr,
    val then: Block,
    val els: GoStmt? = null,
    override val pos: SourcePos? = null,
) : GoStmt {
    init { require(els == null || els is Block || els is If) { "else branch must be Block or If" } }
}

/** `for init; cond; post {}`; all three null prints `for {}`, only [cond] prints `for cond {}`. */
data class For(
    val init: GoStmt? = null,
    val cond: GoExpr? = null,
    val post: GoStmt? = null,
    val body: Block,
    override val pos: SourcePos? = null,
) : GoStmt

/** `for key, value := range x {}`; [define] picks `:=` over `=`. Both null prints `for range x {}`. */
data class ForRange(
    val key: GoExpr? = null,
    val value: GoExpr? = null,
    val define: Boolean = true,
    val x: GoExpr,
    val body: Block,
    override val pos: SourcePos? = null,
) : GoStmt {
    init { require(value == null || key != null) { "range value needs a key (use _)" } }
}

/** [exprs] == null means `default`. */
data class CaseClause(val exprs: List<GoExpr>?, val body: List<GoStmt> = emptyList())

data class Switch(
    val init: GoStmt? = null,
    val tag: GoExpr? = null,
    val cases: List<CaseClause> = emptyList(),
    override val pos: SourcePos? = null,
) : GoStmt

/** [types] == null means `default`; `case nil` is `GoType.Named(null, "nil")`. */
data class TypeCase(val types: List<GoType>?, val body: List<GoStmt> = emptyList())

data class TypeSwitch(
    val init: GoStmt? = null,
    val bind: String? = null,
    val x: GoExpr,
    val cases: List<TypeCase> = emptyList(),
    override val pos: SourcePos? = null,
) : GoStmt

/** [comm] is a [Send], an [ExprStmt] (`<-ch`) or an [Assign] receiving from a channel; null means `default`. */
data class CommClause(val comm: GoStmt?, val body: List<GoStmt> = emptyList()) {
    init { require(comm == null || comm is Send || comm is ExprStmt || comm is Assign) { "bad select communication" } }
}

data class Select(val cases: List<CommClause> = emptyList(), override val pos: SourcePos? = null) : GoStmt
data class Return(val results: List<GoExpr> = emptyList(), override val pos: SourcePos? = null) : GoStmt
data class Break(val label: String? = null, override val pos: SourcePos? = null) : GoStmt
data class Continue(val label: String? = null, override val pos: SourcePos? = null) : GoStmt
data class Labeled(val label: String, val stmt: GoStmt, override val pos: SourcePos? = null) : GoStmt {
    init { GoNames.requireIdentifier(label, "label") }
}
data class Go(val call: Call, override val pos: SourcePos? = null) : GoStmt
data class Defer(val call: Call, override val pos: SourcePos? = null) : GoStmt
data class Send(val ch: GoExpr, val value: GoExpr, override val pos: SourcePos? = null) : GoStmt
data class Goto(val label: String, override val pos: SourcePos? = null) : GoStmt {
    init { GoNames.requireIdentifier(label, "label") }
}

// ---------------------------------------------------------------- expressions

sealed interface GoExpr : GoNode

/** Throws for Go keywords and malformed identifiers; predeclared names (`nil`, `len`, ...) are allowed. */
data class Ident(val name: String, override val pos: SourcePos? = null) : GoExpr {
    init { GoNames.requireIdentifier(name) }
}

enum class LitKind { INT, FLOAT, IMAG, CHAR, STRING }

/** [value] is the literal as written in Go source (strings already quoted). */
data class BasicLit(val kind: LitKind, val value: String, override val pos: SourcePos? = null) : GoExpr {
    /** The number of an integer literal in any base (`0x1f`, `0b1`, `1_000`); null for another kind or one beyond 64 bits. */
    val intValue: Long? get() {
        if (kind != LitKind.INT) return null
        val t = value.replace("_", "").lowercase()
        return when {
            t.startsWith("0x") -> t.substring(2).toLongOrNull(16)
            t.startsWith("0b") -> t.substring(2).toLongOrNull(2)
            t.startsWith("0o") -> t.substring(2).toLongOrNull(8)
            t.length > 1 && t[0] == '0' -> t.toLongOrNull(8)
            else -> t.toLongOrNull()
        }
    }

    companion object {
        fun int(v: Long, pos: SourcePos? = null) = BasicLit(LitKind.INT, v.toString(), pos)
        fun string(s: String, pos: SourcePos? = null) = BasicLit(LitKind.STRING, if (rawFits(s)) "`$s`" else quote(s), pos)

        /**
         * P-291: [s] reads better as a Go raw string literal (`` `{"id": 1}` ``) and means the same there: it has a `"` or is a text of three lines or more
         * that are not empty (a lone `\n`, `"done\n"`, `"a\nb\n"` read better escaped), no backquote, and nothing but printable ASCII and `\n` (a raw string
         * drops `\r`, and the output stays plain ASCII as with [quote]).
         */
        fun rawFits(s: String): Boolean =
            ('"' in s || s.split('\n').count { it.isNotEmpty() } >= 3) && s.all { it == '\n' || it.code in 0x20..0x7e } && '`' !in s

        /**
         * Go interpreted string literal; non-ASCII and control characters are escaped, so output is plain ASCII. Works on code
         * points: a surrogate pair is one `\U0001f600`. A lone surrogate has no Go spelling ([hasLoneSurrogate] tells beforehand,
         * callers report it as a diagnostic); it throws here.
         */
        fun quote(s: String): String {
            val sb = StringBuilder("\"")
            var i = 0
            while (i < s.length) {
                val cp = s.codePointAt(i)
                i += Character.charCount(cp)
                when {
                    cp in 0xD800..0xDFFF -> throw IllegalArgumentException("a lone surrogate cannot be written as a Go string literal")
                    cp == '"'.code -> sb.append("\\\"")
                    cp == '\\'.code -> sb.append("\\\\")
                    cp == '\n'.code -> sb.append("\\n")
                    cp == '\r'.code -> sb.append("\\r")
                    cp == '\t'.code -> sb.append("\\t")
                    cp < 0x20 || cp == 0x7f -> sb.append("\\x%02x".format(cp))
                    cp < 0x7f -> sb.append(cp.toChar())
                    cp < 0x10000 -> sb.append("\\u%04x".format(cp))
                    else -> sb.append("\\U%08x".format(cp))
                }
            }
            return sb.append('"').toString()
        }

        /** True when [s] has a UTF-16 surrogate that is not half of a valid pair. */
        fun hasLoneSurrogate(s: String): Boolean {
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1])) { i += 2; continue }
                if (Character.isSurrogate(c)) return true
                i++
            }
            return false
        }
    }
}

/** Elements may be [KeyValue]; [type] == null prints an elided-type literal `{...}`. */
data class CompositeLit(val type: GoType?, val elts: List<GoExpr> = emptyList(), override val pos: SourcePos? = null) : GoExpr

data class FuncLit(val sig: Signature, val body: Block, override val pos: SourcePos? = null) : GoExpr

/** [targs] are explicit type arguments (`f[int](x)`); [ellipsis] marks `f(xs...)`. */
data class Call(
    val fn: GoExpr,
    val args: List<GoExpr> = emptyList(),
    val ellipsis: Boolean = false,
    val targs: List<GoType> = emptyList(),
    override val pos: SourcePos? = null,
) : GoExpr

data class Selector(val x: GoExpr, val sel: String, override val pos: SourcePos? = null) : GoExpr {
    init { GoNames.requireIdentifier(sel, "selector") }
}

/** Several [indices] only for explicit generic instantiation. */
data class Index(val x: GoExpr, val indices: List<GoExpr>, override val pos: SourcePos? = null) : GoExpr {
    init { require(indices.isNotEmpty()) }
}

data class Slice(
    val x: GoExpr,
    val lo: GoExpr? = null,
    val hi: GoExpr? = null,
    val max: GoExpr? = null,
    override val pos: SourcePos? = null,
) : GoExpr {
    init { require(max == null || (hi != null)) { "3-index slice needs hi" } }
}

data class TypeAssert(val x: GoExpr, val type: GoType, override val pos: SourcePos? = null) : GoExpr
data class Unary(val op: String, val x: GoExpr, override val pos: SourcePos? = null) : GoExpr {
    init { require(op in UNARY_OPS) { "bad unary op '$op'" } }
}

data class Binary(val op: String, val l: GoExpr, val r: GoExpr, override val pos: SourcePos? = null) : GoExpr {
    init { require(op in BINARY_PRECEDENCE) { "bad binary op '$op'" } }
    val prec: Int get() = BINARY_PRECEDENCE.getValue(op)
}

data class Paren(val x: GoExpr, override val pos: SourcePos? = null) : GoExpr
data class Star(val x: GoExpr, override val pos: SourcePos? = null) : GoExpr
/**
 * `key: value` of a composite literal. [field]: the key is the name of a field of a struct literal (`&Task{tasks: ts}`), which Go resolves in the struct type, not
 * in a scope ([ScopeNames], P-410 Q607); false for the key expression of a map or index literal, and whenever the literal's kind is not known (a template).
 */
data class KeyValue(val key: GoExpr, val value: GoExpr, override val pos: SourcePos? = null, val field: Boolean = false) : GoExpr

/** `T(x)`. */
data class Conversion(val type: GoType, val x: GoExpr, override val pos: SourcePos? = null) : GoExpr

/** A type in expression position (`make([]int, n)`, `new(T)`, generic arguments). */
data class TypeExpr(val type: GoType, override val pos: SourcePos? = null) : GoExpr

val UNARY_OPS: Set<String> = linkedSetOf("+", "-", "!", "^", "&", "<-")

/** Go binary operator precedence (5 levels). */
val BINARY_PRECEDENCE: Map<String, Int> = linkedMapOf(
    "||" to 1,
    "&&" to 2,
    "==" to 3, "!=" to 3, "<" to 3, "<=" to 3, ">" to 3, ">=" to 3,
    "+" to 4, "-" to 4, "|" to 4, "^" to 4,
    "*" to 5, "/" to 5, "%" to 5, "<<" to 5, ">>" to 5, "&" to 5, "&^" to 5,
)
