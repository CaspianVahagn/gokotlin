package gokotlin.goast

/**
 * A Go build constraint expression (`//go:build` line, P-126, ADR-0042): tags, `!`, `&&`, `||` and parentheses, with the precedence of Go (`!` before `&&` before `||`).
 * A tag is a letter, digit, `_` or `.` sequence. The same grammar as `go/build/constraint`, without the obsolete `// +build` form.
 */
sealed interface BuildConstraint {
    data class Tag(val name: String) : BuildConstraint
    data class Not(val x: BuildConstraint) : BuildConstraint
    data class And(val a: BuildConstraint, val b: BuildConstraint) : BuildConstraint
    data class Or(val a: BuildConstraint, val b: BuildConstraint) : BuildConstraint

    /** The tags that occur in this expression, sorted. */
    fun tags(): java.util.SortedSet<String> = java.util.TreeSet<String>().also { collect(it) }

    private fun collect(into: MutableSet<String>) {
        when (this) {
            is Tag -> into += name
            is Not -> x.collect(into)
            is And -> { a.collect(into); b.collect(into) }
            is Or -> { a.collect(into); b.collect(into) }
        }
    }

    fun eval(tag: (String) -> Boolean): Boolean = when (this) {
        is Tag -> tag(name)
        is Not -> !x.eval(tag)
        is And -> a.eval(tag) && b.eval(tag)
        is Or -> a.eval(tag) || b.eval(tag)
    }

    companion object {
        class SyntaxError(message: String) : Exception(message)

        /** The parsed [expr]; throws [SyntaxError] with a message that names the problem. */
        fun parse(expr: String): BuildConstraint = Parser(expr).parseAll()

        /** The reason why [expr] is not a build constraint, or null when it is one. */
        fun problem(expr: String): String? = try { parse(expr); null } catch (e: SyntaxError) { e.message }

        private class Parser(val s: String) {
            var i = 0

            fun parseAll(): BuildConstraint {
                val e = or()
                ws()
                if (i < s.length) throw SyntaxError("unexpected '${s[i]}' at position ${i + 1} of the constraint")
                return e
            }

            fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

            fun or(): BuildConstraint {
                var l = and()
                while (true) { ws(); if (s.startsWith("||", i)) { i += 2; l = Or(l, and()) } else return l }
            }

            fun and(): BuildConstraint {
                var l = not()
                while (true) { ws(); if (s.startsWith("&&", i)) { i += 2; l = And(l, not()) } else return l }
            }

            fun not(): BuildConstraint {
                ws()
                if (i < s.length && s[i] == '!') { i++; return Not(not()) }
                if (i < s.length && s[i] == '(') {
                    i++
                    val e = or()
                    ws()
                    if (i >= s.length || s[i] != ')') throw SyntaxError("missing ')' in the constraint")
                    i++
                    return e
                }
                val start = i
                while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' || s[i] == '.')) i++
                if (i == start) throw SyntaxError(if (i >= s.length) "the constraint ends where a tag is expected" else "unexpected '${s[i]}' at position ${i + 1} of the constraint, a tag is expected")
                return Tag(s.substring(start, i))
            }
        }
    }
}
