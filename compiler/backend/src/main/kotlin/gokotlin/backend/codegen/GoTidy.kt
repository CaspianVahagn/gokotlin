package gokotlin.backend.codegen

import gokotlin.goast.*

/**
 * P-243: last touches on the Go of one file, on the Go AST, where what a statement does is plain to see:
 *
 * - `var _t2 *Mid` followed by an `if` / `switch` whose branch starts with `_t2 = nil`: the variable is still its zero value there, and a variable that
 *   takes `nil` has `nil` as its zero value, so the assignment does nothing and goes. A `then` left empty becomes the negated test (`if _t1 != nil { ... }`).
 *   The same `= nil` further on goes too while nothing can have changed the variable: statements that do not name it, a loop whose only writes are each
 *   followed by a jump out of the place being looked at (`_t5 = rt.Ptr(it); break loop3`), and the body of a loop that runs once (`for { ...; break }`, the
 *   result of an inlined function, with no `continue` to it). A function with a `goto` gets only the first rule (a label could be reached from anywhere).
 * - The compiler temporaries `_t<n>` of a function are numbered again in the order they appear, so they read `_t1`, `_t2`, ... without gaps (the lowering and
 *   IrToGo drop some after numbering them). The renaming is one-to-one over all `_t<n>` names of the function and the literals in it, so which declaration a
 *   name means is unchanged; a file that has a package-level `_t<n>` is left as it is.
 *
 * - `*&x` is `x` (P-320): the pair comes from a read through a pointer of a place whose address was taken for it (`*&os.Args`, `*&s.Hits = 10` of an inlined `ptr`).
 * - `*new(T)`, Go's zero value of `T` (`zeroValue<T>()`, P-289), is the literal (P-410, Q710) where the value is only stored: the value of `=` / `:=`, of `var`, of
 *   `return`, an element or field value of a composite literal. There it is a value of type `T` whatever it is spelled, so a literal of exactly that type means the
 *   same: `0`, `""`, `false`, `0.0` (the types an untyped constant defaults to), `int64(0)`, `(*int64)(nil)`, `[]string(nil)`, and the untyped `0` / `nil` where the
 *   declared type of the variable or result is `T`. Nowhere else: an operand of an operator or a conversion, an argument or an index would turn into a constant that
 *   Go checks at compile time (`x / int64(0)`, `uint32(0) - 1`, `""[0]` are errors where `*new(T)` is a run-time value), and `&` needs a variable.
 *
 * - `_t1 := b.Shape` right before the type switch that alone reads it is the operand of the switch (P-543): `switch _t1 := b.Shape.(type)`.
 *
 * - `begin := rt.Ptr(time.Now())` is `begin := time.Now()` (P-546) when everything after it reads through the pointer: `*begin` is `begin` then, and `begin.Unix()`, `begin.F` stay as they are
 *   (Go takes the address of the variable where a method needs it, so it is one struct either way, also in a literal that captures it). Any other mention (`f(begin)`, `begin == nil`, a store,
 *   an assignment, a declaration of the name) needs the pointer and keeps it.
 *
 * - `_t1 := first` of a local that nothing names afterwards is that local (P-543): `var first *int; for ... { first = &x; break }; if first == nil`. The local is declared in the same list,
 *   and no function literal, address or selection could have handed it on.
 *
 * - `append([]int{}, []int{2, 1}...)`, the copy of a literal that is new itself, is the literal (P-543).
 *
 * [UnusedLocals] (P-830) runs before. Nothing here changes what the program does; every rule leaves a shape it does not recognise alone.
 */
object GoTidy {
    private val TEMP = Regex("_t[0-9]+")

    /** The predeclared number types other than `int` and `float64` (whose zero is `T(0)` unless the target is `T`, [Cleaner.stored]). */
    private val NUMBERS = setOf("int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "float32", "rune", "byte")

    /** [rt]: the name under which the file imports the `rt` module, for `rt.Ptr`. */
    fun decls(decls: List<GoDecl>, rt: String = "rt"): List<GoDecl> {
        val packageTemp = decls.any { d -> when (d) {
            is FuncDecl -> TEMP.matches(d.name)
            is VarDecl -> TEMP.matches(d.name)
            is ConstDecl -> TEMP.matches(d.name)
            is TypeDecl -> TEMP.matches(d.name)
            is ConstGroup -> d.specs.any { TEMP.matches(it.name) }
        } }
        return decls.map { d ->
            when (d) {
                is FuncDecl -> {
                    val body = Cleaner(!hasGoto(d.body), rt).inFunction(d.sig) { block(d.body) }
                    val tempParam = d.sig.params.any { p -> p.name?.let { TEMP.matches(it) } == true } || d.recv?.name?.let { TEMP.matches(it) } == true
                    d.copy(body = if (packageTemp || tempParam) body else Renumbering().apply { stmt(body) }.applyTo(body) as Block)
                }
                is VarDecl -> d.init?.let { init ->
                    val e = Cleaner(!hasGoto(init), rt).run { stored(expr(init), d.type) }
                    d.copy(init = if (packageTemp) e else Renumbering().apply { expr(e) }.applyTo(e))
                } ?: d
                else -> d
            }
        }
    }

    // ------------------------------------------------------------ statement lists

    /** The rewrites of one declaration; [gotoFree]: it has no `goto`, so a statement is reached only from the one before it (or a loop around it). */
    private class Cleaner(private val gotoFree: Boolean, private val rt: String) {
        /** The results of the function (declaration or literal) being cleaned, innermost last, for the zero values of `return` ([stored]). */
        private val results = ArrayList<List<Param>>()

        fun <T> inFunction(sig: Signature, body: Cleaner.() -> T): T {
            results += sig.results
            try { return body() } finally { results.removeAt(results.size - 1) }
        }

        /**
         * P-410 (Q710): [e] where it is only stored into a variable, a result or an element: `*new(T)` is the literal of `T` (see the class comment), untyped when
         * [target] (the declared type of what takes the value) is `T`; any other expression, and a `T` without a plain literal (a named type of a package, a struct,
         * an array), is left as it is.
         */
        fun stored(e: GoExpr, target: GoType?): GoExpr {
            val call = (e as? Star)?.x as? Call ?: return e
            if ((call.fn as? Ident)?.name != "new" || call.targs.isNotEmpty() || call.ellipsis || call.args.size != 1) return e
            val t = (call.args.single() as? TypeExpr)?.type ?: return e
            val p = e.pos
            val untyped = target != null && sameType(target, t)
            return when (t) {
                is GoType.Pointer, is GoType.Slice, is GoType.Map, is GoType.Func, is GoType.Chan, is GoType.Any -> if (untyped) Ident("nil", p) else Conversion(t, Ident("nil", p), p)
                is GoType.Named -> when {
                    t.pkg != null || t.targs.isNotEmpty() -> e
                    t.name == "error" -> if (untyped) Ident("nil", p) else Conversion(t, Ident("nil", p), p)
                    t.name == "string" -> BasicLit.string("", p)
                    t.name == "bool" -> Ident("false", p)
                    t.name == "int" -> BasicLit.int(0, p)
                    t.name == "float64" -> if (untyped) BasicLit.int(0, p) else BasicLit(LitKind.FLOAT, "0.0", p)
                    t.name in NUMBERS -> if (untyped) BasicLit.int(0, p) else Conversion(t, BasicLit.int(0, p), p)
                    else -> e
                }
                else -> e
            }
        }

        /** True when [a] and [b] are one Go type (positions aside). */
        private fun sameType(a: GoType, b: GoType): Boolean = a == b || Printer().print(a) == Printer().print(b)

        // ------------------------------------------------------------ statement lists

        fun block(b: Block): Block = b.copy(stmts = stmts(b.stmts))

        private fun stmts(list: List<GoStmt>): List<GoStmt> {
            val out = list.map(::stmt).toMutableList()
            var i = -1
            while (++i < out.size - 1) { // [dropFrom] shortens the list
                unboxed(out[i], out.subList(i + 1, out.size))?.let { rest -> while (out.size > i) out.removeAt(i); out += rest }
                switched(out[i], out[i + 1], out.subList(i + 2, out.size))?.let { out[i + 1] = it; out.removeAt(i); i--; continue }
                if (gotoFree && renamed(out, i)) { i--; continue }
                if (gotoFree && named(out, i)) { i--; continue }
                val decl = out[i] as? VarStmt ?: continue
                if (decl.init != null) continue
                if (gotoFree) dropFrom(out, i + 1, decl.name, emptySet())
                else dropNil(out[i + 1], decl.name)?.let { out[i + 1] = it }
            }
            return out
        }

        /** [decl] and the statements [rest] after it with the value of `x := rt.Ptr(v)` in the variable itself; null when [decl] is no such declaration or a mention of `x` needs the pointer. */
        private fun unboxed(decl: GoStmt, rest: List<GoStmt>): List<GoStmt>? {
            if (decl !is Assign || decl.op != ":=" || decl.lhs.size != 1 || decl.rhs.size != 1) return null
            val name = (decl.lhs[0] as? Ident)?.name ?: return null
            val box = decl.rhs[0] as? Call ?: return null
            val fn = box.fn as? Selector ?: return null
            if (fn.sel != "Ptr" || (fn.x as? Ident)?.name != rt || box.args.size != 1 || box.targs.isNotEmpty() || box.ellipsis) return null
            var mentions = 0
            var through = 0
            val count: (String) -> Unit = { if (it == name) through++ }
            val walk = Walk(onSelected = count, onRead = count) { if (it == name) mentions++ }
            rest.forEach(walk::stmt)
            if (mentions == 0 || mentions != through) return null
            return listOf(decl.copy(rhs = listOf(box.args[0]))) + rest.map(Unboxing(name)::rs)
        }

        /** Drops the temporary `_t1 := x` at [i] of [list] and gives what follows the name `x`, when `x` is not used any more (see the class comment); false when it stays. */
        private fun renamed(list: MutableList<GoStmt>, i: Int): Boolean {
            val decl = list[i] as? Assign ?: return false
            if (decl.op != ":=" || decl.lhs.size != 1 || decl.rhs.size != 1) return false
            val temp = (decl.lhs[0] as? Ident)?.name?.takeIf(TEMP::matches) ?: return false
            val name = (decl.rhs[0] as? Ident)?.name ?: return false
            val from = (0 until i).lastOrNull { k -> when (val s = list[k]) {
                is VarStmt -> s.name == name && s.more.isEmpty()
                is Assign -> s.op == ":=" && (s.lhs.singleOrNull() as? Ident)?.name == name
                else -> false
            } } ?: return false
            fun names(s: GoStmt): Boolean { var found = false; Walk { if (it == name) found = true }.stmt(s); return found }
            for (k in from + 1 until i) {
                var handedOn = false
                Walk(onSelected = { if (it == name) handedOn = true }, onAddress = { if (it == name) handedOn = true }) { if (it == FUNC_LIT && names(list[k])) handedOn = true }.stmt(list[k])
                if (handedOn) return false
            }
            val rest = list.subList(i + 1, list.size)
            if (rest.any(::names)) return false
            val renaming = Renaming(temp, name)
            val mapped = rest.map(renaming::rs)
            if (renaming.clash || rest.any { declares(it, temp) == true }) return false
            while (list.size > i) list.removeAt(i)
            list += mapped
            return true
        }

        /**
         * P-645 (GG-006): the temporary of `_t1, ok := f()` (or `_t1 := f()`) at [i] of [list] that a later `x := _t1` copies, with nothing but tests between
         * (`val x = f() ?: continue`), is `x` from the start: `x, ok := f()`. The statements between neither name `x` (an outer `x` there would be the new one) nor
         * write `_t1`, take its address or hold a function literal that names it, and `_t1` is not used after the copy. False when the statement stays.
         */
        private fun named(list: MutableList<GoStmt>, i: Int): Boolean {
            val decl = list[i] as? Assign ?: return false
            if (decl.op != ":=") return false
            for (temp in decl.lhs.mapNotNull { (it as? Ident)?.name?.takeIf(TEMP::matches) }) {
                var at = -1
                var name = ""
                for (k in i + 1 until list.size) {
                    val s = list[k]
                    if (s is Assign && s.op == ":=" && s.lhs.size == 1 && s.rhs.size == 1 && (s.rhs[0] as? Ident)?.name == temp) {
                        name = (s.lhs[0] as? Ident)?.name ?: break
                        at = k
                        break
                    }
                }
                if (at < 0 || TEMP.matches(name) || name == "_" || decl.lhs.any { (it as? Ident)?.name == name }) continue
                fun names(s: GoStmt, n: String): Boolean { var found = false; Walk { if (it == n) found = true }.stmt(s); return found }
                val between = list.subList(i + 1, at)
                if (between.any { s -> names(s, name) || changes(s, temp) } || list.subList(at + 1, list.size).any { names(it, temp) }) continue
                val renaming = Renaming(temp, name)
                val head = renaming.rs(decl)
                val mapped = between.map(renaming::rs)
                if (renaming.clash) continue
                val rest = list.subList(at + 1, list.size).toList()
                while (list.size > i) list.removeAt(i)
                list += head
                list += mapped
                list += rest
                return true
            }
            return false
        }

        /** True when [s] may write the local [name]: it is assigned there, its address is taken, or a function literal or a method may get at it. */
        private fun changes(s: GoStmt, name: String): Boolean {
            var found = false
            var literal = false
            var mentioned = false
            Walk(onSelected = { if (it == name) found = true }, onAddress = { if (it == name) found = true }, onDeclare = { if (it == name) found = true }) {
                if (it == FUNC_LIT) literal = true
                if (it == name) mentioned = true
            }.stmt(s)
            fun assigns(x: GoStmt): Boolean = when (x) {
                is Assign -> x.lhs.any { (it as? Ident)?.name == name }
                is IncDec -> (x.x as? Ident)?.name == name
                is Block -> x.stmts.any(::assigns)
                is If -> x.init?.let(::assigns) == true || assigns(x.then) || x.els?.let(::assigns) == true
                is For, is ForRange, is Switch, is TypeSwitch, is Select, is Labeled -> mentioned
                else -> false
            }
            return found || literal && mentioned || assigns(s)
        }

        /** The type switch [next] with the value of the temporary [decl] as its operand, when nothing else (in its cases or in [rest]) reads the temporary; null for any other two statements. */
        private fun switched(decl: GoStmt, next: GoStmt, rest: List<GoStmt>): GoStmt? {
            if (decl !is Assign || decl.op != ":=" || decl.lhs.size != 1 || decl.rhs.size != 1 || next !is TypeSwitch || next.init != null) return null
            val name = (decl.lhs[0] as? Ident)?.name?.takeIf(TEMP::matches) ?: return null
            if ((next.x as? Ident)?.name != name || rest.any { mentions(it, name) }) return null
            if (next.bind != name && next.cases.any { c -> c.body.any { mentions(it, name) } }) return null
            return next.copy(x = decl.rhs[0])
        }

        /**
         * Drops the first `name = nil` that [list] reaches from [from] on while `name` still holds its zero value; true when it did. [exits]: the labels whose
         * `break` leaves the code being looked at (the loops that run once around it).
         */
        private fun dropFrom(list: MutableList<GoStmt>, from: Int, name: String, exits: Set<String>): Boolean {
            var j = from
            while (j < list.size) {
                val s = list[j]
                if (isNilAssign(s, name)) { list.removeAt(j); return true }
                if (keepsZero(s, name, exits)) { j++; continue }
                onceLoop(s)?.let { (label, loop) ->
                    val inner = loop.body.stmts.toMutableList()
                    if (!dropFrom(inner, 0, name, if (label != null) exits + label else exits)) return false
                    val changed = loop.copy(body = loop.body.copy(stmts = inner))
                    list[j] = if (s is Labeled) s.copy(stmt = changed) else changed
                    return true
                }
                dropNil(s, name)?.let { list[j] = it; return true }
                return false
            }
            return false
        }

        private fun isNilAssign(s: GoStmt, name: String): Boolean =
            s is Assign && s.op == "=" && (s.lhs.singleOrNull() as? Ident)?.name == name && (s.rhs.singleOrNull() as? Ident)?.name == "nil"

        /**
         * True when [s] leaves `name` at its zero value whenever it completes: it does not name it, or its only mentions are `name = e` (`e` without `name`)
         * each followed right away by a jump out ([exits] `break`, `return`, `panic`). A function literal counts as a mention (it could assign the variable).
         */
        private fun keepsZero(s: GoStmt, name: String, exits: Set<String>): Boolean {
            if (!mentions(s, name)) return true
            fun clean(n: GoNode?) = n == null || !mentions(n, name)
            return when (s) {
                is Block -> listKeepsZero(s.stmts, name, exits)
                is If -> clean(s.init) && clean(s.cond) && keepsZero(s.then, name, exits) && (s.els?.let { keepsZero(it, name, exits) } ?: true)
                is For -> clean(s.init) && clean(s.cond) && clean(s.post) && listKeepsZero(s.body.stmts, name, exits)
                is ForRange -> clean(s.key) && clean(s.value) && clean(s.x) && listKeepsZero(s.body.stmts, name, exits)
                is Switch -> clean(s.init) && clean(s.tag) && s.cases.all { c -> c.exprs.orEmpty().all { clean(it) } && listKeepsZero(c.body, name, exits) }
                is TypeSwitch -> clean(s.init) && clean(s.x) && s.bind != name && s.cases.all { c -> listKeepsZero(c.body, name, exits) }
                is Labeled -> keepsZero(s.stmt, name, exits)
                else -> false
            }
        }

        private fun listKeepsZero(list: List<GoStmt>, name: String, exits: Set<String>): Boolean {
            var i = 0
            while (i < list.size) {
                val s = list[i]
                val write = s is Assign && s.op == "=" && (s.lhs.singleOrNull() as? Ident)?.name == name && s.rhs.none { mentions(it, name) }
                if (write && list.getOrNull(i + 1)?.let { jumpsOut(it, exits) } == true) { i += 2; continue }
                if (!keepsZero(s, name, exits)) return false
                i++
            }
            return true
        }

        private fun jumpsOut(s: GoStmt, exits: Set<String>): Boolean = when (s) {
            is Break -> s.label != null && s.label in exits
            is Return -> s.results.none { mentions(it, FUNC_LIT) }
            is ExprStmt -> (s.expr as? Call)?.let { c -> (c.fn as? Ident)?.name == "panic" } == true
            else -> false
        }

        /** [s] when it is a loop that runs its body once (`for { ...; break }` without a `continue` to it), with its label. */
        private fun onceLoop(s: GoStmt): Pair<String?, For>? {
            val label = (s as? Labeled)?.label
            val loop = (if (s is Labeled) s.stmt else s) as? For ?: return null
            if (loop.init != null || loop.cond != null || loop.post != null) return null
            val last = loop.body.stmts.lastOrNull() as? Break ?: return null
            if (last.label != null && last.label != label) return null
            return (label to loop).takeIf { !continues(loop.body.stmts, label, nested = false) }
        }

        /** True when a statement of [list] continues the loop around it: `continue label`, or a bare `continue` that is not inside a loop of its own. */
        private fun continues(list: List<GoStmt>, label: String?, nested: Boolean): Boolean = list.any { continues(it, label, nested) }

        private fun continues(s: GoStmt, label: String?, nested: Boolean): Boolean = when (s) {
            is Continue -> (s.label == null && !nested) || (s.label != null && s.label == label)
            is Block -> continues(s.stmts, label, nested)
            is If -> continues(s.then, label, nested) || (s.els?.let { continues(it, label, nested) } ?: false)
            is For -> continues(s.body.stmts, label, true)
            is ForRange -> continues(s.body.stmts, label, true)
            is Switch -> s.cases.any { continues(it.body, label, nested) }
            is TypeSwitch -> s.cases.any { continues(it.body, label, nested) }
            is Select -> s.cases.any { continues(it.body, label, nested) }
            is Labeled -> continues(s.stmt, label, nested)
            else -> false
        }

        private fun stmt(s: GoStmt): GoStmt = when (s) {
            is Block -> block(s)
            is ExprStmt -> s.copy(expr = expr(s.expr))
            is Assign -> s.copy(lhs = s.lhs.map(::expr), rhs = s.rhs.map(::expr).let { rhs -> if ((s.op == "=" || s.op == ":=") && s.lhs.size == rhs.size) rhs.map { stored(it, null) } else rhs })
            is IncDec -> s.copy(x = expr(s.x))
            is VarStmt -> s.copy(init = s.init?.let { stored(expr(it), s.type) })
            is If -> s.copy(init = s.init?.let(::stmt), cond = expr(s.cond), then = block(s.then), els = s.els?.let(::stmt))
            is For -> s.copy(init = s.init?.let(::stmt), cond = s.cond?.let(::expr), post = s.post?.let(::stmt), body = block(s.body))
            is ForRange -> s.copy(key = s.key?.let(::expr), value = s.value?.let(::expr), x = expr(s.x), body = block(s.body))
            is Switch -> s.copy(init = s.init?.let(::stmt), tag = s.tag?.let(::expr), cases = s.cases.map { c -> c.copy(exprs = c.exprs?.map(::expr), body = stmts(c.body)) })
            is TypeSwitch -> s.copy(init = s.init?.let(::stmt), x = expr(s.x), cases = s.cases.map { c -> c.copy(body = stmts(c.body)) })
            is Select -> s.copy(cases = s.cases.map { c -> c.copy(comm = c.comm?.let(::stmt), body = stmts(c.body)) })
            is Return -> s.copy(results = s.results.map(::expr).let { rs -> val out = results.lastOrNull()?.takeIf { it.size == rs.size }; rs.mapIndexed { i, r -> stored(r, out?.get(i)?.type) } })
            is Labeled -> s.copy(stmt = stmt(s.stmt))
            is Go -> s.copy(call = expr(s.call) as Call)
            is Defer -> s.copy(call = expr(s.call) as Call)
            is Send -> s.copy(ch = expr(s.ch), value = expr(s.value))
            is Break, is Continue, is Goto -> s
        }

        /** Only the function literals inside an expression hold statements. */
        fun expr(e: GoExpr): GoExpr = when (e) {
            is FuncLit -> e.copy(body = inFunction(e.sig) { block(e.body) })
            is Ident, is BasicLit, is TypeExpr -> e
            is CompositeLit -> {
                // the element type of a slice, array or map literal is the target of its values (a struct's fields are not seen here)
                val elem = when (val t = e.type) { is GoType.Slice -> t.elem; is GoType.Array -> t.elem; is GoType.Map -> t.value; else -> null }
                e.copy(elts = e.elts.map { el -> if (el is KeyValue) el.copy(key = expr(el.key), value = stored(expr(el.value), elem)) else stored(expr(el), elem) })
            }
            is Call -> e.copy(fn = expr(e.fn), args = e.args.map(::expr)).let { copyOfLiteral(it) ?: it }
            is Selector -> e.copy(x = expr(e.x))
            is Index -> e.copy(x = expr(e.x), indices = e.indices.map(::expr))
            is Slice -> e.copy(x = expr(e.x), lo = e.lo?.let(::expr), hi = e.hi?.let(::expr), max = e.max?.let(::expr))
            is TypeAssert -> e.copy(x = expr(e.x))
            is Unary -> e.copy(x = expr(e.x))
            is Binary -> e.copy(l = expr(e.l), r = expr(e.r))
            // P-645 (GG-011): a name or `pkg.Name` needs no parentheses wherever it stands (`(math.Pi)`, the getter template of an intrinsic)
            is Paren -> expr(e.x).let { x -> if (e.x is Star && x !is Star && x.isOperand() || x is Ident || x is Selector && x.x is Ident) x else e.copy(x = x) }
            is Star -> expr(e.x).let { x -> addressed(x) ?: e.copy(x = x) }
            is KeyValue -> e.copy(key = expr(e.key), value = expr(e.value))
            is Conversion -> e.copy(x = expr(e.x))
        }

        /** `[]T{a, b}` of `append([]T{}, []T{a, b}...)`; null for any other call. */
        private fun copyOfLiteral(c: Call): GoExpr? {
            if (!c.ellipsis || c.args.size != 2 || (c.fn as? Ident)?.name != "append") return null
            val empty = c.args[0] as? CompositeLit ?: return null
            val literal = c.args[1] as? CompositeLit ?: return null
            return literal.takeIf { empty.elts.isEmpty() && empty.type is GoType.Slice && literal.type.let { t -> t != null && sameType(t, empty.type!!) } }
        }

        /**
         * P-320 (RW-15): `*&x` is `x`. `&x` is only valid Go for an addressable `x` (a variable, a field of one, an element of a slice or an array variable, a
         * dereference) or a composite literal; an addressable `x` is the same variable as `*&x` wherever it is written (a read, the left side of `=`, the operand of
         * `&` or of a method with a pointer receiver), so the pair goes. `*&T{}` stays: `T{}` is no variable (`(*&T{}).M()` of a pointer method needs the address).
         */
        private fun addressed(x: GoExpr): GoExpr? {
            val inner = (if (x is Paren) x.x else x) as? Unary ?: return null
            if (inner.op != "&" || inner.x is CompositeLit) return null
            return inner.x
        }

        /** An operand that needs no parentheses wherever an expression goes: a name, a selector, an index, a call. */
        private fun GoExpr.isOperand(): Boolean = this is Ident || this is Selector || this is Index || this is Call

        // `x = nil` right after `var x T`

        /**
         * [s], the statement right after `var [name] T`, without the `name = nil` that starts one of its branches; null when there is none. The tests before a
         * branch must not mention [name] (nothing may have changed it), and neither may a function literal in them.
         */
        private fun dropNil(s: GoStmt, name: String): GoStmt? = when (s) {
            is If -> ifWithoutNil(s, name)
            is Switch -> {
                if (s.init?.let { mentions(it, name) } == true || s.tag?.let { mentions(it, name) } == true || s.cases.any { c -> c.exprs.orEmpty().any { mentions(it, name) } }) null
                else s.cases.map { c -> withoutNil(c.body, name) }.let { bodies -> if (bodies.all { it == null }) null else s.copy(cases = s.cases.mapIndexed { i, c -> bodies[i]?.let { c.copy(body = it) } ?: c }) }
            }
            is TypeSwitch -> {
                if (s.init?.let { mentions(it, name) } == true || mentions(s.x, name) || s.bind == name) null
                else s.cases.map { c -> withoutNil(c.body, name) }.let { bodies -> if (bodies.all { it == null }) null else s.copy(cases = s.cases.mapIndexed { i, c -> bodies[i]?.let { c.copy(body = it) } ?: c }) }
            }
            else -> null
        }

        private fun ifWithoutNil(s: If, name: String): If? {
            if (s.init?.let { mentions(it, name) } == true || mentions(s.cond, name)) return null
            val then = withoutNil(s.then.stmts, name)
            val els: GoStmt? = when (val e = s.els) {
                is Block -> withoutNil(e.stmts, name)?.let { e.copy(stmts = it) }
                is If -> ifWithoutNil(e, name)
                else -> null
            }
            if (then == null && els == null) return null
            val result = s.copy(then = then?.let { s.then.copy(stmts = it) } ?: s.then, els = els ?: s.els)
            // `if c { } else { ... }`: the test negated, when that is plain (`==` / `!=`, `!x`, a name or a call)
            val rest = result.els
            if (result.then.stmts.isEmpty() && rest is Block) {
                if (rest.stmts.isEmpty()) return result.copy(els = null)
                negated(result.cond)?.let { return result.copy(cond = it, then = rest, els = null) }
            }
            if (rest is Block && rest.stmts.isEmpty()) return result.copy(els = null)
            return result
        }

        /** [body] without its first statement when that is `name = nil`; null otherwise. */
        private fun withoutNil(body: List<GoStmt>, name: String): List<GoStmt>? {
            val first = body.firstOrNull() as? Assign ?: return null
            if (first.op != "=" || (first.lhs.singleOrNull() as? Ident)?.name != name || (first.rhs.singleOrNull() as? Ident)?.name != "nil") return null
            return body.drop(1)
        }
    }

    /** The test [c] the other way round; null when that is not plain. */
    fun negated(c: GoExpr): GoExpr? = when {
        c is Binary && c.op == "==" -> c.copy(op = "!=")
        c is Binary && c.op == "!=" -> c.copy(op = "==")
        c is Binary && (c.op in OPPOSITE || c.op == "||" || c.op == "&&") -> opposite(c, lengthsIn(c)) ?: Unary("!", c, c.pos)
        c is Unary && c.op == "!" -> c.x
        c is Ident || c is Call -> Unary("!", c, c.pos)
        else -> null
    }

    private val OPPOSITE = mapOf("<" to ">=", "<=" to ">", ">" to "<=", ">=" to "<")

    private fun isLen(e: GoExpr): Boolean = e is Call && (e.fn as? Ident)?.name == "len"

    /** The names that [c] compares with a length, so ints. */
    private fun lengthsIn(c: GoExpr): Set<String> = when {
        c !is Binary -> emptySet()
        c.op == "||" || c.op == "&&" -> lengthsIn(c.l) + lengthsIn(c.r)
        isLen(c.r) -> setOfNotNull((c.l as? Ident)?.name)
        isLen(c.l) -> setOfNotNull((c.r as? Ident)?.name)
        else -> emptySet()
    }

    /**
     * The negation of a test without a `!`: `i < 0 || i >= len(xs)` is `i >= 0 && i < len(xs)`. Only a comparison with a length or of one of [ints] turns around;
     * of floats, a NaN would make the two differ. Null when a part stays.
     */
    private fun opposite(c: GoExpr, ints: Set<String>): GoExpr? {
        if (c !is Binary) return null
        if (c.op == "||" || c.op == "&&") {
            val l = opposite(c.l, ints) ?: return null
            return Binary(if (c.op == "||") "&&" else "||", l, opposite(c.r, ints) ?: return null, c.pos)
        }
        if (c.op == "==" || c.op == "!=") return c.copy(op = if (c.op == "==") "!=" else "==")
        fun int(e: GoExpr) = isLen(e) || e is Ident && e.name in ints
        return OPPOSITE[c.op]?.takeIf { int(c.l) || int(c.r) }?.let { c.copy(op = it) }
    }

    private fun hasGoto(n: GoNode): Boolean {
        var found = false
        Walk(onGoto = { found = true }) {}.node(n)
        return found
    }

    /** True when [n] names [name] anywhere, or holds a function literal (which could assign it). */
    private fun mentions(n: GoNode, name: String): Boolean {
        var found = false
        Walk { id -> if (id == name || id == FUNC_LIT) found = true }.node(n)
        return found
    }

    /** True when evaluating [e] can neither have an effect nor panic: names, literals, field reads, `len` and arithmetic other than a division. */
    fun pure(e: GoExpr): Boolean = when (e) {
        is Ident, is BasicLit -> true
        is Selector -> pure(e.x)
        is Paren -> pure(e.x)
        is Conversion -> pure(e.x)
        is Unary -> e.op != "<-" && pure(e.x)
        is Binary -> e.op != "/" && e.op != "%" && pure(e.l) && pure(e.r)
        is Call -> ((e.fn as? Ident)?.name.let { it == "len" || it == "cap" }) && e.args.all { pure(it) }
        else -> false
    }

    private const val FUNC_LIT = "func literal"

    /** P-543: every mention of [name] in [body] selects from it (`e.Key`, `e.Mods()`), which reads the same for a struct as for a pointer to it. */
    internal fun onlySelected(body: Block, name: String): Boolean {
        var mentioned = 0
        var selected = 0
        Walk(onSelected = { if (it == name) selected++ }) { if (it == name) mentioned++ }.stmt(body)
        return mentioned == selected
    }

    /** P-807: calls [onName] with every name in [node], those that it declares too, before it [onDeclare] with the latter and [onAddress] with the one in `&x`. */
    internal fun names(node: GoNode, onDeclare: (String) -> Unit = {}, onAddress: (String) -> Unit = {}, onName: (String) -> Unit = {}) = Walk(onAddress = onAddress, onDeclare = onDeclare, onName = onName).node(node)

    /** P-818: calls [onNode] with every statement and expression in [node], an outer one before those in it. */
    internal fun nodes(node: GoNode, onNode: (GoNode) -> Unit) = Walk(onNode = onNode, onName = {}).node(node)

    /** Calls [onName] with every identifier, declared name and type-switch binding under a node (and [FUNC_LIT] for a function literal), in source order; before it [onSelected] with the name in `x.sel`
     * [onRead] with the one in `*x`, [onAddress] with the one in `&x` and [onDeclare] with a variable that is declared there; [onNode] with every node. */
    private class Walk(val onGoto: () -> Unit = {}, val onSelected: (String) -> Unit = {}, val onRead: (String) -> Unit = {}, val onAddress: (String) -> Unit = {}, val onDeclare: (String) -> Unit = {}, val onNode: (GoNode) -> Unit = {}, val onName: (String) -> Unit) {
        fun node(n: GoNode) { when (n) { is GoStmt -> stmt(n); is GoExpr -> expr(n); else -> {} } }

        fun stmt(s: GoStmt) {
            onNode(s)
            when (s) {
                is Block -> s.stmts.forEach(::stmt)
                is ExprStmt -> expr(s.expr)
                is Assign -> { if (s.op == ":=") s.lhs.forEach { (it as? Ident)?.let { v -> onDeclare(v.name) } }; s.lhs.forEach(::expr); s.rhs.forEach(::expr) }
                is IncDec -> expr(s.x)
                is VarStmt -> { onDeclare(s.name); s.more.forEach(onDeclare); onName(s.name); s.more.forEach(onName); s.init?.let(::expr) }
                is If -> { s.init?.let(::stmt); expr(s.cond); stmt(s.then); s.els?.let(::stmt) }
                is For -> { s.init?.let(::stmt); s.cond?.let(::expr); s.post?.let(::stmt); stmt(s.body) }
                is ForRange -> { if (s.define) listOf(s.key, s.value).forEach { (it as? Ident)?.let { v -> onDeclare(v.name) } }; s.key?.let(::expr); s.value?.let(::expr); expr(s.x); stmt(s.body) }
                is Switch -> { s.init?.let(::stmt); s.tag?.let(::expr); s.cases.forEach { c -> c.exprs?.forEach(::expr); c.body.forEach(::stmt) } }
                is TypeSwitch -> { s.init?.let(::stmt); s.bind?.let { onDeclare(it); onName(it) }; expr(s.x); s.cases.forEach { c -> c.body.forEach(::stmt) } }
                is Select -> s.cases.forEach { c -> c.comm?.let(::stmt); c.body.forEach(::stmt) }
                is Return -> s.results.forEach(::expr)
                is Labeled -> stmt(s.stmt)
                is Go -> expr(s.call)
                is Defer -> expr(s.call)
                is Send -> { expr(s.ch); expr(s.value) }
                is Goto -> onGoto()
                is Break, is Continue -> {}
            }
        }

        fun expr(e: GoExpr) {
            onNode(e)
            when (e) {
                is Ident -> onName(e.name)
                is FuncLit -> { onName(FUNC_LIT); e.sig.params.forEach { p -> p.name?.let { onDeclare(it); onName(it) } }; stmt(e.body) }
                is BasicLit, is TypeExpr -> {}
                is CompositeLit -> e.elts.forEach(::expr)
                is Call -> { expr(e.fn); e.args.forEach(::expr) }
                is Selector -> { (e.x as? Ident)?.let { onSelected(it.name) }; expr(e.x) }
                is Index -> { expr(e.x); e.indices.forEach(::expr) }
                is Slice -> { expr(e.x); e.lo?.let(::expr); e.hi?.let(::expr); e.max?.let(::expr) }
                is TypeAssert -> expr(e.x)
                is Unary -> { if (e.op == "&") (e.x as? Ident)?.let { onAddress(it.name) }; expr(e.x) }
                is Binary -> { expr(e.l); expr(e.r) }
                is Paren -> expr(e.x)
                is Star -> { (e.x as? Ident)?.let { onRead(it.name) }; expr(e.x) }
                is KeyValue -> { expr(e.key); expr(e.value) }
                is Conversion -> expr(e.x)
            }
        }
    }

    // ------------------------------------------------------------ dense `_t<n>`

    /** The `_t<n>` names of one function in order of appearance, and their new names `_t1`, `_t2`, ... */
    private class Renumbering : Mapping() {
        private val names = LinkedHashMap<String, String>()

        private fun see(n: String) { if (TEMP.matches(n) && n !in names) names[n] = "_t${names.size + 1}" }

        fun stmt(s: GoStmt) = Walk(onName = ::see).stmt(s)
        fun expr(e: GoExpr) = Walk(onName = ::see).expr(e)

        override fun n(name: String): String = names[name] ?: name

        fun applyTo(s: GoStmt): GoStmt = if (names.all { (k, v) -> k == v }) s else rs(s)
        fun applyTo(e: GoExpr): GoExpr = if (names.all { (k, v) -> k == v }) e else re(e)
    }

    private class Renaming(private val from: String, private val to: String) : Mapping() {
        /** A function literal reads [from] and has a variable of that name as well. */
        var clash = false
            private set

        override fun n(name: String): String = if (name == from) to else name

        /** The numbers of the temporaries start again in a function literal: one that declares [from] means its own. */
        override fun re(e: GoExpr): GoExpr {
            if (e is FuncLit) when (declares(e, from)) {
                true -> return e
                false -> clash = clash || declaredIn(e, from)
                null -> {}
            }
            return super.re(e)
        }
    }

    /** Whether the first mention of [name] under [n], outside the function literals of a statement, declares it; null without a mention. */
    private fun declares(n: GoNode, name: String): Boolean? {
        var first: Boolean? = null
        var literals = 0
        Walk(onDeclare = { if (it == name && first == null && (n is FuncLit || literals == 0)) first = true }) {
            if (it == FUNC_LIT) literals++
            if (it == name && first == null) first = false
        }.node(n)
        return first
    }

    private fun declaredIn(n: GoNode, name: String): Boolean {
        var found = false
        Walk(onDeclare = { if (it == name) found = true }) {}.node(n)
        return found
    }

    /** `*name` is `name` ([Cleaner.unboxed]). */
    private class Unboxing(private val name: String) : Mapping() {
        override fun re(e: GoExpr): GoExpr = read(e) ?: (e as? Paren)?.let { read(it.x) } ?: super.re(e)

        private fun read(e: GoExpr): GoExpr? = ((e as? Star)?.x as? Ident)?.takeIf { it.name == name }
    }

    /** A copy of a statement or an expression with other names or operands. */
    internal abstract class Mapping {
        open fun n(name: String): String = name

        /** The statements of a block or a case. */
        open fun list(stmts: List<GoStmt>): List<GoStmt> = stmts.map(::rs)

        fun rb(b: Block): Block = b.copy(stmts = list(b.stmts))

        open fun rs(s: GoStmt): GoStmt = when (s) {
            is Block -> rb(s)
            is ExprStmt -> s.copy(expr = re(s.expr))
            is Assign -> s.copy(lhs = s.lhs.map(::re), rhs = s.rhs.map(::re))
            is IncDec -> s.copy(x = re(s.x))
            is VarStmt -> s.copy(name = n(s.name), init = s.init?.let(::re), more = s.more.map(::n))
            is If -> s.copy(init = s.init?.let(::rs), cond = re(s.cond), then = rb(s.then), els = s.els?.let(::rs))
            is For -> s.copy(init = s.init?.let(::rs), cond = s.cond?.let(::re), post = s.post?.let(::rs), body = rb(s.body))
            is ForRange -> s.copy(key = s.key?.let(::re), value = s.value?.let(::re), x = re(s.x), body = rb(s.body))
            is Switch -> s.copy(init = s.init?.let(::rs), tag = s.tag?.let(::re), cases = s.cases.map { c -> c.copy(exprs = c.exprs?.map(::re), body = list(c.body)) })
            is TypeSwitch -> s.copy(init = s.init?.let(::rs), bind = s.bind?.let(::n), x = re(s.x), cases = s.cases.map { c -> c.copy(body = list(c.body)) })
            is Select -> s.copy(cases = s.cases.map { c -> c.copy(comm = c.comm?.let(::rs), body = list(c.body)) })
            is Return -> s.copy(results = s.results.map(::re))
            is Labeled -> s.copy(stmt = rs(s.stmt))
            is Go -> s.copy(call = re(s.call) as Call)
            is Defer -> s.copy(call = re(s.call) as Call)
            is Send -> s.copy(ch = re(s.ch), value = re(s.value))
            is Break, is Continue, is Goto -> s
        }

        open fun re(e: GoExpr): GoExpr = when (e) {
            is Ident -> n(e.name).let { if (it == e.name) e else e.copy(name = it) }
            is FuncLit -> e.copy(sig = e.sig.copy(params = e.sig.params.map { p -> p.copy(name = p.name?.let(::n)) }), body = rb(e.body))
            is BasicLit, is TypeExpr -> e
            is CompositeLit -> e.copy(elts = e.elts.map(::re))
            is Call -> e.copy(fn = re(e.fn), args = e.args.map(::re))
            is Selector -> e.copy(x = re(e.x))
            is Index -> e.copy(x = re(e.x), indices = e.indices.map(::re))
            is Slice -> e.copy(x = re(e.x), lo = e.lo?.let(::re), hi = e.hi?.let(::re), max = e.max?.let(::re))
            is TypeAssert -> e.copy(x = re(e.x))
            is Unary -> e.copy(x = re(e.x))
            is Binary -> e.copy(l = re(e.l), r = re(e.r))
            is Paren -> e.copy(x = re(e.x))
            is Star -> e.copy(x = re(e.x))
            is KeyValue -> e.copy(key = re(e.key), value = re(e.value))
            is Conversion -> e.copy(x = re(e.x))
        }
    }
}
