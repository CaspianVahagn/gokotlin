package gokotlin.driver.stubgen

/**
 * P-160 (GK-025, ADR-0048): the Go declarations whose results the stubs declare non-null by name: `bind.nonNull` of `gokt.yaml` plus the built-in [DEFAULTS]. A symbol is
 * `<import path>.<Func>`, `<import path>.<Var>`, `<import path>.<Type>.<Method>` or `<import path>.<Type>.<Field>` (`context.Background`, `charm.land/lipgloss/v2.Color`,
 * `encoding/base64.StdEncoding`, `net/http.Request.Context`, `net/http.Request.URL`); the import path is the longest bound package that the symbol starts with, so a path with
 * dots (`gopkg.in/yaml.v3`) needs no quoting.
 *
 * Every value result of a listed function or method whose `nil` would mean "absent" ([TypeMapper.nonNullResult]: a pointer, an interface, a func, a channel) is non-null in
 * the stub, and so are the elements of a slice result that can hold nil ([TypeMapper.nonNullElements], P-236: `List<DirEntry>` of `os.ReadDir`), a listed variable and a listed
 * struct field (P-236); the call or the read checks the Go value (`rt.NonNil`, every element of a slice). An interface method cannot be listed: a Kotlin or Go implementation of the interface
 * would have to return a non-null value too, which the stubs of the implementing types do not say.
 */
internal class NonNullSymbols private constructor(private val listed: Set<Any>) {
    fun has(f: BindFunc): Boolean = f in listed
    fun has(m: BindMethod): Boolean = m in listed
    fun has(v: BindValue): Boolean = v in listed
    fun has(f: BindField): Boolean = f in listed

    companion object {
        val NONE = NonNullSymbols(emptySet())

        /**
         * The Go standard library declarations that never return nil (their documentation says so or they construct the value): the contexts of `context` (P-160 removes the `!!` of
         * `withCancel(background())`), `Request.Context` of `net/http` ("The returned context is always non-nil") and `signal.NotifyContext`. P-236 (GK-058, GK-063, ADR-0048 amendment):
         * the standard files of `os` ("open Files pointing to the standard input, standard output, and standard error"), the encodings of `encoding/base64` / `base32` (package variables
         * set by `NewEncoding` / `WithPadding`, which construct the value), the constructors `http.MaxBytesReader`, `hmac.New`, `httptest.NewRequest` / `NewRecorder` / `NewServer`,
         * `bufio.NewScanner` / `NewReader` / `NewWriter`, `bytes.NewBuffer` / `NewReader`, `strings.NewReader` (each returns the value it builds), the entries of `os.ReadDir` / `fs.ReadDir`
         * (a slice of `DirEntry` values that the directory read made) and the field `http.Request.URL` (a server request is parsed from its Request-Line, `NewRequest` sets it).
         * A symbol of a package that is not bound is skipped silently; `bind.nonNull` adds to the list, it cannot remove from it.
         */
        val DEFAULTS = listOf(
            "context.Background", "context.TODO",
            "context.WithCancel", "context.WithCancelCause", "context.WithDeadline", "context.WithDeadlineCause",
            "context.WithTimeout", "context.WithTimeoutCause", "context.WithValue", "context.WithoutCancel",
            "net/http.Request.Context", "os/signal.NotifyContext",
            "os.Stdin", "os.Stdout", "os.Stderr", "os.ReadDir", "io/fs.ReadDir",
            "encoding/base64.StdEncoding", "encoding/base64.URLEncoding", "encoding/base64.RawStdEncoding", "encoding/base64.RawURLEncoding",
            "encoding/base32.StdEncoding", "encoding/base32.HexEncoding",
            "net/http.MaxBytesReader", "net/http.Request.URL", "crypto/hmac.New",
            "net/http/httptest.NewRequest", "net/http/httptest.NewRecorder", "net/http/httptest.NewServer",
            "bufio.NewScanner", "bufio.NewReader", "bufio.NewWriter",
            "bytes.NewBuffer", "bytes.NewReader", "strings.NewReader",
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
            fun nilable(t: TypeRef): Boolean = runCatching { mapper.nonNullResult(t) }.getOrNull() != null
            // P-236: a slice result counts when its elements can be nil (`[]DirEntry` of `os.ReadDir`), their non-null form is what the listing changes
            fun nilable(results: List<BindParam>): Boolean = results.any { r -> !r.type.isError && (nilable(r.type) || runCatching { mapper.nonNullElements(r.type) }.getOrNull() != null) }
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
                    val t = p.types.firstOrNull { it.name == rest[0] } ?: return "is not a method or field of a type of $pkg"
                    if (t.kind == "interface") return "is a method of the interface ${rest[0]}: its implementations would have to be non-null too (list a function or a method of a struct)"
                    // P-236 (GK-063): a field of a struct (`net/http.Request.URL`); Go has no method and field of the same name
                    t.fields.firstOrNull { it.name == rest[1] }?.let { f ->
                        if (!nilable(f.type)) return "is a field whose type cannot be nil"
                        out += f; return null
                    }
                    val m = t.methods.firstOrNull { it.name == rest[1] } ?: return "is not a method or field of $pkg.${rest[0]}"
                    if (!nilable(m.results)) return "has no result that can be nil"
                    out += m; return null
                }
                else -> return "is not <import path>.<Func>, <import path>.<Var>, <import path>.<Type>.<Method> or <import path>.<Type>.<Field>"
            }
        }
    }
}
