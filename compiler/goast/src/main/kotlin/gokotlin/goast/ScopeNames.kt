package gokotlin.goast

/**
 * The names of Go's scopes in a piece of generated code (P-245), and the proof that two versions of it differ only by a renaming of some of them.
 *
 * A name in a scope position is every [String] field of the AST classes except the few that are not resolved in Go's scopes: literal text ([BasicLit.value]),
 * operators, struct tags, the selected name of a selector, the names of struct fields and interface methods, labels (a namespace of their own), file names of
 * positions, the name that a top-level declaration declares (a use of it inside is an [Ident]) ([NOT_SCOPED]), and the field name that keys a struct literal
 * ([KeyValue.field], P-410); these must stay as they are. [GoType.Any] is the predeclared `any`. A new node class with a [String] field is therefore treated as naming something in scope, which
 * is the cautious reading: it can only keep a name from changing.
 *
 * The walk reads the fields of the AST classes (data classes of this package) and the lists of them, like [Qualifiers].
 */
object ScopeNames {
    /** `Class.field` of the [String] fields that Go does not resolve in a scope. */
    private val NOT_SCOPED: Set<String> = setOf(
        "BasicLit.value", "Unary.op", "Binary.op", "Assign.op", "Field.tag", "Field.name", "Selector.sel", "Method.name",
        "Labeled.label", "Break.label", "Continue.label", "Goto.label", "SourcePos.file",
        // the name a top-level declaration declares is the package's (a method's is a selector); inside the declaration only a use of it, an Ident, refers to it
        "FuncDecl.name", "TypeDecl.name", "VarDecl.name", "ConstDecl.name", "ConstSpec.name",
    )

    /** Every name in a scope position below [nodes], also those that refer to something outside of them (imports, predeclared names, package-level names). */
    fun of(nodes: List<Any?>): Set<String> {
        val found = LinkedHashSet<String>()
        val seen = java.util.IdentityHashMap<Any, Boolean>()
        fun visit(x: Any?) {
            when (x) {
                null -> return
                is List<*> -> { x.forEach(::visit); return }
                is GoType.Any -> { found += "any"; return }
            }
            if (x.javaClass.packageName != "gokotlin.goast" || x.javaClass.isEnum || seen.put(x, true) != null) return
            // P-410 (Q607): the field name that keys a struct literal is no name of a scope
            if (x is KeyValue && x.field) { visit(x.value); return }
            for (f in fields(x.javaClass)) {
                val v = f.get(x)
                if (v is String) { if (scoped(x.javaClass, f.name)) found += v } else visit(v)
            }
        }
        nodes.forEach(::visit)
        return found
    }

    /**
     * True when [after] is [before] with only the names of [renamed] changed (`bytes_` -> `bytes`), as one renaming of the whole of [before]: the same nodes in the same
     * shape, the same literals, operators, selectors and positions, and every name in a scope position either unchanged or renamed by [renamed]; a name of [before] has one
     * name in [after] and two names of [before] never become one (no name that was distinct is merged with another, so nothing that resolved to one declaration
     * resolves to another). With the names of all of one Go top-level declaration given, the two mean the same.
     */
    fun renamedOnly(before: List<Any?>, after: List<Any?>, renamed: Map<String, String>): Boolean {
        val forward = HashMap<String, String>() // lookups only
        val backward = HashMap<String, String>()
        fun pair(a: String, b: String): Boolean {
            if (a != b && renamed[a] != b) return false
            val f = forward.putIfAbsent(a, b)
            val r = backward.putIfAbsent(b, a)
            return (f == null || f == b) && (r == null || r == a)
        }
        fun same(a: Any?, b: Any?): Boolean {
            if (a == null || b == null) return a == null && b == null
            if (a is List<*> || b is List<*>) {
                if (a !is List<*> || b !is List<*> || a.size != b.size) return false
                for (i in a.indices) if (!same(a[i], b[i])) return false
                return true
            }
            if (a.javaClass != b.javaClass) return false
            if (a is GoType.Any) return pair("any", "any") && a.pos == (b as GoType.Any).pos
            if (a.javaClass.packageName != "gokotlin.goast" || a.javaClass.isEnum || a is SourcePos) return a == b
            // P-410 (Q607): a field key stays as it is (not renamed, not paired with a name of a scope)
            if (a is KeyValue && (a.field || (b as KeyValue).field)) return b is KeyValue && a.field == b.field && a.key == b.key && a.pos == b.pos && same(a.value, b.value)
            for (f in fields(a.javaClass)) {
                val x = f.get(a)
                val y = f.get(b)
                if (x is String || y is String) {
                    if (x !is String || y !is String) return false
                    if (scoped(a.javaClass, f.name)) { if (!pair(x, y)) return false } else if (x != y) return false
                } else if (!same(x, y)) return false
            }
            return true
        }
        return same(before, after)
    }

    private fun scoped(c: Class<*>, field: String): Boolean = "${c.simpleName}.$field" !in NOT_SCOPED

    private val fieldCache = java.util.concurrent.ConcurrentHashMap<Class<*>, List<java.lang.reflect.Field>>()

    /** The instance fields of [c] in declaration order (the walk depends on nothing unordered). */
    private fun fields(c: Class<*>): List<java.lang.reflect.Field> = fieldCache.getOrPut(c) {
        c.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true }
    }
}
