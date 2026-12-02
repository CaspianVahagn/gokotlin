package gokotlin.goast

/**
 * The identifiers that a generated file uses (S5-07): every [Ident] name and every package qualifier of a [GoType.Named] below the nodes given. A package whose local qualifier is not
 * among them is not used, so its import must not be written (Go rejects an unused import). The walk reads the fields of the AST classes (data classes of this package) and
 * the lists of them; it never reads anything else.
 */
object Qualifiers {
    fun used(nodes: List<Any?>): Set<String> {
        val found = HashSet<String>() // lookups only
        val seen = java.util.IdentityHashMap<Any, Boolean>()
        fun visit(x: Any?) {
            when (x) {
                null -> return
                is Ident -> { found += x.name; return }
                is GoType.Named -> x.pkg?.let { found += it }
                is List<*> -> { x.forEach(::visit); return }
            }
            if (x == null || x.javaClass.packageName != "gokotlin.goast" || seen.put(x, true) != null) return
            for (f in x.javaClass.declaredFields) {
                if (java.lang.reflect.Modifier.isStatic(f.modifiers) || f.type.isPrimitive || f.type == String::class.java) continue
                f.isAccessible = true
                visit(f.get(x))
            }
        }
        nodes.forEach(::visit)
        return found
    }
}
