package gokotlin.backend.codegen

import gokotlin.goast.*

/**
 * P-348 (ADR-0055 phase 2): the uses of an `rt.Opt[X]` read that take the Opt itself. The Go form of an expression whose Kotlin type is a nullable struct value
 * (`Segment?`) is the box `*Segment` of D12; a read of a local, parameter, field or result that is an `rt.Opt[Segment]` is first the box `o.Ptr()` (IrToGo's
 * `optPtr`, given here by identity in [boxes]), which is right wherever it goes. Where the use only looks at the box, the box goes again:
 *
 * | the use of `o.Ptr()`           | becomes                 |
 * |--------------------------------|-------------------------|
 * | `o.Ptr() == nil` / `!= nil`    | `o.IsNull()` / `!o.IsNull()` |
 * | `*o.Ptr()` (a smart cast)      | `o.Value()`             |
 * | `o.Ptr().Len()`, `o.Ptr().Stop` (a member of the smart-cast value) | `o.Value().Len()`, `o.Value().Stop` |
 * | `rt.Deref(o.Ptr())` (`x!!`)    | `o.Get()`               |
 * | `rt.OptBox(o.Ptr())`           | `o`                     |
 * | `rt.AnyOrNil(o.Ptr())`         | `o.Any()`               |
 * | `rt.Str(o.Ptr())` (a template), `rt.ToString(rt.IfaceOrNil[any](o.Ptr()))` (`println`) | `rt.ToString(o)` |
 * | `rt.EqVal(o.Ptr(), v)`         | `o == rt.Some(v)`       |
 * | `rt.EqPtr(o.Ptr(), q.Ptr())`   | `o == q`                |
 * | `!rt.EqVal(...)`, `!rt.EqPtr(...)` of the two above | `o != rt.Some(v)`, `o != q` |
 * | `rt.BoxValue[I](o.Ptr())` (into an interface the value class implements) | `rt.OptValue[I](o)` |
 * | `rt.EqValEquals(o.Ptr(), v)`, `rt.EqPtrEquals(o.Ptr(), q.Ptr())` (an `X` whose `==` is its `Equals`) | `rt.EqOptValEquals(o, v)`, `rt.EqOptEquals(o, q)` |
 * | `o.Ptr()` as a statement, `_ = o.Ptr()` | `o`            |
 *
 * Each rewrite evaluates `o` (and `v`) once and in the same order, and gives the same answer: a null Opt is the zero `rt.Opt[X]{}` (every constructor in
 * rt/opt.go makes that one), so Go's `==` of two Opts of a Go-comparable `X` is Kotlin's `==` (`rt.EqVal` / `rt.EqPtr` are only used for such an `X`).
 * A smart cast reads `Value()`, and so does a member of the box (Go dereferences it): Kotlin only allows either where the value is not null. Anything else keeps
 * the box. Nothing here is per compilation: [boxes]
 * belongs to the generator of one file.
 */
object OptReads {
    fun decls(decls: List<GoDecl>, boxes: Set<GoExpr>, rt: String, calls: Set<GoExpr> = emptySet(), splits: Set<GoExpr> = emptySet(), plain: Set<GoExpr> = emptySet()): List<GoDecl> {
        if (boxes.isEmpty()) return decls
        val r = Rewrite(boxes, rt, calls, splits, plain)
        return decls.map { d ->
            when (d) {
                is FuncDecl -> d.copy(body = r.block(d.body))
                is VarDecl -> d.init?.let { d.copy(init = r.expr(it)) } ?: d
                else -> d
            }
        }
    }

    /**
     * [calls]: the Opts `rt.MakeOpt(f())` of the calls of functions with the results `(X, bool)` (P-374), by identity; [splits]: the Opts `rt.MakeOpt(b, ok)` of a
     * local that holds such results, whose value is `b` and whose null test is `!ok` (b is the zero `X` where ok is false, as `Value()` of a null Opt is).
     * [plain]: the boxes of [boxes] that hold no struct value (the `Int?` parameter of an override of a `T?`, P-487): their `rt.EqVal` / `rt.EqPtr` stay.
     */
    private class Rewrite(private val boxes: Set<GoExpr>, private val rt: String, private val calls: Set<GoExpr>, private val splits: Set<GoExpr>, private val plain: Set<GoExpr>) {
        /** The Opt `o` of a box `o.Ptr()` that [boxes] holds, else null. */
        private fun opt(e: GoExpr): GoExpr? = if (e in boxes) ((e as Call).fn as Selector).x else null

        private fun method(o: GoExpr, name: String, pos: SourcePos?): GoExpr = Call(Selector(o, name, pos), pos = pos)

        /** `o.Value()` of the Opt [o] (not yet rewritten): `b` of a split local's `rt.MakeOpt(b, ok)`. */
        private fun value(o: GoExpr, pos: SourcePos?): GoExpr = if (o in splits) (o as Call).args[0] else method(expr(o), "Value", pos)

        /** `o.IsNull()` of the Opt [o] (not yet rewritten), [negated] `!o.IsNull()`: `!ok` / `ok` of a split local's `rt.MakeOpt(b, ok)`. */
        private fun isNull(o: GoExpr, negated: Boolean, pos: SourcePos?): GoExpr {
            if (o in splits) { val ok = (o as Call).args[1]; return if (negated) ok else Unary("!", ok, pos) }
            val test = method(expr(o), "IsNull", pos)
            return if (negated) Unary("!", test, pos) else test
        }

        private fun rtCall(c: Call, name: String): Boolean {
            val fn = c.fn as? Selector ?: return false
            return fn.sel == name && (fn.x as? Ident)?.name == rt && !c.ellipsis
        }

        fun block(b: Block): Block = b.copy(stmts = b.stmts.map(::stmt))

        private fun stmt(s: GoStmt): GoStmt = when (s) {
            is Block -> block(s)
            // `f().Ptr()` as a statement: the call alone (a box of a name is a call, and stays one: a name alone is no Go statement); `rt.MakeOpt(f())` is `f()` (P-374)
            is ExprStmt -> s.copy(expr = opt(s.expr)?.takeIf { it is Call }?.let { o -> if (o in calls) expr((o as Call).args.single()) else expr(o) } ?: expr(s.expr))
            is Assign -> s.copy(lhs = s.lhs.map(::expr), rhs = s.rhs.mapIndexed { i, x ->
                // `_ = o.Ptr()`: the value is dropped, so is the box
                if (s.op == "=" && (s.lhs.getOrNull(i) as? Ident)?.name == "_") opt(x)?.let(::expr) ?: expr(x) else expr(x)
            })
            is IncDec -> s.copy(x = expr(s.x))
            is VarStmt -> s.copy(init = s.init?.let(::expr))
            is If -> s.copy(init = s.init?.let(::stmt), cond = expr(s.cond), then = block(s.then), els = s.els?.let(::stmt))
            is For -> s.copy(init = s.init?.let(::stmt), cond = s.cond?.let(::expr), post = s.post?.let(::stmt), body = block(s.body))
            is ForRange -> s.copy(key = s.key?.let(::expr), value = s.value?.let(::expr), x = expr(s.x), body = block(s.body))
            is Switch -> s.copy(init = s.init?.let(::stmt), tag = s.tag?.let(::expr), cases = s.cases.map { c -> c.copy(exprs = c.exprs?.map(::expr), body = c.body.map(::stmt)) })
            is TypeSwitch -> s.copy(init = s.init?.let(::stmt), x = expr(s.x), cases = s.cases.map { c -> c.copy(body = c.body.map(::stmt)) })
            is Select -> s.copy(cases = s.cases.map { c -> c.copy(comm = c.comm?.let(::stmt), body = c.body.map(::stmt)) })
            is Return -> s.copy(results = s.results.map(::expr))
            is Labeled -> s.copy(stmt = stmt(s.stmt))
            is Go -> s.copy(call = expr(s.call) as Call)
            is Defer -> s.copy(call = expr(s.call) as Call)
            is Send -> s.copy(ch = expr(s.ch), value = expr(s.value))
            is Break, is Continue, is Goto -> s
        }

        fun expr(e: GoExpr): GoExpr = when (e) {
            is FuncLit -> e.copy(body = block(e.body))
            is Ident, is BasicLit, is TypeExpr -> e
            is CompositeLit -> e.copy(elts = e.elts.map(::expr))
            is Call -> call(e)
            is Selector -> e.copy(x = opt(e.x)?.let { o -> value(o, e.x.pos) } ?: expr(e.x))
            is Index -> e.copy(x = expr(e.x), indices = e.indices.map(::expr))
            is Slice -> e.copy(x = expr(e.x), lo = e.lo?.let(::expr), hi = e.hi?.let(::expr), max = e.max?.let(::expr))
            is TypeAssert -> e.copy(x = expr(e.x))
            is Unary -> unary(e)
            is Binary -> binary(e)
            // `(*o.Ptr()).Len()`: the call needs no parentheses
            is Paren -> (e.x as? Star)?.let { s -> opt(s.x)?.let { o -> value(o, s.pos) } } ?: e.copy(x = expr(e.x))
            is Star -> opt(e.x)?.let { o -> value(o, e.pos) } ?: e.copy(x = expr(e.x))
            is KeyValue -> e.copy(key = expr(e.key), value = expr(e.value))
            is Conversion -> e.copy(x = expr(e.x))
        }

        /** `!rt.EqVal(o.Ptr(), v)` that became `o == rt.Some(v)` is `o != rt.Some(v)`. */
        private fun unary(e: Unary): GoExpr {
            val x = expr(e.x)
            return if (e.op == "!" && e.x is Call && x is Binary && x.op == "==") x.copy(op = "!=", pos = e.pos) else e.copy(x = x)
        }

        private fun binary(e: Binary): GoExpr {
            if (e.op == "==" || e.op == "!=") {
                val o = if ((e.r as? Ident)?.name == "nil") opt(e.l) else if ((e.l as? Ident)?.name == "nil") opt(e.r) else null
                if (o != null) return isNull(o, e.op == "!=", e.pos)
            }
            return e.copy(l = expr(e.l), r = expr(e.r))
        }

        private fun call(c: Call): GoExpr {
            val first = c.args.firstOrNull()?.let(::opt)
            if (first != null) {
                val o = expr(first)
                when {
                    c.args.size == 1 && rtCall(c, "Deref") -> return method(o, "Get", c.pos)
                    c.args.size == 1 && rtCall(c, "OptBox") -> return o
                    c.args.size == 1 && rtCall(c, "AnyOrNil") -> return method(o, "Any", c.pos)
                    c.args.size == 1 && rtCall(c, "Str") -> return Call(Selector(Ident(rt, c.pos), "ToString", c.pos), listOf(o), pos = c.pos)
                    c.args.size == 2 && rtCall(c, "EqVal") && c.args[0] !in plain ->
                        return Binary("==", o, Call(Selector(Ident(rt, c.pos), "Some", c.pos), listOf(expr(c.args[1])), pos = c.pos), c.pos)
                    c.args.size == 2 && rtCall(c, "EqPtr") && c.args[0] !in plain -> opt(c.args[1])?.let { q -> return Binary("==", o, expr(q), c.pos) }
                    c.args.size == 2 && rtCall(c, "EqValEquals") -> return Call(Selector(Ident(rt, c.pos), "EqOptValEquals", c.pos), listOf(o, expr(c.args[1])), pos = c.pos)
                    c.args.size == 2 && rtCall(c, "EqPtrEquals") -> opt(c.args[1])?.let { q -> return Call(Selector(Ident(rt, c.pos), "EqOptEquals", c.pos), listOf(o, expr(q)), pos = c.pos) }
                }
            }
            // `rt.BoxValue[Sized](o.Ptr())`, the value into an interface: `rt.OptValue[Sized](o)`
            if (c.args.size == 1 && rtCall(c, "BoxValue")) opt(c.args[0])?.let { o -> return c.copy(fn = (c.fn as Selector).copy(sel = "OptValue"), args = listOf(expr(o))) }
            // `rt.ToString(rt.IfaceOrNil[any](o.Ptr()))`: rt.ToString reads an Opt as its value or null
            if (c.args.size == 1 && rtCall(c, "ToString")) {
                val inner = c.args[0] as? Call
                val o = inner?.takeIf { it.args.size == 1 && rtCall(it, "IfaceOrNil") }?.let { opt(it.args[0]) }
                if (o != null) return c.copy(args = listOf(expr(o)))
            }
            return c.copy(fn = expr(c.fn), args = c.args.map(::expr))
        }
    }
}
