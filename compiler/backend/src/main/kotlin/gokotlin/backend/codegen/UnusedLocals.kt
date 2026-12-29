package gokotlin.backend.codegen

import gokotlin.goast.*

/**
 * P-830: Go rejects a local that nothing uses ("declared and not used"), Kotlin only warns. This is the one place that asks for it, on the Go that was made, by Go's own rule:
 * an assignment `x = v` is no use, every other mention is one (`x += v`, `x++`, `x.f = v`, `x[i] = v`), and a mention belongs to the innermost declaration around it. What Kotlin
 * reads is not the same: the read may be in a branch that a constant decides, in a statement that needs no Go, behind a map key that comes a second time.
 *
 * What takes the place of such a local:
 *
 * | Declaration | Go |
 * |---|---|
 * | a variable of the program or of an inlined body, `x := f()`, `var x *int` | stays, with `_ = x` behind it (S1-11) |
 * | a temporary `_t<n>` | none; what it is given is a statement where that runs something (`_t2 = f()` is `f()`), else nothing |
 * | the variable of a `range`, a `case` of a `select` or the head of an `if` | `_`, or none (`for range xs`) |
 * | the name in `switch r := r.(type)` | none: `switch r.(type)` |
 *
 * The statements of a block are looked at from the last to the first, so that a local whose only use goes with a later one is seen as well.
 *
 * Two things stay where the IR is known: a temporary whose reads are all folded away ([gokotlin.backend.IrToGo], P-362), and the `_ = h` in the place of the statement that lost
 * the last read of `h` (P-328).
 */
internal class UnusedLocals private constructor(private val rt: String, private val locals: Set<String>) : GoTidy.Mapping() {
    companion object {
        private val TEMP = Regex("_t[0-9]+")

        /** The builtins whose call is no statement in Go. */
        private val VALUE_BUILTINS = setOf("append", "cap", "complex", "imag", "len", "make", "max", "min", "new", "real", "string")

        /** [decls] without unused locals; [rt] as in [GoTidy.decls], which comes after it. */
        fun decls(decls: List<GoDecl>, rt: String): List<GoDecl> = decls.map { d ->
            when (d) {
                is FuncDecl -> d.copy(body = body(d.body, names(d.sig) + setOfNotNull(d.recv?.name), rt))
                is VarDecl -> d.init?.let { init -> d.copy(init = UnusedLocals(rt, declared(init)).re(init)) } ?: d
                else -> d
            }
        }

        /** The body of a function with the parameters and the receiver [params]. */
        fun body(b: Block, params: Set<String>, rt: String): Block = UnusedLocals(rt, declared(b) + params).run { b.copy(stmts = scope(b.stmts, params)) }

        private fun names(s: Signature): Set<String> = (s.params + s.results).mapNotNullTo(HashSet()) { it.name }

        private fun declared(n: GoNode): Set<String> = HashSet<String>().also { names -> GoTidy.names(n, onDeclare = { names += it }) }

        /** True when the statements [list], a part of the scope that declares [name], use the variable by Go's rule. */
        fun uses(name: String, list: List<GoStmt>): Boolean = Uses(name).run { list.any(::stmt) }

        /** The same for the block [list] inside that scope, which may declare the name again. */
        private fun usedIn(name: String, list: List<GoStmt>): Boolean = Uses(name).block(list)

        private fun use(name: String, p: SourcePos?): GoStmt = Assign(listOf(Ident("_")), "=", listOf(Ident(name)), p)
    }

    override fun list(stmts: List<GoStmt>): List<GoStmt> = scope(stmts, emptySet())

    override fun re(e: GoExpr): GoExpr = if (e is FuncLit) e.copy(body = e.body.copy(stmts = scope(e.body.stmts, names(e.sig)))) else super.re(e)

    /** The statements of a block, whose scope has the names [outer] already. */
    private fun scope(stmts: List<GoStmt>, outer: Set<String>): List<GoStmt> {
        val before = HashSet(outer)
        // `y, err := g()` behind `x, err := f()` declares `y` alone
        val new = stmts.map { s -> declaredBy(s).filter(before::add) }
        var rest: List<GoStmt> = emptyList()
        for (i in stmts.indices.reversed()) rest = declaration(rs(stmts[i]), new[i], rest)
        return rest
    }

    /** The statement [s] and what follows it in its block, [rest], without the locals [names] that [s] declares and [rest] does not use. */
    private fun declaration(s: GoStmt, names: List<String>, rest: List<GoStmt>): List<GoStmt> {
        if (names.isEmpty()) return listOf(s) + rest
        val unused = names.filterNot { uses(it, rest) }
        if (unused.isEmpty()) return listOf(s) + rest
        var decl = listOf(s)
        var after = rest
        for (name in unused.filter(TEMP::matches)) {
            decl = decl.flatMap { without(it, name) }
            val dropped = Unwritten(name).list(after)
            // the values of the writes that went may have been the only use of a local declared further down
            if (dropped != after) after = list(dropped)
        }
        return decl + unused.filterNot(TEMP::matches).map { use(it, s.pos) } + after
    }

    /** The declaration [s] without the local [name]. */
    private fun without(s: GoStmt, name: String): List<GoStmt> = when (s) {
        is VarStmt -> when {
            s.more.isEmpty() -> s.init?.let { run(it, s.pos) }.orEmpty()
            s.name == name -> listOf(s.copy(name = s.more[0], more = s.more.drop(1)))
            else -> listOf(s.copy(more = s.more - name))
        }
        is Assign -> unassigned(s, name)
        else -> listOf(s)
    }

    /** The assignment or declaration [s] without its target [name]: the value alone, when it was the only target. */
    private fun unassigned(s: Assign, name: String): List<GoStmt> {
        if (s.lhs.size == 1) return run(s.rhs[0], s.pos)
        val lhs = s.lhs.map { if (isName(it, name)) Ident("_", it.pos) else it }
        // `_t1, _t2 = a, nil`: Go gives `_` no nil
        val kept = lhs.indices.filterNot { s.rhs.size == lhs.size && (lhs[it] as? Ident)?.name == "_" && harmless(s.rhs[it]) }
        if (kept.isEmpty()) return emptyList()
        return listOf(blanks(if (kept.size == lhs.size) s.copy(lhs = lhs) else s.copy(lhs = kept.map(lhs::get), rhs = kept.map(s.rhs::get))))
    }

    /** `_, _ := f()` declares nothing, which Go rejects: `_, _ = f()`. */
    private fun blanks(s: Assign): Assign = if (s.op == ":=" && s.lhs.all { (it as? Ident)?.name == "_" }) s.copy(op = "=") else s

    /** What is left of the value [e] that nothing takes: a statement, or nothing. */
    private fun run(e: GoExpr, p: SourcePos?): List<GoStmt> = when {
        harmless(e) -> emptyList()
        e is Paren -> run(e.x, p)
        isPtr(e) -> run((e as Call).args[0], p)
        e is Call && isStatement(e) || e is Unary && e.op == "<-" -> listOf(ExprStmt(e, p))
        else -> listOf(Assign(listOf(Ident("_", p)), "=", listOf(e), p))
    }

    private fun isPtr(e: GoExpr): Boolean = e is Call && e.args.size == 1 && (e.fn as? Selector)?.let { it.sel == "Ptr" && (it.x as? Ident)?.name == rt } == true

    /**
     * True when the call [c] may stand alone: one of a function of the package or of a method. For a function of another package `_ = pkg.F()` is written, since `go vet` rejects some
     * of them without it (`fmt.Sprintf`, `slices.Clone`), as it does a `String()`.
     */
    private fun isStatement(c: Call): Boolean {
        val fn = c.fn.let { if (it is Index) it.x else it }
        return when (fn) {
            is Ident -> fn.name !in VALUE_BUILTINS
            is Selector -> fn.sel != "String" && fn.sel != "Error" && (fn.x !is Ident || fn.x.let { (it as Ident).name in locals })
            is FuncLit -> true
            else -> false
        }
    }

    /** True when evaluating [e] can neither have an effect nor panic. */
    private fun harmless(e: GoExpr): Boolean = when (e) {
        is FuncLit -> true
        is CompositeLit -> e.elts.all { if (it is KeyValue) (it.field || harmless(it.key)) && harmless(it.value) else harmless(it) }
        is Unary -> e.op != "<-" && harmless(e.x)
        is Paren -> harmless(e.x)
        is Conversion -> harmless(e.x)
        else -> if (isPtr(e)) harmless((e as Call).args[0]) else GoTidy.pure(e)
    }

    // ------------------------------------------------------------ declarations in the head of a statement

    override fun rs(s: GoStmt): GoStmt = when (val r = super.rs(s)) {
        is If -> r.init?.let { r.copy(init = head(it, listOf(ExprStmt(r.cond), r.then) + listOfNotNull(r.els))) } ?: r
        is Switch -> r.init?.let { init -> r.copy(init = head(init, listOf(r.copy(init = null)))) } ?: r
        is TypeSwitch -> {
            val t = r.bind?.takeIf { bind -> r.cases.none { usedIn(bind, it.body) } }?.let { bind ->
                // one that a case assigns, or hides, stays
                val at = r.cases.indexOfFirst { named(bind, it.body) }
                if (at < 0) r.copy(bind = null) else r.copy(cases = r.cases.mapIndexed { i, c -> if (i == at) c.copy(body = listOf(use(bind, r.pos)) + c.body) else c })
            } ?: r
            t.init?.let { init -> t.copy(init = head(init, listOf(t.copy(init = null)))) } ?: t
        }
        is ForRange -> if (r.define) range(r) else r
        is Select -> r.copy(cases = r.cases.map { c ->
            val comm = c.comm
            // `case v := <-ch` of a `v` that nothing reads is `case <-ch`
            if (comm !is Assign || comm.op != ":=") c else {
                val h = head(comm, c.body) as Assign
                c.copy(comm = if (h.lhs.all { (it as? Ident)?.name == "_" }) ExprStmt(h.rhs[0], h.pos) else h)
            }
        })
        else -> r
    }

    /** The statement [init] in the head of a statement, with `_` for what [scope], the rest of the statement, does not name. */
    private fun head(init: GoStmt, scope: List<GoStmt>): GoStmt {
        if (init !is Assign || init.op != ":=") return init
        val unnamed = declaredBy(init).filterNot { named(it, scope) }
        return if (unnamed.isEmpty()) init else blanks(init.copy(lhs = init.lhs.map { if ((it as? Ident)?.name in unnamed) Ident("_", it.pos) else it }))
    }

    private fun range(r: ForRange): ForRange {
        fun name(e: GoExpr?): String? = (e as? Ident)?.name?.takeIf { it != "_" }
        val unused = listOfNotNull(name(r.key), name(r.value)).filterNot { usedIn(it, r.body.stmts) }
        if (unused.isEmpty()) return r
        // one that the body assigns, or hides, stays
        val assigned = unused.filter { named(it, r.body.stmts) }
        fun kept(e: GoExpr?): GoExpr? = e?.takeIf { name(e) != null && (name(e) !in unused || name(e) in assigned) }
        val value = kept(r.value)
        val key = kept(r.key) ?: value?.let { Ident("_", r.key?.pos) }
        val body = if (assigned.isEmpty()) r.body else r.body.copy(stmts = assigned.map { use(it, r.pos) } + r.body.stmts)
        return r.copy(key = key, value = value, body = body)
    }

    private fun named(name: String, list: List<GoStmt>): Boolean {
        var found = false
        for (s in list) if (!found) GoTidy.names(s) { if (it == name) found = true }
        return found
    }

    // ------------------------------------------------------------ the writes of a temporary

    /** The statements without the writes of the temporary [name]; an `if` that only held writes goes too. */
    private inner class Unwritten(private val name: String) : GoTidy.Mapping() {
        override fun list(stmts: List<GoStmt>): List<GoStmt> {
            val out = ArrayList<GoStmt>()
            for ((i, s) in stmts.withIndex()) {
                if (name in declaredBy(s)) return out + stmts.drop(i) // another variable from here on
                if (s is Assign && s.op == "=" && s.lhs.any { isName(it, name) }) {
                    out += unassigned(s, name)
                    continue
                }
                val r = rs(s)
                out += if (r is If && r != s) emptied(r) ?: continue else r
            }
            return out
        }

        /** The `if` [r], which lost a write, without a branch that holds nothing any more; null when nothing is left of it. */
        private fun emptied(r: If): If? {
            val els = r.els.takeIf { it !is Block || it.stmts.isNotEmpty() }
            if (r.then.stmts.isNotEmpty()) return r.copy(els = els)
            if (els == null && r.init == null && harmless(r.cond)) return null
            return (els as? Block)?.let { GoTidy.negated(r.cond) }?.let { r.copy(cond = it, then = els, els = null) } ?: r.copy(els = els)
        }

        /** A write in the head of a statement. */
        override fun rs(s: GoStmt): GoStmt =
            if (s is Assign && s.op == "=" && s.lhs.any { isName(it, name) }) s.copy(lhs = s.lhs.map { if (isName(it, name)) Ident("_", it.pos) else it }) else super.rs(s)

        /** The numbers of the temporaries start again in a function literal. */
        override fun re(e: GoExpr): GoExpr = if (e is FuncLit && e.sig.params.any { it.name == name }) e else super.re(e)
    }

    // ------------------------------------------------------------ Go's rule

    /** Answers whether the variable [name] is used, for parts of its scope. */
    private class Uses(private val name: String) {
        /** A block inside the scope: from a declaration of the same name on it is another variable. */
        fun block(list: List<GoStmt>): Boolean {
            for (s in list) {
                if (stmt(s)) return true
                if (name in declaredBy(s)) return false
            }
            return false
        }

        /** [then] is not asked when the head [init] of the statement declares the name. */
        private inline fun head(init: GoStmt?, then: () -> Boolean): Boolean = init != null && stmt(init) || (init == null || name !in declaredBy(init)) && then()

        fun stmt(s: GoStmt): Boolean = when (s) {
            is Block -> block(s.stmts)
            is ExprStmt -> expr(s.expr)
            is Assign -> s.rhs.any(::expr) || s.lhs.any { if (s.op == "=" || s.op == ":=") target(it) else expr(it) }
            is IncDec -> expr(s.x)
            is VarStmt -> expr(s.init)
            is If -> head(s.init) { expr(s.cond) || block(s.then.stmts) || s.els?.let(::stmt) == true }
            is For -> head(s.init) { expr(s.cond) || s.post?.let(::stmt) == true || block(s.body.stmts) }
            is ForRange -> expr(s.x) || !s.define && listOfNotNull(s.key, s.value).any(::target) || !(s.define && (isName(s.key, name) || isName(s.value, name))) && block(s.body.stmts)
            is Switch -> head(s.init) { expr(s.tag) || s.cases.any { c -> c.exprs?.any(::expr) == true || block(c.body) } }
            is TypeSwitch -> head(s.init) { expr(s.x) || s.bind != name && s.cases.any { block(it.body) } }
            is Select -> s.cases.any { c -> head(c.comm) { block(c.body) } }
            is Return -> s.results.any(::expr)
            is Labeled -> stmt(s.stmt)
            is Go -> expr(s.call)
            is Defer -> expr(s.call)
            is Send -> expr(s.ch) || expr(s.value)
            is Break, is Continue, is Goto -> false
        }

        private fun target(e: GoExpr): Boolean = when (e) {
            is Ident -> false
            is Paren -> target(e.x)
            else -> expr(e)
        }

        private fun expr(e: GoExpr?): Boolean = when (e) {
            null, is BasicLit, is TypeExpr -> false
            is Ident -> e.name == name
            is FuncLit -> (e.sig.params + e.sig.results).none { it.name == name } && block(e.body.stmts)
            is CompositeLit -> e.elts.any(::expr)
            is Call -> expr(e.fn) || e.args.any(::expr)
            is Selector -> expr(e.x)
            is Index -> expr(e.x) || e.indices.any(::expr)
            is Slice -> expr(e.x) || expr(e.lo) || expr(e.hi) || expr(e.max)
            is TypeAssert -> expr(e.x)
            is Unary -> expr(e.x)
            is Binary -> expr(e.l) || expr(e.r)
            is Paren -> expr(e.x)
            is Star -> expr(e.x)
            is KeyValue -> !e.field && expr(e.key) || expr(e.value)
            is Conversion -> expr(e.x)
        }
    }
}

private fun isName(e: GoExpr?, name: String): Boolean = (if (e is Paren) e.x else e).let { it is Ident && it.name == name }

/** The locals that the statement [s] of a block declares there. */
private fun declaredBy(s: GoStmt): List<String> = when (s) {
    is VarStmt -> (listOf(s.name) + s.more).filter { it != "_" }
    is Assign -> if (s.op == ":=") s.lhs.mapNotNull { (it as? Ident)?.name?.takeIf { n -> n != "_" } } else emptyList()
    else -> emptyList()
}
