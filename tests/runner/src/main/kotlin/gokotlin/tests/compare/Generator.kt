package gokotlin.tests.compare

import kotlin.random.Random

private val VARIABLES = setOf("Ref", "Var", "Val")

/** One token of a [Rule]. */
internal sealed interface Token {
    data class Text(val text: String) : Token
    /** `` `T` ``; [kind]: "" an expression, "!" a pure one, "Ref", "Var", "Val" a variable. [enclosed]: brackets or commas stand on both sides, so the expression needs no parentheses. [typed]: Kotlin knows the type from the text around it. */
    data class Hole(val kind: String, val type: Type, val enclosed: Boolean, val typed: Boolean) : Token
    data class Bind(val type: Type, val mutable: Boolean, val after: Boolean, val name: String?) : Token
    data class TypeText(val type: Type) : Token
    data class Narrow(val type: Type) : Token
    /** `{`, with the result of a function body, or [closure] for a lambda that is not inlined. */
    data class Open(val result: Type?, val closure: Boolean) : Token
    data object Close : Token
    data object Arrow : Token
}

/** A line of [RULES], read. */
internal class Rule(val flags: Set<String>, val type: Type, val tokens: List<Token>, val weight: Int = 1) {
    val atom: Boolean = isAtom(tokens)

    /** It has a place where nothing may happen: the calls of its lambda are not Kotlin's promise. */
    val pure: Boolean = tokens.any { it is Token.Hole && it.kind == "!" }

    /** An expression without a space outside of brackets and strings, such as `f(a, b).map { }`, is one operand. */
    private fun isAtom(tokens: List<Token>): Boolean {
        val text = tokens.joinToString("") { when (it) { is Token.Text -> it.text; is Token.Open -> "{"; Token.Close -> "}"; Token.Arrow -> "->"; is Token.Narrow -> ""; else -> "x" } }
        var depth = 0
        var quoted = false
        for ((i, c) in text.withIndex()) when {
            c == '"' && depth == 0 -> quoted = !quoted
            quoted -> {}
            c in "({[" -> depth++
            c in ")}]" -> depth--
            depth == 0 && (text.startsWith("..", i) || c == ' ' && text.getOrNull(i + 1) != '{' || c in "-!+" && text.getOrNull(i + 1) != '!' && !text.startsWith("!!", i - 1)) -> return false
        }
        return true
    }

    companion object {
        private val FLAGS = setOf("new", "sub", "effect", "throws", "mut", "ret", "loop", "big", "huge", "times", "top")

        fun parse(line: String): Rule {
            var rest = line.trim()
            val flags = LinkedHashSet<String>()
            while (rest.substringBefore(' ') in FLAGS) { flags += rest.substringBefore(' '); rest = rest.substringAfter(' ') }
            val weight = rest.substringBefore(' ').toIntOrNull()?.also { rest = rest.substringAfter(' ') } ?: 1
            val p = Parser(rest)
            val type = p.type()
            check(p.text.startsWith(" = ", p.at)) { "no ` = ` after the type: $line" }
            return Rule(flags, type, tokens(rest.substring(p.at + 3)), weight)
        }

        fun tokens(text: String): List<Token> = Parser(text).tokens()
    }
}

/** Reads the texts of `Rules.kt`. */
internal class Parser(val text: String, var at: Int = 0) {
    fun type(): Type {
        val from = at
        while (at < text.length && (text[at].isLetterOrDigit() || text[at] == '§' || text[at] == '_')) at++
        check(at > from) { "no type at $from: $text" }
        var t = Type(text.substring(from, at))
        if (text.startsWith("<", at)) {
            val args = ArrayList<Type>()
            do { at++; while (text[at] == ' ') at++; args += type() } while (text[at] == ',')
            check(text[at] == '>') { "no `>` at $at: $text" }
            at++
            t = Type(t.name, args)
        }
        while (text.startsWith("?", at) && !text.startsWith("?.", at) && !text.startsWith("?:", at)) { at++; t = Type("?", listOf(t)) }
        return t
    }

    fun tokens(): List<Token> {
        val out = ArrayList<Token>()
        val plain = StringBuilder()
        fun flush() { if (plain.isNotEmpty()) { out += Token.Text(plain.toString()); plain.clear() } }
        fun add(t: Token) { flush(); out += t }
        val groups = ArrayDeque<Group>()
        var headerOf = -1 // the group whose `->` ends the parameters of a lambda
        while (at < text.length) {
            val c = text[at]
            when {
                c == '`' -> {
                    val end = text.indexOf('`', at + 1)
                    val body = text.substring(at + 1, end)
                    val kind = if (body.startsWith("!")) "!" else body.substringBefore(' ').takeIf { it in VARIABLES }.orEmpty()
                    val before = text.substring(0, at).trimEnd()
                    val after = text.substring(end + 1).trimStart()
                    val enclosed = (before.isEmpty() || before.last() in "({[,;=" || before.endsWith("->") || before.endsWith("return")) && !before.endsWith("==") && !before.endsWith("!=") && !before.endsWith(">=") && (after.isEmpty() || after.first() in ")}],;")
                    add(Token.Hole(kind, Parser(body.removePrefix(kind).trim()).type(), enclosed, typed = before.endsWith("=") || out.any { it is Token.TypeText }))
                    at = end + 1
                }
                c == '~' -> { at++; val t = type(); check(text[at] == '~') { "no `~` at $at: $text" }; at++; add(Token.TypeText(t)) }
                c == '^' -> { at++; add(Token.Narrow(type())) }
                c == '@' && Regex("@@?!?([A-Z]|[a-z]+=).*").matches(text.substring(at)) && !text.startsWith("@Jvm", at) -> {
                    at++
                    val after = text[at] == '@'
                    if (after) at++
                    val mutable = text[at] == '!'
                    if (mutable) at++
                    val name = Regex("^([a-z]+)=").find(text.substring(at))?.groupValues?.get(1)
                    if (name != null) at += name.length + 1
                    add(Token.Bind(type(), mutable, after, name))
                }
                c == '{' && text.getOrNull(at - 1) == '$' -> { plain.append(c); at++; groups.addLast(Group.TEMPLATE) }
                c == '{' -> {
                    val closure = plain.endsWith("%")
                    if (closure) plain.setLength(plain.length - 1)
                    at++
                    val result = if (text.startsWith(":", at)) { at++; type() } else null
                    groups.addLast(if (isLong(at)) Group.LINES else Group.LINE)
                    add(Token.Open(result, closure))
                    if (Regex("^ \\(?[@_].*?->").containsMatchIn(text.substring(at))) headerOf = groups.size
                    else if (groups.last() == Group.LINES) plain.append('\n')
                }
                c == '}' -> {
                    at++
                    when (groups.removeLast()) {
                        Group.TEMPLATE -> plain.append(c)
                        Group.LINES -> { plain.append('\n'); add(Token.Close) }
                        Group.LINE -> add(Token.Close)
                    }
                }
                text.startsWith("->", at) -> {
                    add(Token.Arrow)
                    at += 2
                    if (headerOf == groups.size) { headerOf = -1; if (groups.last() == Group.LINES) plain.append('\n') }
                }
                text.startsWith(";;", at) -> { plain.append(";\n"); at += 2 }
                c == ';' -> { plain.append('\n'); at++ }
                else -> { plain.append(c); at++ }
            }
        }
        flush()
        return out
    }

    /** A pair of braces: of a string template, of statements that get a line each, or of one expression. */
    private enum class Group { TEMPLATE, LINES, LINE }

    /** Whether the group that begins at [from] has statements of its own (a `;` or a block outside of nested groups). */
    private fun isLong(from: Int): Boolean {
        var depth = 0
        for (i in from until text.length) when (text[i]) {
            '{' -> depth++
            '}' -> if (depth-- == 0) return false
            ';' -> if (depth == 0) return true
            '`' -> if (depth == 0 && text.startsWith("`Block`", i)) return true
        }
        return false
    }
}

/** A generated program: the tree and its text, a file of the package [name]. */
class Program(val name: String, val tree: Node) {
    val text: String by lazy { "package $name\n\n" + PROLOGUE.trimStart() + "\n" + tree.render() }

    companion object {
        /** What every program has: a log of the evaluation order, and the kind of an exception (the messages of the runtime differ, `docs/dialect.md`). */
        val PROLOGUE = $$"""
class Oops(message: String) : Exception(message) { override fun toString() = "Oops($message)" }

var trace = ""

fun log(s: String) { trace += "$s " }

fun <T> t(n: Int, v: T): T { log("$n"); return v }

fun attempt(name: String, body: () -> Unit) {
    try {
        body()
    } catch (e: Throwable) {
        println("$name: " + when (e) {
            is Oops -> "$e"
            is NumberFormatException -> "NumberFormat"
            is IllegalArgumentException -> "IllegalArgument"
            is IllegalStateException -> "IllegalState"
            is IndexOutOfBoundsException -> "IndexOutOfBounds"
            is NoSuchElementException -> "NoSuchElement"
            is ArithmeticException -> "Arithmetic"
            is ClassCastException -> "ClassCast"
            is NullPointerException -> "NullPointer"
            is UnsupportedOperationException -> "UnsupportedOperation"
            else -> "another exception"
        })
    }
    println("$name [$trace]")
    trace = ""
}
"""
    }
}

/**
 * Generates one program from [seed] and [index]; the same two numbers give the same program on every machine. It has some declarations of [DECLARATIONS], then functions `case1`, `case2`, ...
 * whose statements and expressions are made from [RULES], and `program()`, which calls them. Every value that a case computes is printed, sets and maps sorted.
 */
class Generator(seed: Long, private val index: Int) {
    private val name = "s${seed}p%04d".format(index)
    private val random = Random(seed * 1_000_003 + index)

    private class Variable(val name: String, val type: Type, val mutable: Boolean, val level: Int)

    /** What the place of an expression allows. [walks]: a collection is being walked, so none may be changed. */
    private data class Context(val pure: Boolean = false, val walks: Boolean = false, val result: Type? = null, val loop: Boolean = false, val inline: Boolean = false)

    private class ClassType(val name: String, val generic: Boolean, val traits: Set<String>)

    private val rules = COMMON.toMutableList()
    private val classes = ArrayList<ClassType>()
    private val scope = ArrayList<Variable>()
    private var level = 0
    private var context = Context()
    private var number = 0
    private var budget = 0

    fun program(): Program {
        val declarations = (1..random.nextInt(1, 6)).mapNotNull { declaration(it) }
        val globals = scope.size
        val cases = (1..CASES).map { n ->
            context = Context(result = Type.UNIT)
            level = 1
            val body = body()
            while (scope.size > globals) scope.removeLast()
            Node(Type.DECL, listOf("fun case$n() {\n", body, "}\n\n"))
        }
        val calls = (1..CASES).map { Node(Type.STMT, listOf("attempt(\"case$it\") { case$it() }\n")) }
        return Program(name, Node(Type("File"), declarations + cases + listOf("fun program() {\n") + calls + "}\n"))
    }

    /** Some variables that can change, statements, then every variable they declare. */
    private fun body(): Node {
        val from = scope.size
        val statements = List(random.nextInt(1, 4)) { budget = BUDGET / 4; variable() } + List(random.nextInt(2, 5)) { budget = BUDGET; statement(4) { "ret" !in it.flags && "throws" !in it.flags } }
        return block(statements, from, 100)
    }

    /** [statements], and behind them the variables they declare printed ([percent] of them: a variable that nothing reads is a case too). */
    private fun block(statements: List<Node>, from: Int, percent: Int) =
        Type.block(statements + scope.drop(from).filter { visible(it) && random.nextInt(100) < percent }.mapNotNull { show(it) })

    /** A `var` at the start of a case, often one of a type that the rules walk. */
    private fun variable(): Node {
        val type = if (random.nextBoolean()) pick('A', 2) else listOf(Type.TINY, Type("List", listOf(pick('A', 1))), Type("One", listOf(pick('K', 0))), Type("OneMap", listOf(pick('K', 0), pick('A', 0)))).random(random)
        return instantiate(VARIABLE, hashMapOf("A" to type), 1)!!
    }

    private fun declaration(n: Int): Node? {
        if (random.nextInt(4) == 0) return instantiate(rules.filter { "top" in it.flags }.random(random), HashMap(), 3)?.let { Node(Type.DECL, listOf(it, "\n\n")) }
        val block = TEMPLATES.random(random)
        val members = MEMBERS.shuffled(random)
        fun named(s: String) = s.replace("§", "$n").replace("%1", members[0]).replace("%2", members[1])
        val types = HashMap<String, Type>()
        context = Context()
        val node = instantiate(Rule(emptySet(), Type.DECL, Rule.tokens(named(block[0]))), types, 2) ?: return null
        for (line in block.drop(1).map { named(it) }) {
            if (line.startsWith("type ")) {
                val p = Parser(line, 5)
                val t = p.type()
                classes += ClassType(t.name, t.args.isNotEmpty(), line.substring(p.at).split(' ').toSet())
            } else rules += Rule.parse(line).let { r -> Rule(r.flags, fixed(r.type, types), r.tokens.map { fixed(it, types) }, r.weight) }
        }
        return Node(Type.DECL, listOf(node, "\n\n"))
    }

    /** The type variables of a declaration are its own in its rules too; `X` and `Y` stay variables. */
    private fun fixed(t: Type, types: MutableMap<String, Type>): Type = when {
        isVariable(t) && t.name.first() !in "XY" -> types.getOrPut(t.name) { pick(t.name.first(), 1) }
        else -> Type(t.name, t.args.map { fixed(it, types) })
    }

    private fun fixed(t: Token, types: MutableMap<String, Type>): Token = when (t) {
        is Token.Hole -> t.copy(type = fixed(t.type, types))
        is Token.Bind -> t.copy(type = fixed(t.type, types))
        is Token.TypeText -> Token.TypeText(fixed(t.type, types))
        is Token.Narrow -> Token.Narrow(fixed(t.type, types))
        is Token.Open -> t.copy(result = t.result?.let { fixed(it, types) })
        else -> t
    }

    // --- types

    /** A type for a type variable of the kind [kind]. */
    private fun pick(kind: Char, depth: Int): Type {
        val own = (if (kind == 'K' && depth <= 0) emptyList() else classes).filter { c -> when (kind) { 'K' -> "key" in c.traits; 'C' -> "order" in c.traits; 'H' -> "hash" in c.traits; else -> true } }
        if (own.isNotEmpty() && random.nextInt(if (kind == 'K') 8 else 3) == 0) return own.random(random).let { c -> Type(c.name, if (c.generic) listOf(pick('S', depth - 1)) else emptyList()) }
        val simple = when (kind) {
            'K' -> listOf("Int", "Int", "String", "String", "Char", "Boolean", "Long")
            'C' -> listOf("Int", "Int", "String", "String", "Char", "Long", "Double")
            else -> listOf("Int", "Int", "Int", "Int", "String", "String", "String", "Boolean", "Char", "Long", "Double")
        }
        if (depth <= 0 || kind in "KC" || random.nextInt(5) < 3) return Type(simple.random(random))
        val inner = if (kind in "SH") kind else 'A'
        val options = listOf("List", "List", "?", "?", "Pair") + (if (kind in "SH") emptyList() else listOf("Set", "Map", "One", "OneMap"))
        return when (val o = options.random(random)) {
            "?" -> if (kind in "NH") Type(simple.random(random)) else Type("?", listOf(pick(if (kind == 'S') 'S' else 'N', depth - 1).let { if (it.name == "?") Type.INT else it }))
            "List" -> if (kind == 'E') Type.STRING else Type("List", listOf(pick(inner, depth - 1)))
            "Pair" -> Type("Pair", listOf(pick(inner, depth - 1), pick(inner, depth - 1)))
            "Set", "One" -> if (kind == 'E') Type.INT else Type(o, listOf(pick('K', 0)))
            else -> if (kind == 'E') Type.INT else Type(o, listOf(pick('K', 0), pick('A', depth - 1)))
        }
    }

    private fun fits(kind: Char, t: Type): Boolean = when (kind) {
        'N' -> t.name != "?" && t.name != "Any"
        'E' -> t.name !in COLLECTIONS && !(t.name == "?" && t.args[0].name in COLLECTIONS)
        'K' -> t.name in setOf("Int", "String", "Char", "Boolean", "Long") || classes.any { it.name == t.name && "key" in it.traits }
        'C' -> t.name in setOf("Int", "String", "Char", "Long", "Double") || classes.any { it.name == t.name && "order" in it.traits }
        'S' -> t.name !in setOf("Set", "Map", "One", "OneMap") && t.name !in SPECIAL && t.args.all { fits('S', it) }
        'H' -> t.name in setOf("Int", "String", "Char", "Boolean", "Long", "Double", "List", "Pair") && t.args.all { fits('H', it) } || classes.any { it.name == t.name && "hash" in it.traits }
        else -> t.name != "Any"
    }

    /** Whether [type] is what [pattern] says, with the type variables of [types], which gets the new ones. */
    private fun unify(pattern: Type, type: Type, types: MutableMap<String, Type>): Boolean = when {
        isVariable(pattern) -> types[pattern.name]?.let { it == type } ?: (fits(pattern.name[0], type) && type.name !in SPECIAL).also { if (it) types[pattern.name] = type }
        else -> pattern.name == type.name && pattern.args.size == type.args.size && pattern.args.indices.all { unify(pattern.args[it], type.args[it], types) }
    }

    private fun substitute(t: Type, types: MutableMap<String, Type>): Type = when {
        isVariable(t) -> types.getOrPut(t.name) { pick(t.name[0], 2) }
        t.name == "?" -> substitute(t.args[0], types).let { if (it.name == "?") it else Type("?", listOf(it)) }
        else -> Type(t.name, t.args.map { substitute(it, types) })
    }

    // --- variables

    private fun visible(v: Variable) = scope.last { it.name == v.name } === v

    private fun variables(type: Type) = scope.filter { visible(it) && (it.type == type || type == Type.INT && it.type == Type.TINY) }

    private fun read(v: Variable): Node {
        if (v.mutable) lastRead = v
        return Node(v.type, listOf(v.name), bound = limit(v.type, stored = true))
    }

    /** The variable that can change and that the statement read last: [changed] writes it before the statement goes on, which shows a read that came too late. */
    private var lastRead: Variable? = null

    private fun changed(v: Variable, t: Type, depth: Int): Node {
        val value = small(expression(v.type, depth - 1, typed = true), limit(v.type, stored = true))
        return Node(t, listOf("run {\n${v.name} = ", value, "\n", expression(t, depth - 1), "\n}")).let { Node(t, it.parts, (it.parts[3] as Node).bound) }
    }

    /** The largest [Node.bound] of a value that is [stored] (in a variable, a collection, the result of a lambda), or that is used at once. */
    private fun limit(t: Type, stored: Boolean): Long = when (t.name) { "Int" -> 1000; "Tiny" -> 9; "List", "String", "Seq" -> if (stored) 12 else 100; else -> Long.MAX_VALUE }

    private fun newName(function: Boolean, reserved: Set<String>): String {
        val taken = scope.filter { it.level == level }.map { it.name } + reserved
        return (if (function) FUNCTION_NAMES else NAMES).filter { it !in taken }.randomOrNull(random) ?: "v${++number}"
    }

    // --- statements

    private fun statement(depth: Int, which: (Rule) -> Boolean = { true }): Node {
        budget--
        lastRead = null
        repeat(12) {
            val r = if (budget < 0 || depth <= 0) SHOW else rules.filter { it.type == Type.STMT && allowed(it) && which(it) }.weighted()
            instantiate(r, HashMap(), depth)?.let { return it }
        }
        return Node(Type.STMT, listOf("log(\"${++number}\")"))
    }

    private fun List<Rule>.weighted(): Rule {
        var n = random.nextInt(sumOf { it.weight })
        return first { r -> n -= r.weight; n < 0 }
    }

    /** Prints [v], or nothing for a function and the like. */
    private fun show(v: Variable): Node? = shown(v.type, v.name)?.let { Node(Type.STMT, listOf("println(\"${++number} ${v.name}=\${$it}\")")) }

    /** An expression for the text of a value, in which sets and maps are sorted. */
    private fun shown(t: Type, value: String): String? = when {
        fits('S', t) || t.name in setOf("Any", "Tiny", "Oops") -> value
        t.name in setOf("Set", "One", "MSet") -> "$value.map { \"\$it\" }.sorted()"
        t.name in setOf("Map", "OneMap", "MMap") -> "$value.map { (k, v) -> \"\$k=\${${shown(t.args[1], "v")}}\" }.sorted()"
        t.name in setOf("List", "MList", "Iter", "Seq", "Arr") -> shown(t.args[0], "it")?.let { "$value.map { $it }" + if (t.name == "Seq") ".toList()" else "" }
        t.name == "IntArr" -> "$value.toList()"
        t.name == "?" -> "$value?.let { ${shown(t.args[0], "it")} }"
        t.name == "Pair" -> "$value.let { (a, b) -> \"(\${${shown(t.args[0], "a")}}, \${${shown(t.args[1], "b")}})\" }"
        else -> null
    }

    private fun allowed(r: Rule): Boolean {
        val c = context
        return (!c.pure || r.flags.none { it == "effect" || it == "throws" || it == "mut" }) && !(c.walks && "mut" in r.flags) && ("ret" !in r.flags || c.result != null) && ("loop" !in r.flags || c.loop) && !(c.inline && "top" in r.flags)
    }

    // --- expressions

    private fun expression(t: Type, depth: Int, typed: Boolean = false): Node {
        budget--
        if (t == Type.UNIT) return literal(t)
        if (t == Type.TINY) {
            val v = variables(Type.TINY)
            if (v.isNotEmpty() && random.nextInt(2) == 0) return read(v.random(random))
            return if (depth <= 0 || random.nextInt(2) == 0) literal(t) else small(expression(Type.INT, depth - 1), 9)
        }
        if (!context.pure && depth >= 0 && budget > 0 && t.name != "Range" && random.nextInt(4) == 0) lastRead?.takeIf { it in scope && visible(it) }?.let { return changed(it, t, depth) }
        val v = variables(t)
        if (v.isNotEmpty() && random.nextInt(100) < (if (depth <= 0 || budget < 0) 75 else if (t.name in COLLECTIONS) 50 else 30)) return read(v.random(random))
        if (depth <= 0 || budget < 0 || random.nextInt(10) == 0) return literal(t, typed)
        if (!context.pure && random.nextInt(4) == 0) CALLS.shuffled(random).firstNotNullOfOrNull { r -> HashMap<String, Type>().takeIf { unify(r.type, t, it) }?.let { instantiate(r, it, depth, t, typed) } }?.let { return it }
        if (t == Type.INT && random.nextInt(4) == 0) return arithmetic(depth)
        val (general, special) = rules.filter { it.type != Type.STMT && it.type != Type.DECL && allowed(it) && unify(it.type, t, HashMap()) }.partition { isVariable(it.type) || it.type.name == "?" && isVariable(it.type.args[0]) }
        repeat(6) {
            val from = if (special.isEmpty() || general.isNotEmpty() && random.nextInt(2) == 0) general else special
            if (from.isEmpty()) return literal(t, typed)
            val r = from.weighted()
            instantiate(r, HashMap<String, Type>().also { unify(r.type, t, it) }, depth, t, typed)?.let { return it }
        }
        return literal(t, typed)
    }

    /** `+`, `-` and `*` keep the bounds of their operands, so that no `% 1000` stands where the value is small. */
    private fun arithmetic(depth: Int): Node {
        val a = operand(expression(Type.INT, depth - 1))
        val b = operand(expression(Type.INT, depth - 1))
        return when (random.nextInt(4)) {
            0 -> small(a, SMALL).let { x -> small(b, SMALL).let { y -> Node(Type.INT, listOf(x, " * ", y), x.bound * y.bound, atom = false) } }
            1 -> small(a, LARGE).let { x -> small(b, LARGE).let { y -> Node(Type.INT, listOf(x, " - ", y), x.bound + y.bound, atom = false) } }
            else -> small(a, LARGE).let { x -> small(b, LARGE).let { y -> Node(Type.INT, listOf(x, " + ", y), x.bound + y.bound, atom = false) } }
        }
    }

    /** [n], whose own type is a subtype of [t], with the type [t]: Kotlin would infer the subtype where the text around does not say more. */
    private fun exactly(t: Type, n: Node) = Node(t, listOf("(", operand(n), " as ${t.kotlin()})"), n.bound)

    private fun operand(n: Node) = if (n.atom) n else Node(n.type, listOf("(", n, ")"), n.bound)

    /** [n] with its value cut to [limit]. */
    private fun small(n: Node, limit: Long): Node = when {
        n.bound <= limit -> n
        n.type == Type.INT || n.type == Type.TINY -> Node(n.type, listOf("(", operand(n), " % ${if (limit < 1000) limit + 1 else 1000})"), minOf(limit, 999))
        n.type.name == "List" || n.type.name == "Seq" || n.type == Type.STRING -> Node(n.type, listOf(operand(n), ".take($limit)"), limit)
        else -> n
    }

    private fun literal(t: Type, typed: Boolean = false): Node {
        fun of(vararg texts: String, bound: Long = 0) = texts.random(random).let { Node(t, listOf(it), bound, atom = !it.startsWith("-")) }
        return when (t.name) {
            "Tiny" -> of("0", "1", "1", "2", "3", "4", "5", "-1", bound = 5)
            "Int" -> of("0", "1", "2", "3", "5", "7", "9", "-1", "-4", "10", "42", "100", bound = 100)
            "Long" -> of("0L", "1L", "2L", "-3L", "10L", "4000000000L", "Long.MAX_VALUE")
            "Double" -> of("0.0", "1.0", "0.5", "-2.5", "3.0", "100.0", "0.1", "-0.0", "Double.NaN")
            "String" -> of("\"\"", "\"a\"", "\"b\"", "\"ab\"", "\"abc\"", "\"Zoe\"", "\"12\"", "\" x \"", "\"a,b\"", bound = 3)
            "Char" -> of("'a'", "'b'", "'c'", "'x'", "'Z'", "'1'")
            "Boolean" -> of("true", "false")
            "Unit" -> Node(t, emptyList())
            "?" -> if (random.nextInt(2) == 0) (if (typed) of("null") else Node(t, listOf("null as ${t.kotlin()}"), atom = false)) else literal(t.args[0], typed).let { if (typed) Node(t, listOf(it), it.bound, it.atom) else exactly(t, it) }
            else -> {
                val fresh = rules.filter { "new" in it.flags && unify(it.type, t, HashMap()) }
                check(fresh.isNotEmpty()) { "no literal for $t in $name" }
                fresh.random(random).let { r -> instantiate(r, HashMap<String, Type>().also { unify(r.type, t, it) }, 0, t, typed)!! }
            }
        }
    }

    /** The smallest expressions of the type, for [Node.smaller]. */
    fun literals(t: Type): List<Node> = when (t.name) {
        "Int", "Tiny" -> listOf(Node(t, listOf("1"), 1))
        "String" -> listOf(Node(t, listOf("\"a\""), 1))
        "Boolean" -> listOf(Node(t, listOf("true")), Node(t, listOf("false")))
        "?" -> listOf(Node(t, listOf("null")))
        "List" -> listOf(Node(t, listOf("emptyList<${t.args[0].kotlin()}>()")), Node(t, listOf("listOf(", literals(t.args[0]).firstOrNull() ?: return emptyList(), ")"), 1))
        "Double" -> listOf(Node(t, listOf("1.0")))
        "Long" -> listOf(Node(t, listOf("1L")))
        else -> emptyList()
    }

    /** The text of [rule] with its places filled in; null when it needs a variable that is not there. [types] are the type variables that are known, [type] the type of the result. */
    private fun instantiate(rule: Rule, types: HashMap<String, Type>, depth: Int, type: Type = rule.type, typed: Boolean = true): Node? {
        context.result?.let { types["R"] = it }
        // the variables first: they decide about the types
        val chosen = HashMap<Token.Hole, Variable>()
        for (h in rule.tokens) if (h is Token.Hole && h.kind in VARIABLES) {
            val fitting = scope.filter { v -> visible(v) && (h.kind == "Ref" || (h.kind == "Var") == v.mutable) && h !in chosen && unify(h.type, v.type, HashMap(types)) }
            val v = fitting.randomOrNull(random) ?: if (h in chosen) continue else return null
            unify(h.type, v.type, types)
            chosen[h] = v
        }
        val reserved = chosen.values.map { it.name }.toSet()
        val id = ++number
        val outer = scope.size
        val outerContext = context
        val outerLevel = level
        val parts = ArrayList<Any>()
        val open = ArrayDeque<Triple<Int, Context, Int>>()
        val pending = ArrayList<Variable>()
        val after = ArrayList<Variable>()
        var narrowed: Variable? = null
        var walked = false // a collection stands in the text so far: a lambda behind it walks it
        var loop = false // the next `{` is the body of a loop
        var subject = false // the next `{` is that of a `when`
        var bounds = 0L
        var product = 1L
        /** Puts the parameters of a lambda or loop into scope; [parts] often logs them, so that the output shows what was walked and when. */
        fun enter() {
            val seen = if (subject || context.pure || rule.pure || rule.type == Type.DECL || random.nextInt(3) == 0) null else pending.lastOrNull { shown(it.type, it.name) != null }
            scope += pending.map { Variable(it.name, it.type, it.mutable, level) }
            pending.clear()
            seen?.let { parts += Node(Type.STMT, listOf(" log(\"\${${shown(it.type, it.name)}}\")\n")) }
        }
        for (token in rule.tokens) when (token) {
            is Token.Text -> { parts += token.text.replace("#", "$id"); if (LOOP.containsMatchIn(token.text)) loop = true; if ("when" in token.text) subject = true }
            is Token.TypeText -> parts += substitute(token.type, types).kotlin()
            is Token.Narrow -> scope += Variable(narrowed!!.name, substitute(token.type, types), false, level)
            is Token.Bind -> {
                val t = substitute(token.type, types)
                val name = token.name ?: newName(t.name in Type.FUNCTIONS, reserved + pending.map { it.name } + after.map { it.name })
                parts += name
                (if (token.after) after else pending) += Variable(name, t, token.mutable, level)
            }
            is Token.Open -> {
                open.addLast(Triple(scope.size, context, level))
                level++
                if (token.result != null) context = Context(walks = true, result = substitute(token.result, types), inline = (rule.tokens[0] as? Token.Text)?.text.orEmpty().startsWith("inline"))
                else if (token.closure) context = context.copy(result = null, loop = false, walks = true)
                else context = context.copy(walks = context.walks || walked, loop = context.loop || loop)
                loop = false
                parts += "{"
                enter()
                subject = false
            }
            Token.Arrow -> { parts += "->"; enter() }
            Token.Close -> {
                val (size, c, l) = open.removeLast()
                while (scope.size > size) scope.removeLast()
                context = c
                level = l
                parts += "}"
            }
            is Token.Hole -> {
                val v = chosen[token]
                val inner = context
                when {
                    v != null -> {
                        parts += read(v)
                        bounds += read(v).bound.takeIf { v.type.name in COLLECTIONS } ?: 0
                        if (token.kind == "Val") narrowed = v
                        if (v.type.name in WALKED) walked = true
                    }
                    token.type.name == "Show" -> parts += scope.filter { visible(it) }.randomOrNull(random)?.let { show(it) } ?: Node(Type.STMT, listOf("log(\"${++number}\")"))
                    token.type.name == "Block" -> parts += scope.size.let { from -> block(List(if (budget < 0) 1 else random.nextInt(1, 4)) { statement(depth - 1) }, from, 90) }
                    token.type == Type.STMT -> parts += statement(depth - 1)
                    else -> {
                        if (token.kind == "!") context = context.copy(pure = true)
                        // a type that is open is more often than not that of a variable that is there, so that programs use what they declare
                        if (random.nextInt(3) > 0) scope.filter { visible(it) && unify(token.type, it.type, HashMap(types)) }.randomOrNull(random)?.let { unify(token.type, it.type, types) }
                        val t = substitute(token.type, types)
                        val e = small(expression(t, depth - 1 - random.nextInt(2), token.typed), limit(t, stored = open.isNotEmpty() || rule.type == Type.STMT))
                        parts += if (token.enclosed) e else operand(e)
                        if (t.name in COLLECTIONS) { bounds += e.bound; product *= maxOf(1, e.bound) }
                        if (t.name in WALKED) walked = true
                        context = inner
                    }
                }
            }
        }
        while (scope.size > outer) scope.removeLast()
        context = outerContext
        level = outerLevel
        scope += after.map { Variable(it.name, it.type, it.mutable, level) }
        val bound = when {
            type == Type.INT -> if ("huge" in rule.flags) 1L shl 31 else if ("big" in rule.flags) 1_000_000 else 1000
            type.name in COLLECTIONS -> if ("times" in rule.flags) product else bounds + 5
            else -> 0
        }
        if ("sub" in rule.flags && !typed) return exactly(type, Node(type, parts, bound, rule.atom))
        val whole = rule.tokens.size == 1 && parts[0] is Node
        return Node(type, parts, bound, if (whole) (parts[0] as Node).atom else rule.atom)
    }

    companion object {
        private const val CASES = 5
        /** About how many expressions a statement of a case has. */
        private const val BUDGET = 45
        private const val SMALL = 1000L
        private const val LARGE = 100_000_000L
        private val LOOP = Regex("\\b(for|while|do)\\b")
        private const val KINDS = "ABCDEHKNRSXY"
        private fun isVariable(t: Type) = t.args.isEmpty() && t.name[0] in KINDS && (t.name.length == 1 || t.name.length == 2 && t.name[1].isDigit())
        private val COLLECTIONS = setOf("List", "Set", "Map", "One", "OneMap", "MList", "MSet", "MMap", "Seq", "Iter", "String")
        private val WALKED = COLLECTIONS - "String" + setOf("Arr", "IntArr")
        /** Types that no type variable stands for: they are used where a rule names them. */
        private val SPECIAL = setOf("Tiny", "MList", "MSet", "MMap", "Seq", "Iter", "Arr", "IntArr", "F", "P", "Range", "Any", "Unit", "Stmt", "Decl", "Block", "Show", "Oops", "Exception", "RuntimeException", "IllegalArgumentException")
        /** Names of Go, of its packages and of the generated code among them. */
        private val NAMES = listOf("x", "y", "n", "s", "i", "k", "xs", "len", "string", "type", "range", "index", "value", "result", "element", "acc", "list", "err", "nil", "append", "item", "key", "count", "max", "error", "ok")
        private val FUNCTION_NAMES = listOf("f", "g", "h", "next", "get", "make", "go", "copy", "new", "step", "func")
        private val MEMBERS = listOf("value", "error", "len", "string", "key", "id", "count", "text", "range", "result", "index")
        private val COMMON: List<Rule> = RULES.lines().filter { it.isNotBlank() }.map { Rule.parse(it) }
        private val VARIABLE = COMMON.first { r -> r.type == Type.STMT && r.tokens.any { it is Token.Bind && it.mutable } }
        private val SHOW = COMMON.first { r -> r.type == Type.STMT && r.tokens.any { it is Token.Hole && it.type.name == "Show" } }
        private val CALLS = COMMON.filter { r -> isVariable(r.type) && r.tokens.any { it is Token.Hole && it.kind == "Ref" && it.type.name in Type.FUNCTIONS } }
        private val TEMPLATES: List<List<String>> = DECLARATIONS.trim().split("\n\n").map { b -> b.lines().map { it.trim() } }
    }
}
