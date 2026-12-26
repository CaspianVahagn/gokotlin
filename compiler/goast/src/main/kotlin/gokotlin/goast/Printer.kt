package gokotlin.goast

/**
 * Policy for `//line` emission (spec 02#line-emission). The printer calls [directiveFor] before every declaration
 * and statement that carries a [SourcePos]. [last] is the position the Go line about to be written currently maps
 * to (the last directive's position advanced by one line per newline printed since), or null before the first
 * directive. A non-null result is the directive operand `file:line:col`; the printer writes it as `//line <operand>`
 * on its own line at column 1, or as `/*line <operand>*/` when the node does not start a line.
 * The default [None] emits nothing.
 */
fun interface LineDirectivePolicy {
    fun directiveFor(pos: SourcePos, last: SourcePos?): String?

    companion object {
        val None = LineDirectivePolicy { _, _ -> null }

        /** Emits `file:line:col` when file or line of a position differs from where the printer currently is; [path] maps the file name (relative paths, forward slashes). */
        fun onChange(path: (String) -> String = { it }) = LineDirectivePolicy { pos, last ->
            if (last != null && last.file == pos.file && last.line == pos.line) null
            else "${path(pos.file)}:${pos.line}:${pos.col}"
        }
    }
}

/**
 * Prints the Go AST as source text.
 *
 * Formatting choice: the printer reproduces gofmt's layout (tabs, binary-operator spacing by nesting depth,
 * `case` alignment, label dedent, struct-field column alignment, `for`/`if`/`switch` header forms), so that for
 * the supported node kinds `print(x) == gofmt(print(x))` holds, which the tests assert. Known limits where gofmt
 * may still rewrite (never reorder) the text: struct fields whose types span several lines are not column-aligned,
 * and a very long line is never wrapped, but for a long map literal, which is one entry per line (P-337, values in gofmt's column). The driver pipes the output through gofmt anyway ([Gofmt]); gofmt never
 * adds or removes lines for printer output, which `//line` placement relies on.
 *
 * Binary expressions are parenthesised from operator precedence, so ASTs built without [Paren] still print
 * correct code. Output is deterministic: only ordered lists are iterated.
 */
class Printer(private val lineDirectives: LineDirectivePolicy = LineDirectivePolicy.None) {
    private val sb = StringBuilder()
    private var indent = 0
    private var atLineStart = true
    private var noLit = false // composite literals of named type must be parenthesised in if/for/switch headers

    /** The Kotlin position the Go line being written maps to: the last emitted directive, advanced by one line per newline since. */
    var lastPos: SourcePos? = null
        private set

    fun print(node: GoNode): String {
        reset()
        when (node) {
            is GoFile -> file(node)
            is GoDecl -> decl(node)
            is GoStmt -> stmt(node)
            is GoExpr -> expr(node)
            is GoType -> type(node)
        }
        return sb.toString()
    }

    private fun reset() {
        sb.setLength(0); indent = 0; atLineStart = true; noLit = false; lastPos = null
        pending = ArrayList(); commentFile = null
    }

    // ------------------------------------------------------------ writer

    private fun raw(s: String) {
        if (s.isEmpty()) return
        if (atLineStart) {
            repeat(indent) { sb.append('\t') }
            atLineStart = false
        }
        sb.append(s)
    }

    private fun nl() {
        sb.append('\n'); atLineStart = true
        lastPos?.let { lastPos = it.copy(line = it.line + 1) }
    }

    /** Writes [s]; embedded newlines are re-indented at the current level. */
    private fun w(s: String) {
        val parts = s.split('\n')
        parts.forEachIndexed { i, p -> if (i > 0) nl(); raw(p) }
    }

    /** A literal as it is: the lines of a raw string literal (P-291) are its text, so they are not indented; each still counts for the `//line` bookkeeping. */
    private fun literal(s: String) {
        val parts = s.split('\n')
        parts.forEachIndexed { i, p ->
            if (i > 0) { sb.append('\n'); lastPos?.let { lastPos = it.copy(line = it.line + 1) } }
            if (i == 0) raw(p) else sb.append(p)
        }
        if (parts.size > 1) atLineStart = false
    }

    private fun mark(pos: SourcePos?) {
        if (pos == null) return
        val operand = lineDirectives.directiveFor(pos, lastPos) ?: return
        if (atLineStart) {
            sb.append("//line ").append(operand) // column 1: Go ignores an indented //line
            nl()
        } else {
            raw("/*line $operand*/")
        }
        lastPos = pos
    }

    private fun <T> join(items: List<T>, sep: String = ", ", f: (T) -> Unit) {
        items.forEachIndexed { i, it -> if (i > 0) w(sep); f(it) }
    }

    private inline fun <T> litScope(allowed: Boolean, f: () -> T): T {
        val saved = noLit
        noLit = !allowed
        try { return f() } finally { noLit = saved }
    }

    // ------------------------------------------------------------ file / decls

    private var pending: MutableList<GoComment> = ArrayList() // P-547: the comments of the file that are not written yet
    private var commentFile: String? = null
    private var commentLine = 0 // the line of the declaration being written, 0 without one

    /** P-547: the comments that belong to the statement at [pos], above it and its `//line`; they count as lines of the source, as every line does. */
    private fun comments(pos: SourcePos?) {
        if (pos == null || pending.isEmpty() || !atLineStart || pos.file != commentFile) return
        val here = pending.filter { pos.line in it.target && commentLine in it.owner }
        if (here.isEmpty()) return
        here.forEach { docLines(it.text) }
        pending.removeAll(here)
    }

    private fun file(f: GoFile) {
        pending = f.comments.toMutableList(); commentFile = f.pos?.file
        w(HEADER); nl(); nl()
        f.buildConstraint?.let { w("//go:build $it"); nl(); nl() }
        w("package ${f.pkg}"); nl()
        if (f.imports.isNotEmpty()) {
            nl()
            imports(f.imports)
        }
        for (d in f.decls) {
            nl()
            decl(d)
        }
    }

    private fun imports(all: List<GoImport>) {
        val cmp = compareBy<GoImport>({ it.path }, { it.alias ?: "" })
        val std = all.filter { Imports.isStd(it.path) }.distinct().sortedWith(cmp)
        val other = all.filter { !Imports.isStd(it.path) }.distinct().sortedWith(cmp)
        fun spec(i: GoImport) = (i.alias?.let { "$it " } ?: "") + BasicLit.quote(i.path)
        if (all.distinct().size == 1) {
            w("import ${spec(all.first())}"); nl()
            return
        }
        w("import ("); nl()
        indent++
        std.forEach { w(spec(it)); nl() }
        if (std.isNotEmpty() && other.isNotEmpty()) nl()
        other.forEach { w(spec(it)); nl() }
        indent--
        w(")"); nl()
    }

    private fun decl(d: GoDecl) {
        commentLine = d.pos?.takeIf { it.file == commentFile }?.line ?: 0
        // the doc comment (P-247) comes first
        val doc = when (d) { is FuncDecl -> d.doc; is TypeDecl -> d.doc; is VarDecl -> d.doc; is ConstDecl -> d.doc; is ConstGroup -> emptyList() }
        val placed = doc.isNotEmpty() && docWithLine(d, doc)
        if (doc.isNotEmpty() && !placed) { docLines(doc); lastPos = null }
        // a function's first //line precedes `func` even when the implied position already matches (spec 02: Delve frames show the .kt name)
        if (d is FuncDecl && d.pos != null && !placed) lastPos = null
        // directives (`//go:embed`) come first and directly above the declaration; they shift the implied line, so the next //line is always written
        if (d is VarDecl && d.directives.isNotEmpty()) {
            d.directives.forEach { w("//$it"); nl() }
            lastPos = null
        }
        mark(d.pos)
        when (d) {
            is FuncDecl -> {
                w("func ")
                d.recv?.let { r ->
                    w("(")
                    r.name?.let { w("$it ") }
                    type(r.type)
                    w(") ")
                }
                w(d.name)
                typeParams(d.tparams)
                signature(d.sig)
                w(" ")
                block(d.body, emptyInline = true)
                nl()
            }
            is TypeDecl -> {
                w("type ${d.name}")
                typeParams(d.tparams)
                w(if (d.alias) " = " else " ")
                type(d.type)
                nl()
            }
            is VarDecl -> {
                w("var ${(listOf(d.name) + d.more).joinToString(", ")}")
                d.type?.let { w(" "); type(it) }
                d.init?.let { w(" = "); expr(it) }
                nl()
            }
            is ConstGroup -> {
                w("const ("); nl()
                indent++
                d.specs.forEach { sp ->
                    docLines(sp.doc)
                    w(sp.name)
                    sp.type?.let { w(" "); type(it) }
                    sp.value?.let { w(" = "); expr(it) }
                    nl()
                }
                indent--
                w(")"); nl()
            }
            is ConstDecl -> {
                w("const ${d.name}")
                d.type?.let { w(" "); type(it) }
                w(" = "); expr(d.value)
                nl()
            }
        }
    }

    /**
     * P-320 (RW-15): the doc comment [doc] of [d] with the declaration's `//line` directive above it, separated by an empty line, so that the comment stays the doc comment
     * and holds no directive: gofmt would put a `//` line between the text and a directive that follows it. The directive names the line that the declaration then lands
     * on, minus the empty line and the comment's lines, at column 1 (the declaration's column is not kept; Go reports columns in error messages only). False, with nothing
     * written, when that line would be before line 1 (a KDoc at the top of the file), for a variable with directives (`//go:embed` has to be directly above it), and when the
     * policy writes no directive: the caller writes the comment and then the directive.
     */
    private fun docWithLine(d: GoDecl, doc: List<String>): Boolean {
        val pos = d.pos ?: return false
        if (d is VarDecl && d.directives.isNotEmpty()) return false
        val above = pos.copy(line = pos.line - doc.size - 1, col = 1)
        if (above.line < 1) return false
        val operand = lineDirectives.directiveFor(above, null) ?: return false
        sb.append("//line ").append(operand)
        nl()
        lastPos = above
        nl()
        docLines(doc)
        return true
    }

    /** The lines of a doc comment (P-247): `// text`, an empty line `//`. */
    private fun docLines(doc: List<String>) {
        for (line in doc) { raw(if (line.isEmpty()) "//" else "// $line"); nl() }
    }

    private fun typeParams(tps: List<TypeParam>) {
        if (tps.isEmpty()) return
        w("[")
        // consecutive parameters of one constraint are listed together, as gofmt'd Go does: `[T, R any]`
        var i = 0
        while (i < tps.size) {
            var j = i
            while (j + 1 < tps.size && tps[j + 1].constraint == tps[i].constraint) j++
            if (i > 0) w(", ")
            w((i..j).joinToString(", ") { tps[it].name })
            w(" ")
            type(tps[i].constraint)
            i = j + 1
        }
        w("]")
    }

    private fun signature(sig: Signature) {
        w("(")
        sig.params.forEachIndexed { i, p ->
            if (i > 0) w(", ")
            p.name?.let { w("$it ") }
            if (sig.variadic && i == sig.params.lastIndex) w("...")
            type(p.type)
        }
        w(")")
        when {
            sig.results.isEmpty() -> {}
            sig.results.size == 1 && sig.results[0].name == null -> { w(" "); type(sig.results[0].type) }
            else -> {
                w(" (")
                join(sig.results) { p -> p.name?.let { w("$it ") }; type(p.type) }
                w(")")
            }
        }
    }

    // ------------------------------------------------------------ statements

    /** Block `{ ... }` without trailing newline. */
    private fun block(b: Block, emptyInline: Boolean = false, closing: SourcePos? = null) {
        if (b.stmts.isEmpty() && emptyInline) { w("{}"); return }
        w("{"); nl()
        indent++
        litScope(true) { b.stmts.forEach { stmt(it) } }
        indent--
        // the line of `}` (and of the `()` that calls a func literal) is the line of [closing]: statements end their lines, so this is at line start
        mark(closing)
        w("}")
    }

    private fun funcLit(e: FuncLit, closing: SourcePos?) {
        w("func"); signature(e.sig); w(" ")
        litScope(true) { block(e.body, emptyInline = true, closing = closing) }
    }

    private fun stmtList(list: List<GoStmt>) {
        indent++
        list.forEach { stmt(it) }
        indent--
    }

    /** Prints [s] as a full statement (ends the line). */
    private fun stmt(s: GoStmt) {
        comments(s.pos)
        mark(s.pos)
        when (s) {
            is Block -> { block(s); nl() }
            is ExprStmt, is Assign, is IncDec, is Send -> { simple(s); nl() }
            is VarStmt -> {
                w("var ${s.name}")
                s.more.forEach { w(", $it") }
                s.type?.let { w(" "); type(it) }
                s.init?.let { w(" = "); expr(it) }
                nl()
            }
            is If -> { ifStmt(s); nl() }
            is For -> {
                w("for")
                forHeader(s)
                w(" "); block(s.body); nl()
            }
            is ForRange -> {
                w("for")
                litScope(false) {
                    if (s.key != null) {
                        w(" "); expr(s.key)
                        s.value?.let { w(", "); expr(it) }
                        w(if (s.define) " := " else " = ")
                    } else w(" ")
                    w("range "); expr(s.x)
                }
                w(" "); block(s.body); nl()
            }
            is Switch -> {
                w("switch")
                litScope(false) {
                    s.init?.let { w(" "); simple(it); w(";") }
                    s.tag?.let { w(" "); expr(it) }
                }
                w(" {"); nl()
                s.cases.forEach { c ->
                    if (c.exprs == null) w("default:")
                    else { w("case "); join(c.exprs) { expr(it) }; w(":") }
                    nl(); stmtList(c.body)
                }
                w("}"); nl()
            }
            is TypeSwitch -> {
                w("switch")
                litScope(false) {
                    s.init?.let { w(" "); simple(it); w(";") }
                    w(" ")
                    s.bind?.let { w("$it := ") }
                    expr(s.x, 7); w(".(type)")
                }
                w(" {"); nl()
                s.cases.forEach { c ->
                    if (c.types == null) w("default:")
                    else { w("case "); join(c.types) { type(it) }; w(":") }
                    nl(); stmtList(c.body)
                }
                w("}"); nl()
            }
            is Select -> {
                if (s.cases.isEmpty()) { w("select {}"); nl(); return }
                w("select {"); nl()
                s.cases.forEach { c ->
                    if (c.comm == null) w("default:") else { w("case "); simple(c.comm); w(":") }
                    nl(); stmtList(c.body)
                }
                w("}"); nl()
            }
            is Return -> {
                w("return")
                if (s.results.isNotEmpty()) { w(" "); join(s.results) { expr(it) } }
                nl()
            }
            is Break -> { w("break"); s.label?.let { w(" $it") }; nl() }
            is Continue -> { w("continue"); s.label?.let { w(" $it") }; nl() }
            is Goto -> { w("goto ${s.label}"); nl() }
            is Labeled -> {
                val saved = indent
                indent = maxOf(0, indent - 1)
                w("${s.label}:"); nl()
                indent = saved
                stmt(s.stmt)
            }
            is Go -> { w("go "); expr(s.call); nl() }
            is Defer -> { w("defer "); expr(s.call); nl() }
        }
    }

    /** Statements allowed in headers, printed without trailing newline. */
    private fun simple(s: GoStmt) {
        when (s) {
            is ExprStmt -> expr(s.expr)
            is Assign -> { join(s.lhs) { expr(it) }; w(" ${s.op} "); join(s.rhs) { expr(it) } }
            is IncDec -> { expr(s.x); w(if (s.inc) "++" else "--") }
            is Send -> { expr(s.ch); w(" <- "); expr(s.value) }
            else -> error("not a simple statement: ${s::class.simpleName}")
        }
    }

    private fun ifStmt(s: If) {
        w("if ")
        litScope(false) {
            s.init?.let { simple(it); w("; ") }
            expr(s.cond)
        }
        w(" "); block(s.then)
        when (val e = s.els) {
            null -> {}
            is Block -> { w(" else "); block(e) }
            is If -> { w(" else "); ifStmt(e) }
            else -> error("bad else")
        }
    }

    /** Mirrors go/printer controlClause for `for`. */
    private fun forHeader(s: For) {
        litScope(false) {
            if (s.init == null && s.post == null) {
                s.cond?.let { w(" "); expr(it) }
            } else {
                w(" ")
                s.init?.let { simple(it) }
                w("; ")
                s.cond?.let { expr(it) }
                w(";")
                if (s.post != null) { w(" "); simple(s.post) }
            }
        }
    }

    // ------------------------------------------------------------ expressions

    private fun expr(e: GoExpr, prec1: Int = 0, depth: Int = 1) {
        when (e) {
            is Ident -> w(e.name)
            is BasicLit -> literal(e.value)
            is Binary -> binary(e, prec1, cutoff(e, depth), depth)
            is Unary -> {
                if (UNARY_PREC < prec1) paren { expr(e, 0, reduceDepth(depth)) }
                else {
                    w(e.op)
                    if (startsWith(e.x, e.op.last())) w(" ")
                    expr(e.x, UNARY_PREC, depth)
                }
            }
            is Star -> {
                if (UNARY_PREC < prec1) paren { expr(e, 0, reduceDepth(depth)) }
                else { w("*"); expr(e.x, UNARY_PREC, depth) }
            }
            is Paren -> paren { expr(e.x, 0, reduceDepth(depth)) }
            is Selector -> { expr(e.x, HIGHEST_PREC, depth); w(".${e.sel}") }
            is Index -> {
                expr(e.x, HIGHEST_PREC, 1)
                w("[")
                litScope(true) { join(e.indices) { expr(it, 0, depth + 1) } }
                w("]")
            }
            is Slice -> slice(e, depth)
            is TypeAssert -> {
                expr(e.x, HIGHEST_PREC, depth)
                w(".(")
                // `x.(interface{ size() int })`: an anonymous interface of one method stays on the line, as gofmt leaves it
                val method = (e.type as? GoType.Interface)?.takeIf { it.embeds.isEmpty() }?.methods?.singleOrNull()
                if (method != null) { w("interface{ ${method.name}"); signature(method.sig); w(" }") } else type(e.type)
                w(")")
            }
            is Call -> {
                // S4-10: a func literal called at once (a `try` closure) with a position: its closing `}()` maps to that position
                val fn = e.fn
                if (fn is FuncLit && fn.pos != null && e.targs.isEmpty()) funcLit(fn, fn.pos) else expr(fn, HIGHEST_PREC, depth)
                if (e.targs.isNotEmpty()) { w("["); join(e.targs) { type(it) }; w("]") }
                w("(")
                litScope(true) {
                    val d = if (e.args.size > 1) depth + 1 else depth
                    join(e.args) { expr(it, 0, d) }
                }
                if (e.ellipsis) w("...")
                w(")")
            }
            is KeyValue -> { expr(e.key); w(": "); expr(e.value) }
            is CompositeLit -> {
                val wrap = noLit && e.type != null
                if (wrap) w("(")
                e.type?.let { type(it) }
                w("{")
                val lines = entryLines(e)
                if (lines != null) litScope(true) { entries(e.elts.map { it as KeyValue }, lines) }
                else litScope(true) { join(e.elts) { expr(it) } }
                w("}")
                if (wrap) w(")")
            }
            is FuncLit -> funcLit(e, closing = null)
            is Conversion -> {
                val t = e.type
                val needParens = t is GoType.Pointer || t is GoType.Func || (t is GoType.Chan && t.dir == ChanDir.RECV)
                if (needParens) paren { type(t) } else type(t)
                w("(")
                litScope(true) { expr(e.x) }
                w(")")
            }
            is TypeExpr -> type(e.type)
        }
    }

    /**
     * P-337: the printed texts of the entries of a map literal that is written one entry per line (null: on one line, as any other literal): two or more `key: value`
     * entries that make a long line (more than [LONG_LITERAL] characters) or that span lines already (a func literal as a value), as a Go developer writes a table
     * (`map[ast.NodeKind]renderer.NodeRenderer{` and an entry per kind). gofmt keeps the line breaks of a composite literal.
     */
    private fun entryLines(e: CompositeLit): List<String>? {
        if (e.type !is GoType.Map || e.elts.size < 2 || e.elts.any { it !is KeyValue }) return null
        val texts = e.elts.map { Printer().print(it) }
        val oneLine = texts.sumOf { it.length + 2 }
        return texts.takeIf { oneLine > LONG_LITERAL || texts.any { '\n' in it } }
    }

    /**
     * The [entries] of a map literal on lines of their own, each followed by a comma, and the values of consecutive one-line entries in one column, the way gofmt aligns
     * them (go/printer `exprList`): an entry that spans lines is a column of its own, and a key much longer or shorter than the keys before it starts a new column
     * (both keys longer than 40 characters and a ratio of 2.5 or more to the geometric mean of the earlier one-line keys). [texts] are the entries printed alone.
     */
    private fun entries(entries: List<KeyValue>, texts: List<String>) {
        val keys = entries.map { Printer().print(it.key) }
        // the size gofmt gives an entry: the width of its key when the entry fits on one line, 0 when it spans lines
        val sizes = entries.indices.map { i -> if ('\n' in texts[i] || '\n' in keys[i]) 0 else keys[i].length }
        // groups of consecutive entries whose values share a column
        val group = IntArray(entries.size)
        var lnsum = 0.0
        var count = 0
        for (i in entries.indices) {
            var aligned = false
            if (i > 0 && sizes[i - 1] > 0 && sizes[i] > 0) {
                aligned = if (count == 0 || (sizes[i - 1] <= 40 && sizes[i] <= 40)) true else {
                    val ratio = sizes[i] / kotlin.math.exp(lnsum / count)
                    !(2.5 * ratio <= 1 || 2.5 <= ratio)
                }
            }
            group[i] = if (i == 0 || aligned) (if (i == 0) 0 else group[i - 1]) else group[i - 1] + 1
            if (sizes[i] > 0) { lnsum += kotlin.math.ln(sizes[i].toDouble()); count++ }
        }
        val width = HashMap<Int, Int>() // per group: the widest one-line key; lookups only
        for (i in entries.indices) if (sizes[i] > 0) width[group[i]] = maxOf(width[group[i]] ?: 0, sizes[i])
        indent++
        for ((i, kv) in entries.withIndex()) {
            nl()
            expr(kv.key)
            w(":" + " ".repeat(if (sizes[i] > 0) (width[group[i]] ?: sizes[i]) - sizes[i] + 1 else 1))
            expr(kv.value)
            w(",")
        }
        indent--
        nl()
    }

    private inline fun paren(f: () -> Unit) {
        w("("); litScope(true) { f() }; w(")")
    }

    private fun startsWith(e: GoExpr, c: Char): Boolean = when (e) {
        is Unary -> e.op.first() == c
        is Star -> c == '*'
        is Binary -> startsWith(e.l, c)
        else -> false
    }

    private fun binary(b: Binary, prec1: Int, cutoff: Int, depth: Int) {
        val prec = b.prec
        if (prec < prec1) {
            paren { expr(b, 0, reduceDepth(depth)) }
            return
        }
        val blanks = prec < cutoff
        expr(b.l, prec, depth + diffPrec(b.l, prec))
        w(if (blanks) " ${b.op} " else b.op)
        expr(b.r, prec + 1, depth + 1)
    }

    private fun slice(s: Slice, depth: Int) {
        expr(s.x, HIGHEST_PREC, 1)
        w("[")
        val idx = listOf(s.lo, s.hi, s.max).let { if (s.max != null) it else it.take(2) }
        var blanks = false
        if (depth <= 1) {
            val count = idx.count { it != null }
            blanks = count > 1 && idx.any { it is Binary }
        }
        litScope(true) {
            idx.forEachIndexed { i, x ->
                if (i > 0) {
                    if (idx[i - 1] != null && blanks) w(" ")
                    w(":")
                    if (x != null && blanks) w(" ")
                }
                if (x != null) expr(x, 0, depth + 1)
            }
        }
        w("]")
    }

    // gofmt's binary-expression spacing (go/printer nodes.go), mirrored so printed text is gofmt-stable.

    private fun diffPrec(e: GoExpr, prec: Int): Int = if (e is Binary && e.prec == prec) 0 else 1
    private fun reduceDepth(d: Int) = maxOf(1, d - 1)

    private fun cutoff(e: Binary, depth: Int): Int {
        val walk = walkBinary(e)
        if (walk.maxProblem > 0) return walk.maxProblem + 1
        if (walk.has4 && walk.has5) return if (depth == 1) 5 else 4
        return if (depth == 1) 6 else 4
    }

    private class Walk(var has4: Boolean = false, var has5: Boolean = false, var maxProblem: Int = 0)

    private fun walkBinary(e: Binary): Walk {
        val r = Walk()
        when (e.prec) { 4 -> r.has4 = true; 5 -> r.has5 = true }
        val l = e.l
        if (l is Binary && l.prec >= e.prec) merge(r, walkBinary(l))
        when (val y = e.r) {
            is Binary -> if (y.prec > e.prec) merge(r, walkBinary(y))
            is Star -> if (e.op == "/") r.maxProblem = 5
            is Unary -> when (e.op + y.op) {
                "/*", "&&", "&^" -> r.maxProblem = 5
                "++", "--" -> if (r.maxProblem < 4) r.maxProblem = 4
            }
            else -> {}
        }
        return r
    }

    private fun merge(into: Walk, o: Walk) {
        into.has4 = into.has4 || o.has4
        into.has5 = into.has5 || o.has5
        into.maxProblem = maxOf(into.maxProblem, o.maxProblem)
    }

    // ------------------------------------------------------------ types

    private fun type(t: GoType) {
        when (t) {
            is GoType.Named -> {
                t.pkg?.let { w("$it.") }
                w(t.name)
                if (t.targs.isNotEmpty()) { w("["); join(t.targs) { type(it) }; w("]") }
            }
            is GoType.Pointer -> { w("*"); type(t.elem) }
            is GoType.Slice -> { w("[]"); type(t.elem) }
            is GoType.Array -> {
                w("[")
                if (t.len == null) w("...") else litScope(true) { expr(t.len) }
                w("]"); type(t.elem)
            }
            is GoType.Map -> { w("map["); type(t.key); w("]"); type(t.value) }
            is GoType.Chan -> {
                w(when (t.dir) { ChanDir.BOTH -> "chan "; ChanDir.SEND -> "chan<- "; ChanDir.RECV -> "<-chan " })
                val e = t.elem
                if (t.dir == ChanDir.BOTH && e is GoType.Chan && e.dir == ChanDir.RECV) paren { type(e) } else type(e)
            }
            is GoType.Func -> { w("func"); signature(t.sig) }
            is GoType.Struct -> struct(t)
            is GoType.Interface -> iface(t)
            is GoType.Union -> join(t.terms, " | ") { if (it.tilde) w("~"); type(it.type) }
            is GoType.Any -> w("any")
        }
    }

    private fun struct(t: GoType.Struct) {
        if (t.fields.isEmpty()) { w("struct{}"); return }
        w("struct {"); nl()
        indent++
        val rows = t.fields.map { f ->
            val ty = render(f.type)
            val cells = mutableListOf<String>()
            if (f.name != null) cells += f.name
            cells += ty
            if (f.tag != null) cells += if ('`' !in f.tag) "`${f.tag}`" else BasicLit.quote(f.tag)
            // Row cells are tab-terminated except the last; multi-line types end alignment runs.
            Row(cells, multiline = '\n' in ty)
        }
        // a field's doc comment goes above it; the fields stay one run of alignment, as gofmt aligns them across comment lines
        align(rows).forEachIndexed { i, row -> docLines(t.fields[i].doc); w(row); nl() }
        indent--
        w("}")
    }

    private fun iface(t: GoType.Interface) {
        if (t.methods.isEmpty() && t.embeds.isEmpty()) { w("interface{}"); return }
        w("interface {"); nl()
        indent++
        t.methods.forEach { m -> docLines(m.doc); w(m.name); signature(m.sig); nl() }
        t.embeds.forEach { type(it); nl() }
        indent--
        w("}")
    }

    /** Renders a type at indent 0 into a string (used for aligned struct rows). */
    private fun render(t: GoType): String = Printer(lineDirectives).print(t)

    private class Row(val cells: List<String>, val multiline: Boolean)

    /**
     * Minimal text/tabwriter emulation as used by gofmt (padding 1, spaces): a column is the cell at the same
     * index in a run of consecutive rows that all have a tab-terminated cell there; width is the run maximum + 1.
     */
    private fun align(rows: List<Row>): List<String> {
        val widths = Array(rows.size) { IntArray(MAX_COLS) { 0 } }
        for (c in 0 until MAX_COLS) {
            var i = 0
            while (i < rows.size) {
                if (c < rows[i].cells.size - 1 && !rows[i].multiline) {
                    var j = i
                    var max = 0
                    while (j < rows.size && c < rows[j].cells.size - 1 && !rows[j].multiline) {
                        max = maxOf(max, rows[j].cells[c].length); j++
                    }
                    for (k in i until j) widths[k][c] = max + 1
                    i = j
                } else i++
            }
        }
        return rows.mapIndexed { r, row ->
            buildString {
                row.cells.forEachIndexed { c, cell ->
                    append(cell)
                    if (c < row.cells.size - 1) repeat(maxOf(1, widths[r][c] - cell.length)) { append(' ') }
                }
            }
        }
    }

    companion object {
        const val HEADER = "// Code generated by gokotlin. DO NOT EDIT."

        /** P-337: a map literal whose entries take more characters than this on one line is written one entry per line ([entryLines]). */
        private const val LONG_LITERAL = 80
        private const val UNARY_PREC = 6
        private const val HIGHEST_PREC = 7
        private const val MAX_COLS = 3

        fun print(node: GoNode, lineDirectives: LineDirectivePolicy = LineDirectivePolicy.None): String =
            Printer(lineDirectives).print(node)
    }
}
