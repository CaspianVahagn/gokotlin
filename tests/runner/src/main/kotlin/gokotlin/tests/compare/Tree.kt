package gokotlin.tests.compare

/** A type of a generated program: `List<Int>`, `Int?` (the name `?`), a class of the program, or a type variable of a [Rule] (`A`, `K1`). */
data class Type(val name: String, val args: List<Type> = emptyList()) {
    /** The type as Kotlin source. The names that Kotlin does not have are the generator's: see the head of `Rules.kt`. */
    fun kotlin(): String = when (name) {
        "?" -> args[0].kotlin().let { if (args[0].name in FUNCTIONS) "($it)?" else "$it?" }
        "F" -> "(${args[0].kotlin()}) -> ${args[1].kotlin()}"
        "P" -> "() -> ${args[0].kotlin()}"
        else -> (KOTLIN_NAMES[name] ?: name) + if (args.isEmpty()) "" else args.joinToString(", ", "<", ">") { it.kotlin() }
    }

    override fun toString() = if (args.isEmpty()) name else if (name == "?") "${args[0]}?" else "$name<${args.joinToString()}>"

    companion object {
        val FUNCTIONS = setOf("F", "P")
        private val KOTLIN_NAMES = mapOf("Tiny" to "Int", "One" to "Set", "OneMap" to "Map", "MList" to "MutableList", "MSet" to "MutableSet", "MMap" to "MutableMap", "Seq" to "Sequence", "Iter" to "Iterable", "Arr" to "Array", "IntArr" to "IntArray", "Any" to "Any?")
        val INT = Type("Int")
        val TINY = Type("Tiny")
        val STRING = Type("String")
        val UNIT = Type("Unit")
        val STMT = Type("Stmt")
        val DECL = Type("Decl")
        val BLOCK = Type("Block")

        /** A block of [statements], one in a line. */
        fun block(statements: List<Node>) = Node(BLOCK, statements.flatMap { listOf(it, "\n") })
    }
}

/**
 * A piece of a generated program: text and smaller pieces. [bound] is the largest absolute value of an `Int`, or the largest size of a collection or a `String`, that the piece can
 * have: `Int` has 64 bits here (D1), so no `Int` of a program may leave 32 bits. [atom]: it needs no parentheses in front of a `.` or an operator.
 */
class Node(val type: Type, val parts: List<Any>, val bound: Long = 0, val atom: Boolean = true) {
    val children: List<Node> get() = parts.filterIsInstance<Node>()
    val size: Int by lazy { 1 + children.sumOf { it.size } }

    fun walk(): Sequence<Node> = sequence { yield(this@Node); for (c in children) yieldAll(c.walk()) }

    /** This tree with [old] (by identity) replaced by [new]. */
    fun replaced(old: Node, new: Node): Node = when {
        this === old -> new
        else -> {
            val changed = parts.map { if (it is Node) it.replaced(old, new) else it }
            if (changed.indices.all { changed[it] === parts[it] }) this else Node(type, changed, bound, atom)
        }
    }

    private fun write(out: StringBuilder) { for (p in parts) if (p is Node) p.write(out) else out.append(p) }

    /** The program text, indented by its braces: the texts of the generator have balanced braces, also in templates. */
    fun render(): String {
        var depth = 0
        return StringBuilder().also { write(it) }.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n", postfix = "\n") { line ->
            val opened = line.count { it == '{' } - line.count { it == '}' }
            val at = if (line.startsWith("}")) depth - 1 else depth
            depth += opened
            "    ".repeat(at.coerceAtLeast(0)) + line
        }
    }

    /**
     * What can be made smaller, for the reduction of a finding: a statement or declaration left out, half of a block or all of it, or a piece replaced by a literal or by a part of it with the same type. The big
     * steps come first. The result need not compile (a name may be missing): kotlinc decides. A part never has a larger [bound] than the piece it replaces.
     */
    fun smaller(literal: (Type) -> List<Node>): Sequence<Edit> = sequence {
        for (n in walk().sortedByDescending { it.size }) {
            val half = (n.children.size + 1) / 2
            val inner = n.walk().drop(1).filter { it.type == n.type && it.bound <= n.bound }.sortedByDescending { it.size }.take(6)
            val options = if (n.type == Type.STMT || n.type == Type.DECL) listOf(Node(n.type, emptyList())) + inner
            else if (n.type == Type.BLOCK) listOf(emptyList(), n.children.drop(half), n.children.take(half)).map { Type.block(it) }
            else literal(n.type).filter { it.size < n.size } + inner
            for (o in options) if (o.size < n.size || o.parts.isEmpty() && n.parts.isNotEmpty()) yield(Edit(n, if (n.atom && !o.atom) Node(o.type, listOf("(", o, ")"), o.bound) else o))
        }
    }
}

/** A step of a reduction: [old] is replaced by [new]. */
class Edit(private val old: Node, private val new: Node) {
    fun of(tree: Node): Node = tree.replaced(old, new)
}
