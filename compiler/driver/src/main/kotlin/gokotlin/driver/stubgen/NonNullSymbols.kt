package gokotlin.driver.stubgen

/**
 * P-160 (GK-025, ADR-0048): the Go declarations whose results the stubs declare non-null by name: `bind.nonNull` of `gokt.yaml` plus the built-in [DEFAULTS]. A symbol is
 * `<import path>.<Func>`, `<import path>.<Var>` or `<import path>.<Type>.<Method>` (`context.Background`, `charm.land/lipgloss/v2.Color`, `encoding/base64.StdEncoding`,
 * `net/http.Request.Context`); the import path is the longest bound package that the symbol starts with, so a path with dots (`gopkg.in/yaml.v3`) needs no quoting.
 *
 * Every value result of a listed function or method whose `nil` would mean "absent" ([TypeMapper.nonNullResult]: a pointer, an interface, a func, a channel) is non-null in
 * the stub, and so is a listed variable; the call checks the Go value (`rt.NonNil`). An interface method cannot be listed: a Kotlin or Go implementation of the interface
 * would have to return a non-null value too, which the stubs of the implementing types do not say.
 */
internal class NonNullSymbols private constructor(private val listed: Set<Any>) {
    fun has(f: BindFunc): Boolean = f in listed
    fun has(m: BindMethod): Boolean = m in listed
    fun has(v: BindValue): Boolean = v in listed

    companion object {
        val NONE = NonNullSymbols(emptySet())

        /**
         * The Go standard library declarations that never return nil (their documentation says so or they construct the value): the contexts of `context` (P-160 removes the `!!` of
         * `withCancel(background())`), `Request.Context` of `net/http` ("The returned context is always non-nil") and `signal.NotifyContext`. A symbol of a package that is not bound
         * is skipped silently; `bind.nonNull` adds to the list, it cannot remove from it.
         */
        val DEFAULTS = listOf(
            "context.Background", "context.TODO",
            "context.WithCancel", "context.WithCancelCause", "context.WithDeadline", "context.WithDeadlineCause",
            "context.WithTimeout", "context.WithTimeoutCause", "context.WithValue", "context.WithoutCancel",
            "net/http.Request.Context", "os/signal.NotifyContext",
        )

        /**
         * The declarations of [packages] that [symbols] (the user's) and [DEFAULTS] name. A user symbol that names nothing, an interface method, a constant or a declaration without a
         * result that can be nil is reported through [warn] (once each, in the order of [symbols]) and ignored.
         */
        fun resolve(packages: List<BindPackage>, symbols: List<String>, warn: (String) -> Unit): NonNullSymbols {
            val byPath = packages.associateBy { it.path }
            val listed = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
            val mapper = TypeMapper(PackageIndex(packages), "", emptySet(), OpaqueTypes())
            val user = symbols.distinct()
            for ((symbol, fromUser) in DEFAULTS.filter { it !in user }.map { it to false } + user.map { it to true }) {
                val problem = resolveOne(symbol, byPath, mapper, listed)
                if (problem != null && fromUser) warn("bind.nonNull: '$symbol' $problem (ignored)")
            }
            return NonNullSymbols(listed)
        }

        /** Adds the declaration that [symbol] names to [out]; the reason it cannot be listed, or null. */
        private fun resolveOne(symbol: String, packages: Map<String, BindPackage>, mapper: TypeMapper, out: MutableSet<Any>): String? {
            val pkg = packages.keys.filter { symbol.startsWith("$it.") }.maxByOrNull { it.length }
                ?: return "names no bound Go package (a package that no source imports is not bound)"
            val p = packages.getValue(pkg)
            val rest = symbol.removePrefix("$pkg.").split('.')
            fun nilable(results: List<BindParam>): Boolean = results.any { r -> !r.type.isError && runCatching { mapper.nonNullResult(r.type) }.getOrNull() != null }
            when (rest.size) {
                1 -> {
                    val name = rest[0]
                    p.funcs.firstOrNull { it.name == name }?.let { f ->
                        if (!nilable(f.results)) return "has no result that can be nil"
                        out += f; return null
                    }
                    p.values.firstOrNull { it.name == name }?.let { v ->
                        if (v.kind == "const") return "is a constant"
                        if (runCatching { mapper.nonNullResult(v.type) }.getOrNull() == null) return "is a variable whose type cannot be nil"
                        out += v; return null
                    }
                    return "is not a function or variable of $pkg"
                }
                2 -> {
                    val t = p.types.firstOrNull { it.name == rest[0] } ?: return "is not a method of a type of $pkg"
                    if (t.kind == "interface") return "is a method of the interface ${rest[0]}: its implementations would have to be non-null too (list a function or a method of a struct)"
                    val m = t.methods.firstOrNull { it.name == rest[1] } ?: return "is not a method of $pkg.${rest[0]}"
                    if (!nilable(m.results)) return "has no result that can be nil"
                    out += m; return null
                }
                else -> return "is not <import path>.<Func>, <import path>.<Var> or <import path>.<Type>.<Method>"
            }
        }
    }
}
