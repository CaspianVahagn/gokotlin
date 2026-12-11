package gokotlin.driver.stubgen

/** Fresh Kotlin names inside one scope: the lowerCamel name, else the Go name, else the Go name with `_` appended; [reserved] names are never handed out. */
internal class NameScope(private val reserved: Set<String> = emptySet()) {
    private val used = HashSet<String>() // lookups only

    fun claim(goName: String, preferred: String): String {
        var candidate = preferred
        if (!free(candidate)) candidate = goName
        while (!free(candidate)) candidate += "_"
        used += candidate
        return candidate
    }

    private fun free(n: String) = n !in used && n !in reserved
}

/** The declarations of one Go package as Kotlin text. A [Unmappable] type anywhere in a declaration drops that declaration with an `// omitted:` comment. */
internal class PackageStub(private val pkg: BindPackage, private val index: PackageIndex, shadow: Set<String>, opaque: OpaqueTypes, private val nonNull: NonNullSymbols = NonNullSymbols.NONE) {
    private val types = TypeMapper(index, pkg.path, shadow, opaque)
    private val top = NameScope()

    /** The Kotlin name of a method of the stub (claimed in the scope of its class), for the code that calls it ([interfaceTwins]). */
    private val kotlinNames = java.util.IdentityHashMap<BindMethod, String>()

    fun generate(): StubGenerator.PackageBody {
        val members = ArrayList<String>()
        for (t in pkg.types) {
            // P-80: the Go iterators are `Sequence` in Kotlin, there is no class of their own (the types that mention them are written with `Sequence`)
            if (pkg.path == "iter" && (t.name == "Seq" || t.name == "Seq2")) { members += "// omitted: type ${t.name}: it is kotlin.sequences.Sequence in Kotlin (P-80)"; continue }
            val text = type(t)
            members += text
            if (!text.startsWith("// omitted") && (t.kind == "interface" || t.kind == "struct" || (t.kind == "named" && !isAliasable(t)))) closer(t)?.let { members += it }
            if (!text.startsWith("// omitted") && t.kind == "interface") members += interfaceTwins(t)
            if (!text.startsWith("// omitted") && t.kind == "named") members += integerExtensions(t)
        }
        for (f in pkg.funcs) members += function(f)
        for (v in pkg.values) members += value(v)
        val source = if (pkg.module == "std" || pkg.module.isEmpty()) "standard library" else "module ${pkg.module}${if (pkg.moduleVersion.isEmpty()) "" else "@" + pkg.moduleVersion}"
        return StubGenerator.PackageBody(pkg.path, pkg.module, source, members)
    }

    // ------------------------------------------------------------ types

    private fun type(t: BindType): String {
        types.typeParams = t.typeParams.map { it.name }.toSet()
        return try {
            when (t.kind) {
                "alias" -> alias(t)
                // a named func / map / slice type without methods that Kotlin could call is the plain Kotlin type (`gin.HandlerFunc`, `gin.H`); see [isAliasable] (P-14)
                "named" -> if (isAliasable(t)) alias(t) else classOrInterface(t)
                "interface" -> if (t.isEmptyInterface) emptyInterface(t) else classOrInterface(t)
                "struct" -> classOrInterface(t)
                else -> throw Unmappable("type kind '${t.kind}'")
            }
        } catch (e: Unmappable) {
            "// omitted: type ${t.name}: ${e.reason}"
        } finally {
            types.typeParams = emptySet()
        }
    }

    /**
     * A named `func`, `map` or slice type that Kotlin sees as its plain Kotlin type, written as a `typealias` (`HandlerFunc = (Context) -> Unit`,
     * `H = Map<String, Any?>`, P-14): its underlying type maps without conversions, it is not generic, and it has no methods, or only Go-side hooks that Go calls
     * on its own (`MarshalXML`, `UnmarshalJSON`, `GoString`: [isHook]), which the alias drops (the stub says so in a comment). A type whose methods Kotlin could call
     * (`http.Header.Get`, `sort.StringSlice.Sort`) stays a class.
     */
    private fun isAliasable(t: BindType): Boolean {
        val u = t.underlying?.takeIf { it.kind == "func" || it.kind == "map" || it.kind == "slice" } ?: return false
        if (t.kind != "named" || t.typeParams.isNotEmpty() || u.variadic || !t.methods.all { isHook(it.name) }) return false
        return try { types.conv(u).isEmpty().also { types.map(u, Pos.ELEMENT) } } catch (e: Unmappable) { false }
    }

    /** A method that exists for Go's own machinery (encoders call it), not for the program. */
    private fun isHook(name: String): Boolean = name.startsWith("Marshal") || name.startsWith("Unmarshal") || name == "GoString"

    /**
     * `use` of a Go value whose type has `Close() error` (`os.File`, `io.ReadCloser`, `sql.Rows`; Q145): the `use` of `kotlin.Closeable` written for this type, as an
     * inline extension (the `close()` of the stub throws the `GoError` that Go returned, so the code is the one of `kotlin.use`). It is a member of the package of the
     * type: `import go.os.*` (or `import go.os.use`) brings it in.
     */
    private fun closer(t: BindType): String? {
        if (t.typeParams.isNotEmpty() || t.kind == "alias") return null
        val close = t.methods.singleOrNull { it.name == "Close" } ?: return null
        if (close.params.isNotEmpty() || close.variadic || close.results.size != 1 || !close.results[0].type.isError) return null
        val self = NameMapper.escape(t.name)
        return """
            |/** Calls [block] with this resource and closes it afterwards (`Close()`, a returned `error` is thrown as a `GoError`), also when [block] throws; the result of [block] is returned. */
            |public inline fun <GoRes : $self?, GoOut> GoRes.use(block: (GoRes) -> GoOut): GoOut {
            |    var primary: Throwable? = null
            |    try {
            |        return block(this)
            |    } catch (e: Throwable) {
            |        primary = e
            |        throw e
            |    } finally {
            |        if (this != null) {
            |            if (primary == null) {
            |                this.close()
            |            } else {
            |                try {
            |                    this.close()
            |                } catch (closeException: Throwable) {
            |                    primary.addSuppressed(closeException)
            |                }
            |            }
            |        }
            |    }
            |}""".trimMargin()
    }

    /**
     * P-105 (Q447): a named empty interface (`type Event any`, Bubble Tea's `Msg`) has no members and every Go type satisfies it: it is `Any?` in Kotlin, as `any` is, so a
     * `when` over it, `is`, `as` and a Go or Kotlin class passed to it work as they do for `Any`. The alias carries the Go type for the places that name it.
     */
    private fun emptyInterface(t: BindType): String {
        val sb = StringBuilder()
        kdoc(t.doc, "", sb)
        sb.append("public typealias ${NameMapper.escape(t.name)} = @gokotlin.GoNamedType(name = \"${t.name}\", pkg = \"${pkg.path}\"${StubGenerator.pkgNameArgument(pkg.path, pkg.name)}) ${types.std("Any")}?")
        return sb.toString()
    }

    private fun alias(t: BindType): String {
        val target = types.map(t.underlying ?: throw Unmappable("alias without a target"), Pos.ELEMENT)
        val sb = StringBuilder()
        kdoc(t.doc, "", sb)
        sb.append("public typealias ${NameMapper.escape(t.name)}${typeParameters(t.typeParams)} = ${if (t.kind == "named") "@gokotlin.GoNamedType(name = \"${t.name}\", pkg = \"${pkg.path}\"${StubGenerator.pkgNameArgument(pkg.path, pkg.name)}) " else ""}${target.removeSuffix("?").ifEmpty { target }}")
        if (t.kind == "named" && t.methods.isNotEmpty()) sb.append("\n// omitted: methods of ${t.name} (${t.methods.joinToString(", ") { it.name }}): the program does not call them; Go does, on a ${t.name} value: the compiler converts a Kotlin-built ${t.name} where it is passed as an `any` (a value that comes from Go keeps them)")
        return sb.toString()
    }

    private fun classOrInterface(t: BindType): String {
        val isInterface = t.kind == "interface"
        val supers = supertypes(t)
        val superNames = supers.map { (qualified, _) -> qualified }
        val superMethods = LinkedHashMap<String, BindMethod>() // first declaration wins; lookups only
        for ((_, decl) in supers) for (m in decl.methods) superMethods.putIfAbsent(m.name, m)
        val scope = NameScope(RESERVED)
        val body = ArrayList<String>()
        if (t.kind == "struct") body += "@gokotlin.GoName(recv = \"zero\")\npublic constructor()"
        emptyConstructor(t)?.let { body += it }
        if (!isInterface) {
            for (f in t.fields) body += field(f, scope, "")
            for (p in promoted(t)) p.field?.let { body += field(it, scope, p.via) }
        }
        for (m in t.methods) body += method(m, scope, if (isInterface) "interface" else if (m.pointerRecv) "pointer" else "value", superMethods[m.name], "", twin = !isInterface, owner = t.takeIf { it.kind == "struct" })
        if (!isInterface) for (p in promoted(t)) p.method?.let { body += method(it, scope, if (p.fromInterface) "interface" else if (it.pointerRecv) "pointer" else "value", superMethods[it.name], p.via, twin = true) }
        // a named function type (`CancelFunc`, `HandlerFunc`) is a class that can be called: `cancel()`
        t.underlying?.takeIf { t.kind == "named" && it.kind == "func" }?.let { f -> body += callOperator(f, scope); funcConversion(t, f)?.let { body += it } }
        if (t.kind == "named") { body += integerConversions(t, scope); body += floatConversions(t, scope) }
        if (t.kind == "struct") body += "@gokotlin.GoName(recv = \"copy\")\npublic fun copy(): ${NameMapper.escape(t.name)}${typeArguments(t.typeParams)}"
        val sb = StringBuilder()
        kdoc(t.doc, "", sb)
        // a named type that is not a struct is the Go value itself in Kotlin, not a pointer to one (S5-07)
        val tokens = typeTokens(t.typeParams, typeRefsOf(t), emptyMap())
        sb.append("@gokotlin.GoName(name = \"${t.name}\", pkg = \"${pkg.path}\"${StubGenerator.pkgNameArgument(pkg.path, pkg.name)}${if (t.kind == "named") ", recv = \"value\"" else ""}${if (tokens.isEmpty()) "" else ", typeParams = " + kotlinString(tokens)})\n")
        sb.append("public external ${if (isInterface) "interface" else "class"} ${NameMapper.escape(t.name)}${typeParameters(t.typeParams)}")
        if (superNames.isNotEmpty()) sb.append(" : ").append(superNames.joinToString(", "))
        if (body.isNotEmpty()) {
            sb.append(" {\n")
            body.forEachIndexed { i, b -> if (i > 0) sb.append('\n'); sb.append(b.lines().joinToString("\n") { if (it.isEmpty()) it else "    $it" }).append('\n') }
            sb.append("}")
        }
        return sb.toString()
    }

    /**
     * P-158 (GK-019): a defined map type that stays a class (`http.Header`, `url.Values`, moby's `client.Filters`) is made empty by `Header()`, the Go `make(http.Header)`: its zero value is a
     * nil map, which panics on the first write. A defined slice type (`sort.StringSlice`, `net.IP`) gets `StringSlice()`, the empty slice `sort.StringSlice{}`. Null for any other type.
     */
    private fun emptyConstructor(t: BindType): String? {
        if (t.kind != "named") return null
        val self = t.name
        return when (t.underlying?.kind) {
            "map" -> "/** An empty $self that can be written to: Go's `make($self)` (the zero value of a map type is nil, which panics on a write). */\n@gokotlin.GoName(recv = \"make\")\npublic constructor()"
            "slice" -> "/** An empty $self: Go's `$self{}`. */\n@gokotlin.GoName(recv = \"empty\")\npublic constructor()"
            else -> null
        }
    }

    /**
     * P-98: a named Go function type with methods (`http.HandlerFunc`) is made from a lambda by a constructor-like call (`HandlerFunc { w, r -> ... }`), the Go conversion
     * `http.HandlerFunc(func(w, r) {...})`, so that it can be used as the interface it implements (`Handler`). Only for a function type that needs no conversion of its values (no `error`
     * result, no slice or map parameter: the P-65 adapters would have to be generated inside a conversion) and has no type parameters; else null.
     */
    private fun funcConversion(t: BindType, f: TypeRef): String? {
        if (t.typeParams.isNotEmpty() || t.methods.isEmpty() || convs(listOf(f)).isNotEmpty() || f.results.any { it.type.isError }) return null
        return try { "@gokotlin.GoName(recv = \"convert\")\npublic constructor(f: ${types.map(f, Pos.PARAM)})" } catch (e: Unmappable) { null }
    }

    /**
     * P-64: a named Go integer type (`os.FileMode`, `time.Duration`, `syscall.Signal`) is made from a number by a constructor-like call (`FileMode(0b110100100)`, the Go conversion
     * `os.FileMode(420)`) and read back by `toInt()` / `toLong()`; the arithmetic that Go allows between values of the type and with a number is `+`, `-` (the same type), `*`, `/` (a number:
     * `time.Second * 30`), the comparison and the bit operations (P-74). Members that a Go method of the same name already took are left out.
     */
    /**
     * P-106 (Q450): Go multiplies a number constant by a value of a named integer type from either side (`2 * time.Second`); a Kotlin `Int` has no `times(Duration)`, so the stub adds the
     * inline extension that is `d * n` (`time.Second * time.Duration(n)`, a literal stays a Go constant).
     */
    private fun integerExtensions(t: BindType): List<String> {
        t.underlying?.takeIf { it.kind == "basic" && it.name in INTEGER_TYPES } ?: return emptyList()
        if (t.typeParams.isNotEmpty() || t.methods.any { it.name.equals("times", ignoreCase = true) }) return emptyList()
        val self = NameMapper.escape(t.name)
        return listOf("Int", "Long").map { k -> "public inline operator fun kotlin.$k.times(other: $self): $self = other * this" }
    }

    /**
     * P-106 (Q450): a named Go floating point type (`lipgloss.Position`, a `float64`) is made from a number like a named integer (`Position(0.25)`, the Go conversion), read back by
     * `toDouble()`, and has `+`, `-`, `*`, `/` and the comparison, so that its constants (`Left`, `Center`) can be compared and the values computed.
     */
    private fun floatConversions(t: BindType, scope: NameScope): List<String> {
        t.underlying?.takeIf { it.kind == "basic" && (it.name == "float64" || it.name == "float32") } ?: return emptyList()
        if (t.typeParams.isNotEmpty()) return emptyList()
        val self = NameMapper.escape(t.name)
        val out = ArrayList<String>()
        val conv = "@gokotlin.GoName(recv = \"convert\")"
        out += "$conv\npublic constructor(value: kotlin.Double)"
        fun member(name: String, text: String) { if (scope.claim(name, name) == name) out += text }
        member("toDouble", "$conv\npublic fun toDouble(): kotlin.Double")
        for ((name, op) in listOf("plus" to "+", "minus" to "-")) member(name, "@gokotlin.GoName(name = \"$op\", recv = \"operator\")\npublic operator fun $name(other: $self): $self")
        for ((name, op) in listOf("times" to "*", "div" to "/")) member(name, "@gokotlin.GoName(name = \"$op\", recv = \"operator\")\npublic operator fun $name(n: kotlin.Double): $self")
        member("compareTo", "@gokotlin.GoName(name = \"compareTo\", recv = \"operator\")\npublic operator fun compareTo(other: $self): kotlin.Int")
        return out
    }

    private fun integerConversions(t: BindType, scope: NameScope): List<String> {
        t.underlying?.takeIf { it.kind == "basic" && it.name in INTEGER_TYPES } ?: return emptyList()
        if (t.typeParams.isNotEmpty()) return emptyList()
        val self = NameMapper.escape(t.name)
        val out = ArrayList<String>()
        val conv = "@gokotlin.GoName(recv = \"convert\")"
        for (k in listOf("Int", "Long")) out += "$conv\npublic constructor(value: kotlin.$k)"
        fun member(name: String, text: String) { if (scope.claim(name, name) == name) out += text }
        member("toInt", "$conv\npublic fun toInt(): kotlin.Int")
        member("toLong", "$conv\npublic fun toLong(): kotlin.Long")
        for ((name, op) in listOf("plus" to "+", "minus" to "-")) member(name, "@gokotlin.GoName(name = \"$op\", recv = \"operator\")\npublic operator fun $name(other: $self): $self")
        for ((name, op) in listOf("times" to "*", "div" to "/")) if (scope.claim(name, name) == name) {
            for (k in listOf("Int", "Long")) out += "@gokotlin.GoName(name = \"$op\", recv = \"operator\")\npublic operator fun $name(n: kotlin.$k): $self"
        }
        // P-74: comparison (`d > time.Second`), the bit operations of the same type, `inv()` and the shifts by an Int count
        member("compareTo", "@gokotlin.GoName(name = \"compareTo\", recv = \"operator\")\npublic operator fun compareTo(other: $self): kotlin.Int")
        for ((name, op) in listOf("or" to "|", "and" to "&", "xor" to "^")) member(name, "@gokotlin.GoName(name = \"$op\", recv = \"operator\")\npublic infix fun $name(other: $self): $self")
        member("inv", "@gokotlin.GoName(name = \"^\", recv = \"operator\")\npublic fun inv(): $self")
        for ((name, op) in listOf("shl" to "<<", "shr" to ">>")) member(name, "@gokotlin.GoName(name = \"$op\", recv = \"operator\")\npublic infix fun $name(bitCount: kotlin.Int): $self")
        return out
    }

    /**
     * The Go interfaces that [t] satisfies (the `implements` data of `gokt-bind`), as Kotlin supertypes. A generic interface and one that is not bound are left out; an
     * interface only extends an interface with strictly fewer methods (two interfaces with the same method set would extend each other).
     */
    private fun supertypes(t: BindType): List<Pair<String, BindType>> {
        val out = java.util.TreeMap<String, Pair<String, BindType>>()
        for (i in t.implements.map { it.iface } + index.interfacesSatisfiedBy(pkg.path + "." + t.name)) {
            val decl = index.type(i) ?: continue
            if (decl === t || decl.typeParams.isNotEmpty() || decl.kind != "interface" || decl.isEmptyInterface) continue
            if (t.kind == "interface" && decl.methods.size >= t.methods.size) continue
            val ipkg = i.substring(0, i.lastIndexOf('.'))
            out[i] = NameMapper.qualified(ipkg, decl.name, pkg.path) + "" to decl
        }
        return out.values.toList()
    }

    private fun field(f: BindField, scope: NameScope, via: String): String {
        val name = scope.claim(f.name, NameMapper.lowerCamel(f.name))
        return try {
            // P-140: a receive-only channel field (`Timer.C`, `Ticker.C`) is made by the constructor of its struct: non-null, like a channel result
            val type = types.map(f.type, if (f.type.kind == "chan" && f.type.dir == "recv") Pos.ELEMENT else Pos.FIELD)
            // P-236 (GK-063): a field of `bind.nonNull` (`net/http.Request.URL`) is non-null, its read is checked (`rt.NonNil`) as the read of a listed variable
            val listed = if (nonNull.has(f)) types.nonNullResult(f.type)?.takeIf { it != type } else null
            "${annotation(name = f.name, via = via, returns = types.conv(f.type), nonNull = if (listed != null) "0" else "")}\npublic var ${NameMapper.escape(name)}: ${listed ?: type}"
        } catch (e: Unmappable) {
            "// omitted: field ${f.name}: ${e.reason}"
        }
    }

    /** [overridden] is the method of a supertype that this one implements: it is an `override` and takes the parameter names of the original (Kotlin warns about others). */
    private fun method(m: BindMethod, scope: NameScope, recv: String, overridden: BindMethod?, via: String, twin: Boolean, owner: BindType? = null): String {
        val override = overridden != null
        val params = if (overridden != null && overridden.params.size == m.params.size) m.params.mapIndexed { i, p -> BindParam(overridden.params[i].name, p.type) } else m.params
        // the doc of the overridden method decides what `appendStyle` sees: an override keeps the nullable slice of the method it implements
        val call = Callable(m.name, m.doc.ifEmpty { overridden?.doc.orEmpty() }, emptyList(), params, m.variadic, m.results)
        return try {
            val name = scope.claim(m.name, NameMapper.lowerCamel(m.name))
            kotlinNames[m] = name
            // a method of a Go interface, and the method of a class that implements it, is written by Kotlin code that is called by Go: its parameters are `received`
            val sig = signature(call, received = recv == "interface" || override, nonNull = owner != null && !override && isFluent(owner, m), listed = recv != "interface" && nonNull.has(m))
            val sb = StringBuilder()
            kdoc(kdocText(m.doc, m.results, sig.error), "", sb)
            sb.append(annotation(name = m.name, recv = recv, error = sig.error, results = sig.values, via = via, params = sig.paramConv, returns = sig.returnConv, nonNull = sig.checked)).append('\n')
            sb.append("public ${if (override) "override " else ""}fun ${NameMapper.escape(name)}(${sig.params})${sig.returns}")
            if (twin && sig.error) {
                val twinName = scope.claim(m.name + "Result", name + "Result")
                sb.append("\n\n/** [${NameMapper.escape(name)}] that returns the failure as a [Result] instead of throwing it. */\n")
                sb.append(annotation(name = m.name, recv = recv, error = true, asResult = true, results = sig.values, via = via, params = sig.paramConv, returns = sig.returnConv)).append('\n')
                sb.append("public fun ${NameMapper.escape(twinName)}(${sig.params}): ${types.resultOf(sig.twinValueType)}")
            }
            sb.toString()
        } catch (e: Unmappable) {
            "// omitted: method ${m.name}: ${e.reason}"
        }
    }

    private fun callOperator(f: TypeRef, scope: NameScope): String {
        scope.claim("invoke", "invoke")
        val sig = signature(Callable("", "", emptyList(), f.params, f.variadic, f.results))
        return "${annotation(recv = "call", error = sig.error, results = sig.values, params = sig.paramConv, returns = sig.returnConv, nonNull = sig.checked)}\npublic operator fun invoke(${sig.params})${sig.returns}"
    }

    // ------------------------------------------------------------ promotion of embedded fields

    private class Promoted(val field: BindField?, val method: BindMethod?, val via: String, val fromInterface: Boolean)

    /**
     * What an embedded field adds to a struct (Go's promotion): the fields and methods of the embedded type, those of the types it embeds in turn, nearest
     * first; a name that the struct itself declares, or that two embedded types of the same depth declare, is not promoted.
     */
    private fun promoted(t: BindType): List<Promoted> {
        val taken = HashSet<String>().also { s -> t.fields.forEach { s += it.name }; t.methods.forEach { s += it.name } }
        val seen = ArrayList<BindType>()
        val out = ArrayList<Promoted>()
        var level = embedded(t, "")
        while (level.isNotEmpty()) {
            val candidates = ArrayList<Pair<String, Promoted>>()
            val next = ArrayList<Pair<BindType, String>>()
            for ((decl, via) in level) {
                if (seen.any { it === decl }) continue
                seen += decl
                for (f in decl.fields) candidates += f.name to Promoted(f, null, via, false)
                for (m in decl.methods) candidates += m.name to Promoted(null, m, via, decl.kind == "interface")
                next += embedded(decl, via)
            }
            val counts = candidates.groupingBy { it.first }.eachCount()
            for ((name, p) in candidates) if (name !in taken && counts.getValue(name) == 1) out += p
            taken += candidates.map { it.first }
            level = next
        }
        return out
    }

    private fun embedded(t: BindType, via: String): List<Pair<BindType, String>> = t.fields.filter { it.embedded }.mapNotNull { f ->
        val ref = if (f.type.kind == "pointer") f.type.elem ?: return@mapNotNull null else f.type
        val decl = if (ref.kind == "named" && ref.pkg.isNotEmpty()) index.type(ref.pkg, ref.name) else null
        if (decl == null || decl.typeParams.isNotEmpty() || (decl.kind != "struct" && decl.kind != "interface")) null
        else decl to (if (via.isEmpty()) f.name else "$via.${f.name}")
    }

    // ------------------------------------------------------------ functions

    /** P-111 (Q456): [t].[m] is a builder step of the Go convention: a pointer-receiver method of a struct with parameters whose only result is `*T` of the same type, and whose doc does not say that it can be nil. Its result is non-null in Kotlin. */
    private fun isFluent(t: BindType, m: BindMethod): Boolean {
        if (!m.pointerRecv || m.params.isEmpty() || m.results.size != 1 || mentionsNil(m.doc)) return false
        val r = m.results[0].type
        val e = r.elem?.takeIf { r.kind == "pointer" } ?: return false
        return e.kind == "named" && e.pkg == pkg.path && e.name == t.name
    }

    /** P-111 / P-127: a function of this package whose only result is a pointer to one of its structs and whose doc does not mention nil (`huh.NewInput() *Input`, `regexp.MustCompile(s) *Regexp`) is non-null: the signature decides, not the name. The `error` result of `regexp.Compile` is what makes its nil possible, so it has two results and stays nullable. */
    private fun isConstructor(f: BindFunc): Boolean {
        if (f.results.size != 1 || mentionsNil(f.doc)) return false
        val r = f.results[0].type
        val e = r.elem?.takeIf { r.kind == "pointer" } ?: return false
        return e.kind == "named" && e.pkg == pkg.path && index.type(e.pkg, e.name)?.kind == "struct"
    }

    /**
     * P-160 (ADR-0048): a functional option or a similar maker, `func WithWidth(w int) Option` (`type Option func(*Model)`), `func LightDark(isDark bool) LightDarkFunc`: a function of this package whose
     * only result is one of its defined func types, that takes no value of that type (`tea.Batch(cmds ...Cmd) Cmd` passes a `nil` through and stays nullable) and whose doc does not mention nil.
     */
    private fun isFuncOption(f: BindFunc): Boolean {
        if (f.results.size != 1 || mentionsNil(f.doc)) return false
        val r = f.results[0].type
        if (!types.isOwnFuncType(r)) return false
        fun mentions(t: TypeRef?): Boolean = t != null && ((t.kind == "named" && t.pkg == r.pkg && t.name == r.name) || t.args.any(::mentions) || mentions(t.elem) || mentions(t.key) ||
            t.params.any { mentions(it.type) } || t.results.any { mentions(it.type) })
        return f.params.none { mentions(it.type) }
    }

    /**
     * P-160: the doc of a function with a `(T, error)` result says that the value can be nil without an error (`http.ProxyFromEnvironment`: "A nil URL and nil error are returned if no proxy
     * is defined"; `Request.MultipartReader`: "returns nil and an error"): the value stays nullable. What the doc says about the error or a non-nil value does not count (`Client.Do`: "If the
     * returned error is nil, the Response will contain a non-nil Body"). Not applied to a method of an interface or one that implements it: the two must agree, and are non-null.
     */
    private fun mentionsNilResult(doc: String): Boolean = mentionsNil(NIL_ABOUT_ERRORS.replace(doc, " "))

    private fun mentionsNil(doc: String): Boolean = Regex("""\bnil\b""", RegexOption.IGNORE_CASE).containsMatchIn(doc)

    private class Callable(val goName: String, val doc: String, val typeParams: List<BindTypeParam>, val params: List<BindParam>, val variadic: Boolean, val results: List<BindParam>)

    /** The Kotlin form of a Go signature: parameter list, return type, the value results (the `error` of the Go function excluded) and whether it had one. */
    private class Signature(
        val params: String, val returns: String, val valueType: String, val values: Int, val error: Boolean, val paramConv: String = "", val returnConv: String = "", val names: List<String> = emptyList(), val variadic: Boolean = false,
        /** The value type of the `fResult` twin: the results as nullable as Go may return them (P-160 makes only the throwing form non-null). */
        val twinValueType: String = valueType,
        /** P-160: the value results that the stub declares non-null although Go may return `nil` there, for `@GoName(nonNull = ...)`: the call checks them. */
        val checked: String = "",
    )

    /**
     * The Kotlin element type of a variadic parameter. P-164 (GK-026): a Go variadic of a func, interface or pointer element takes `nil` (bubbletea's
     * `Batch(cmds ...Cmd)` drops nil commands), so the element is nullable like a parameter that Kotlin passes; a func literal is parenthesised for the `?`.
     * A received value (a callback's parameter) keeps its non-null element.
     */
    private fun variadicElement(elem: TypeRef, received: Boolean): String {
        if (received) return types.map(elem, Pos.RECEIVED)
        val text = types.map(elem, Pos.PARAM)
        return if (elem.kind == "func") "($text)?" else text
    }

    /**
     * [nonNull]: the single pointer result is non-null by signature (P-111 / P-127, trusted); [listed]: the declaration is in `bind.nonNull` (P-160); [option]: a function that makes a
     * defined func type of its package ([isFuncOption], P-160).
     */
    private fun signature(c: Callable, received: Boolean = false, nonNull: Boolean = false, listed: Boolean = false, option: Boolean = false): Signature {
        val pos = if (received) Pos.RECEIVED else Pos.PARAM
        val used = HashSet<String>() // lookups only
        // P-68: the leading slice of an append-style function takes `null` (Go `nil`: `h.sum(null)`)
        val nilFirst = appendStyle(c)
        val names = ArrayList<String>()
        val params = c.params.mapIndexed { i, p ->
            var name = NameMapper.param(p.name, i)
            while (!used.add(name)) name += "_"
            names += name
            if (c.variadic && i == c.params.lastIndex) {
                val elem = p.type.elem ?: throw Unmappable("a variadic parameter that is not a slice")
                "vararg $name: ${variadicElement(elem, received)}"
            } else "$name: ${types.map(p.type, pos)}${if ((i == 0 && nilFirst) || (!received && isByteSlice(p.type))) "?" else ""}"
        }.joinToString(", ")
        // P-131 (Q440, ADR-0009): `Err() error` (`context.Context`, `bufio.Scanner`, `sql.Rows`) is an accessor, not a failing call: nil means "no error yet", so it is the value `GoError?`
        val accessor = c.params.isEmpty() && c.results.size == 1 && c.results[0].type.isError && c.goName == "Err"
        val error = c.results.lastOrNull()?.type?.isError == true && !accessor
        val values = if (error) c.results.dropLast(1) else c.results
        // P-140: a function or method whose only result is a channel and whose doc does not mention nil (`time.After`, `time.Tick`) returns a channel that is there, like the single pointer of [isConstructor]
        val channel = !error && values.size == 1 && values[0].type.kind == "chan" && !mentionsNil(c.doc)
        val mapped = values.mapIndexed { i, v -> types.map(v.type, if ((nonNull || channel) && i == 0) Pos.ELEMENT else Pos.RESULT) }
        // P-160 (GK-025, ADR-0048): the value of a `(T, error)` result is there when the error is not (the error is thrown), a `bind.nonNull` declaration and a functional option are declared
        // non-null by the user / the convention; each such value that Go could return as `nil` is non-null in Kotlin and checked at the call. The `fResult` twin keeps the nullable type.
        // P-236: a listed declaration also makes the elements of a slice result non-null (`List<DirEntry>` of `os.ReadDir`); the check covers every element
        fun nonNullForm(i: Int): String? = (types.nonNullResult(values[i].type) ?: if (listed) types.nonNullElements(values[i].type) else null)?.takeIf { it != mapped[i] }
        val checked = if (listed || option || (error && values.size == 1 && (received || !mentionsNilResult(c.doc)))) values.indices.filter { i -> nonNullForm(i) != null } else emptyList()
        val valueType = types.tuple(mapped.mapIndexed { i, m -> if (i in checked) nonNullForm(i)!! else m })
        val returns = if (valueType == types.unit()) "" else ": $valueType"
        val paramConv = convs(c.params.mapIndexed { i, p -> if (c.variadic && i == c.params.lastIndex) p.type.elem ?: p.type else p.type })
        return Signature(params, returns, valueType, values.size, error, paramConv, convs(values.map { it.type }), names, c.variadic, types.tuple(mapped), checked.joinToString(","))
    }

    /**
     * P-68: an append-style function (`hash.Hash.Sum(b []byte) []byte`, `strconv.AppendInt(dst []byte, ...) []byte`, `binary.Append(buf []byte, ...) ([]byte, error)`): its first parameter is a
     * slice that the first result continues, and it is named `Append...` or Go's documentation says that it appends. Go passes `nil` for "no prefix"; the Kotlin parameter is nullable.
     */
    private fun appendStyle(c: Callable): Boolean {
        val first = c.params.firstOrNull()?.type ?: return false
        val result = c.results.firstOrNull()?.type ?: return false
        if (c.variadic && c.params.size == 1) return false
        if (first.kind != "slice" || result.kind != "slice" || first.elem?.let { types.conv(it) } != result.elem?.let { types.conv(it) } || first.elem?.name != result.elem?.name) return false
        val appends = Regex("""\bappends\b""")
        return c.goName.startsWith("Append") || appends.containsMatchIn(c.doc.lineSequence().firstOrNull { it.isNotBlank() } ?: "") || appends.containsMatchIn(firstSentence(c.doc))
    }

    /**
     * P-236 (GK-075): the first sentence of a Go doc comment, over line breaks: `cipher.AEAD.Seal` says "Seal encrypts and authenticates plaintext, authenticates the / additional data and
     * appends the result to dst, returning the updated / slice." on three lines.
     */
    private fun firstSentence(doc: String): String {
        val paragraph = doc.trim().substringBefore("\n\n").lines().joinToString(" ") { it.trim() }
        val end = Regex("""\.(\s|$)""").find(paragraph)?.range?.first ?: return paragraph
        return paragraph.substring(0, end + 1)
    }

    /**
     * P-236 (GK-075, ADR-0009 amendment): a `[]byte` parameter of a call that Kotlin makes takes `null` (`ByteArray?`): nil is a valid Go slice, the usual "nothing" of `dst`,
     * `additionalData`, `b` (`gcm.Seal(nil, nonce, plaintext, nil)`). Not a parameter that Go hands to Kotlin (a method of a Go interface and the methods that implement one, a
     * callback): a Kotlin class implements those with `ByteArray`, which a nullable member would not override. Not `[N]byte` (an array is copied, `nil` has no length).
     */
    private fun isByteSlice(t: TypeRef): Boolean = t.kind == "slice" && t.elem?.kind == "basic" && (t.elem.name == "uint8" || t.elem.name == "byte")

    /** The conversions of [types] for the `params` / `returns` of `@GoName` (S5-07): comma separated, empty when no type needs one. */
    private fun convs(types: List<TypeRef>): String = this.types.let { m -> types.map { m.conv(it) } }.let { cs -> if (cs.all { it.isEmpty() }) "" else cs.joinToString(",") }

    /**
     * P-168 (GK-033): the KDoc of a function or method whose Go result is a tuple with an error (`(T, error)`, `(T1, T2, error)`) starts with that Go result list: the
     * error is thrown as `GoError`, and the stub's Kotlin result does not show it. The Go doc follows, after a blank line.
     */
    private fun kdocText(doc: String, results: List<BindParam>, error: Boolean): String {
        if (!error || results.size < 2) return doc
        val go = "Go: (" + results.joinToString(", ") { goText(it.type) } + "); a non-nil error is thrown as GoError"
        return if (doc.isBlank()) go else "$go\n\n$doc"
    }

    /** The Go spelling of [t] for a doc comment: a type of another package is qualified by its package name, `[]byte` and `any` are written as Go writes them. */
    private fun goText(t: TypeRef): String = when (t.kind) {
        "basic" -> if (t.name == "uint8") "byte" else t.name
        "named" -> {
            val qualifier = if (t.pkg.isEmpty() || t.pkg == pkg.path) "" else t.pkgName.ifEmpty { t.pkg.substringAfterLast('/') } + "."
            qualifier + t.name + if (t.args.isEmpty()) "" else t.args.joinToString(", ", "[", "]") { goText(it) }
        }
        "pointer" -> "*" + goText(t.elem!!)
        "slice" -> "[]" + goText(t.elem!!)
        "array" -> "[${t.len}]" + goText(t.elem!!)
        "map" -> "map[${goText(t.key!!)}]" + goText(t.elem!!)
        "chan" -> (if (t.dir == "recv") "<-chan " else if (t.dir == "send") "chan<- " else "chan ") + goText(t.elem!!)
        "interface" -> if (t.methods.isEmpty() && t.embeds.isEmpty() && t.unions.isEmpty()) "any" else "interface{...}"
        "struct" -> "struct{...}"
        "func" -> "func(...)"
        else -> t.name.ifEmpty { t.kind }
    }

    private fun function(f: BindFunc): String {
        return try {
            // P-26 (Q157): a type parameter with a core type (`S ~[]E`) is the slice / map itself in Kotlin (`List<E>`); it has no Kotlin type parameter, `typeParams` of `@GoName` says how Go writes it
            val cores = LinkedHashMap<String, TypeRef>()
            for (tp in f.typeParams) coreType(tp.constraint)?.let { cores[tp.name] = it }
            types.typeParams = f.typeParams.map { it.name }.toSet()
            types.substitutions = cores
            val kept = f.typeParams.filter { it.name !in cores }
            val tps = typeParameters(kept)
            val sig = signature(Callable(f.name, f.doc, f.typeParams, f.params, f.variadic, f.results), nonNull = isConstructor(f), listed = nonNull.has(f), option = isFuncOption(f))
            val tokens = typeTokens(f.typeParams, f.params.map { it.type } + f.results.map { it.type }, cores)
            val name = top.claim(f.name, NameMapper.lowerCamel(f.name))
            val sb = StringBuilder()
            kdoc(kdocText(f.doc, f.results, sig.error), "", sb)
            sb.append(annotation(name = f.name, pkg = pkg.path, error = sig.error, results = sig.values, params = sig.paramConv, returns = sig.returnConv, typeParams = tokens, nonNull = sig.checked)).append('\n')
            sb.append("public external fun ${if (tps.isEmpty()) "" else "$tps "}${NameMapper.escape(name)}(${sig.params})${sig.returns}")
            if (sig.error) {
                val twin = top.claim(f.name + "Result", name + "Result")
                sb.append("\n\n/** [${NameMapper.escape(name)}] that returns the failure as a [Result] instead of throwing it. */\n")
                sb.append(annotation(name = f.name, pkg = pkg.path, error = true, asResult = true, results = sig.values, params = sig.paramConv, returns = sig.returnConv, typeParams = tokens)).append('\n')
                sb.append("public external fun ${if (tps.isEmpty()) "" else "$tps "}${NameMapper.escape(twin)}(${sig.params}): ${types.resultOf(sig.twinValueType)}")
            }
            sb.toString()
        } catch (e: Unmappable) {
            "// omitted: func ${f.name}: ${e.reason}"
        } finally {
            types.typeParams = emptySet()
            types.substitutions = emptyMap()
        }
    }

    /**
     * P-26 (Q157): the core type of a constraint that is exactly `~[]E` / `~map[K]V` (also `interface{ ~[]E }`): the type that a Kotlin signature writes for the type parameter. Null for every
     * other constraint (the bound of [bound] applies).
     */
    private fun coreType(c: TypeRef): TypeRef? {
        if (c.kind != "interface" || c.methods.isNotEmpty() || c.embeds.isNotEmpty() || c.unions.size != 1 || c.unions[0].size != 1) return null
        return c.unions[0][0].type.takeIf { it.kind == "slice" || it.kind == "map" }
    }

    /**
     * P-26 (Q159, Q157): the `typeParams` token of every Go type parameter of a declaration (see `GoName.typeParams`), comma separated, empty when all are plain. [refs] are the types of its signature:
     * the use of a type parameter `T` is `*T` (a pointer: the class argument is written as the struct), a bare `T` (anything else: the class argument is its pointer, which is what Kotlin holds),
     * or both (`!`). An argument of a generic type counts as a bare use (the Go type argument is the same as Kotlin's, `weak.Make(ptr *T) Pointer[T]` is mixed).
     */
    private fun typeTokens(tps: List<BindTypeParam>, refs: List<TypeRef>, cores: Map<String, TypeRef>): String {
        if (tps.isEmpty()) return ""
        val all = refs + cores.values
        val tokens = tps.map { tp ->
            val core = cores[tp.name]
            when {
                core != null && core.kind == "slice" -> core.elem?.takeIf { it.kind == "typeparam" && it.name !in cores }?.let { "[]" + NameMapper.typeParam(it.name).trim('`') } ?: throw Unmappable("the core type of ${tp.name} is not built from type parameters")
                core != null -> {
                    val k = core.key?.takeIf { it.kind == "typeparam" && it.name !in cores }
                    val v = core.elem?.takeIf { it.kind == "typeparam" && it.name !in cores }
                    if (k == null || v == null) throw Unmappable("the core type of ${tp.name} is not built from type parameters")
                    "map[${NameMapper.typeParam(k.name).trim('`')}]${NameMapper.typeParam(v.name).trim('`')}"
                }
                else -> {
                    val use = HashSet<String>() // lookups only
                    all.forEach { uses(it, tp.name, use) }
                    if ("*" in use && "bare" in use) "!" else if ("*" in use) "*" else ""
                }
            }
        }
        return if (tokens.all { it.isEmpty() }) "" else tokens.joinToString(",")
    }

    private fun uses(t: TypeRef?, tp: String, out: MutableSet<String>) {
        if (t == null) return
        when {
            t.kind == "typeparam" -> if (t.name == tp) out += "bare"
            t.kind == "pointer" && t.elem?.kind == "typeparam" -> if (t.elem.name == tp) out += "*"
            else -> {
                t.args.forEach { uses(it, tp, out) }; uses(t.elem, tp, out); uses(t.key, tp, out)
                t.params.forEach { uses(it.type, tp, out) }; t.results.forEach { uses(it.type, tp, out) }
            }
        }
    }

    /** The types in the members of a generic Go type (its methods, fields and, for a named function type, the function). */
    private fun typeRefsOf(t: BindType): List<TypeRef> =
        t.methods.flatMap { m -> m.params.map { it.type } + m.results.map { it.type } } + t.fields.map { it.type } + listOfNotNull(t.underlying)

    /** The parameter list of [params] with `noinline` before each parameter of a (non-null) function type: the extension is inline and only passes them on. */
    private fun noinline(params: String, types: List<TypeRef>): String {
        val parts = splitParams(params)
        return parts.mapIndexed { i, part -> if (types.getOrNull(i)?.kind == "func" && part.substringAfter(": ").startsWith("(")) "noinline $part" else part }.joinToString(", ")
    }

    /** The parameters of a Kotlin parameter list, split at the commas outside of angle brackets and parentheses. */
    private fun splitParams(params: String): List<String> {
        val out = ArrayList<String>()
        var depth = 0
        var start = 0
        for ((i, ch) in params.withIndex()) when (ch) {
            '<', '(' -> depth++
            '>' -> if (i == 0 || params[i - 1] != '-') depth--
            ')' -> depth--
            ',' -> if (depth == 0) { out += params.substring(start, i).trim(); start = i + 1 }
        }
        if (params.isNotBlank()) out += params.substring(start).trim()
        return out
    }

    /**
     * P-26 (Q157, owner decision 2): the `fResult` twin of a method of a Go interface that can fail, as an extension function of the interface (`fun Reader.readResult(p): Result<Int>`): it calls the plain
     * method statically and holds the `GoError` that it throws, so it works for every implementor, and a Kotlin class that implements the interface implements the plain method. An inline function with
     * a Kotlin body: no Go function and no change of the call lowering (as [closer]). A method that a super-interface of the stub already has gets its twin there.
     */
    private fun interfaceTwins(t: BindType): List<String> {
        val inherited = HashSet<String>().also { s -> for ((_, d) in supertypes(t)) d.methods.forEach { s += it.name } } // lookups only
        val out = ArrayList<String>()
        types.typeParams = t.typeParams.map { it.name }.toSet()
        try {
            for (m in t.methods) {
                if (m.name in inherited || m.results.lastOrNull()?.type?.isError != true || (m.name == "Err" && m.params.isEmpty() && m.results.size == 1)) continue
                val member = kotlinNames[m] ?: continue
                try {
                    val sig = signature(Callable(m.name, m.doc, emptyList(), m.params, m.variadic, m.results), received = true)
                    val self = NameMapper.escape(t.name) + typeArguments(t.typeParams)
                    val tps = typeParameters(t.typeParams)
                    val twin = NameMapper.escape(NameMapper.lowerCamel(m.name) + "Result")
                    val args = sig.names.mapIndexed { i, n -> (if (sig.variadic && i == sig.names.lastIndex) "*" else "") + NameMapper.escape(n) }.joinToString(", ")
                    out += "/** [${NameMapper.escape(member)}] of the interface that returns the failure as a [Result] instead of throwing it. */\n" +
                        "public inline fun ${if (tps.isEmpty()) "" else "$tps "}$self.$twin(${noinline(sig.params, m.params.map { it.type })}): ${types.resultOf(sig.twinValueType)} =\n" +
                        "    try {\n" +
                        "        kotlin.Result.success(this.${NameMapper.escape(member)}($args))\n" +
                        "    } catch (e: ${types.goError()}) {\n" +
                        "        kotlin.Result.failure(e)\n" +
                        "    }"
                } catch (e: Unmappable) {
                    // the method itself is omitted in the interface: no twin
                }
            }
        } finally {
            types.typeParams = emptySet()
        }
        return out
    }

    // ------------------------------------------------------------ constants and variables

    private fun value(v: BindValue): String = try {
        if (v.kind == "const") constant(v) else variable(v)
    } catch (e: Unmappable) {
        "// omitted: ${v.kind} ${v.name}: ${e.reason}"
    }

    private fun variable(v: BindValue): String {
        // P-160: a variable of `bind.nonNull` (`encoding/base64.StdEncoding`) is non-null, its read is checked
        val listed = if (nonNull.has(v)) types.nonNullResult(v.type) else null
        val type = listed ?: types.map(v.type, Pos.FIELD)
        val name = top.claim(v.name, NameMapper.lowerCamel(v.name))
        val sb = StringBuilder()
        kdoc(v.doc, "", sb)
        sb.append(annotation(name = v.name, pkg = pkg.path, returns = types.conv(v.type), nonNull = if (listed != null) "0" else "")).append('\n')
        sb.append("public external var ${NameMapper.escape(name)}: $type")
        return sb.toString()
    }

    /** A constant of a basic type is a `const val`; one of a named Go type (`SameSite`) has no Kotlin literal and is an external property. */
    private fun constant(v: BindValue): String {
        val type = types.map(v.type, Pos.ELEMENT)
        val name = top.claim(v.name, v.name)
        val sb = StringBuilder()
        kdoc(v.doc, "", sb)
        sb.append(annotation(name = v.name, pkg = pkg.path, returns = types.conv(v.type))).append('\n')
        if (v.type.kind != "basic") {
            sb.append("public external val ${NameMapper.escape(name)}: $type")
        } else if (type.substringAfterLast('.') == "Char" && charLiteral(v.constValue) == null) {
            // P-182 (GK-046): a Go `rune` is an int32, a Kotlin `Char` literal stops at '￿' (and Go rejects a surrogate literal): a rune constant beyond it
            // (Bubble Tea's `KeyUp` is 1114113, above `unicode.MaxRune`) is an external property, read as the Go constant itself. `1114113.toChar()` in a
            // `const val` would be folded by the frontend to a 16-bit char, so there is no `const val` form.
            val value = v.constValue.toLongOrNull()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE } ?: throw Unmappable("constant ${v.constValue} is not a rune")
            sb.append("public external val ${NameMapper.escape(name)}: $type // rune $value, beyond a Char literal: the Go constant is read")
        } else {
            // the frontend rejects `const val x: Int = 4294967296` (the literal is a `Long`, found by the stub compile test): an integer constant beyond 32 bits is a `Long`
            val kt = type.substringAfterLast('.')
            // the same for an unsigned constant beyond 32 bits: `4294967296u` is a `ULong` literal
            val wide = (kt == "Int" && v.constValue.toLongOrNull()?.let { it !in Int.MIN_VALUE..Int.MAX_VALUE } == true) ||
                (kt == "UInt" && v.constValue.toULongOrNull()?.let { it > UInt.MAX_VALUE.toULong() } == true)
            val wideKt = if (kt == "UInt") "ULong" else "Long"
            sb.append("public const val ${NameMapper.escape(name)}: ${if (wide) wideKt else type} = ${literal(v.constValue, if (wide) wideKt else kt)}")
        }
        return sb.toString()
    }

    /** The Kotlin literal of a Go constant of the Kotlin type [kt]; a value that the type cannot hold is omitted (`uint64` constants above `Long.MAX_VALUE`). */
    private fun literal(go: String, kt: String): String = when (kt) {
        "Boolean" -> if (go == "true" || go == "false") go else throw Unmappable("constant value '$go'")
        "String" -> kotlinString(goUnquote(go) ?: throw Unmappable("constant string $go"))
        // `-2147483648` is the negation of a literal that does not fit an `Int`, `-9223372036854775808` of one that does not fit a `Long`: the minimum is written as `(min + 1) - 1`
        "Int", "Long" -> go.toLongOrNull()?.let { v -> if ((kt == "Int" && v == Int.MIN_VALUE.toLong()) || v == Long.MIN_VALUE) "${v + 1} - 1" else v.toString() } ?: throw Unmappable("constant $go does not fit 64 bits")
        // P-07: unsigned literals (`255u`, `18446744073709551615uL`); the type of the literal gives the range, so one that does not fit is an error here, not in the frontend
        "UByte" -> go.toLongOrNull()?.takeIf { it in 0..255 }?.let { "${it}u" } ?: throw Unmappable("constant $go does not fit a UByte")
        "UShort" -> go.toLongOrNull()?.takeIf { it in 0..65535 }?.let { "${it}u" } ?: throw Unmappable("constant $go does not fit a UShort")
        "UInt" -> go.toULongOrNull()?.takeIf { it <= UInt.MAX_VALUE.toULong() }?.let { "${it}u" } ?: throw Unmappable("constant $go does not fit a UInt")
        "ULong" -> go.toULongOrNull()?.let { "${it}uL" } ?: throw Unmappable("constant $go does not fit 64 bits")
        "Byte" -> go.toLongOrNull()?.takeIf { it in Byte.MIN_VALUE..Byte.MAX_VALUE }?.toString() ?: throw Unmappable("constant $go does not fit a Byte")
        "Short" -> go.toLongOrNull()?.takeIf { it in Short.MIN_VALUE..Short.MAX_VALUE }?.toString() ?: throw Unmappable("constant $go does not fit a Short")
        "Double" -> go.toDoubleOrNull()?.takeIf { it.isFinite() }?.toString() ?: throw Unmappable("constant $go is not a plain floating point number")
        "Float" -> go.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { "${it.toFloat()}f" } ?: throw Unmappable("constant $go is not a plain floating point number")
        "Char" -> charLiteral(go) ?: throw Unmappable("constant $go is not a Char")
        else -> throw Unmappable("constant of type $kt")
    }

    /** The Kotlin literal of a rune constant that a `Char` literal can write and Go reads back (no surrogate), or null. */
    private fun charLiteral(go: String): String? = go.toLongOrNull()?.takeIf { it in 0..0xFFFF && it !in 0xD800..0xDFFF }?.let { "'\\u%04x'".format(it) }

    // ------------------------------------------------------------ pieces

    private fun typeParameters(tps: List<BindTypeParam>): String =
        if (tps.isEmpty()) "" else tps.joinToString(", ", "<", ">") { tp -> NameMapper.typeParam(tp.name) + (bound(tp)?.let { " : $it" } ?: "") }

    private fun typeArguments(tps: List<BindTypeParam>): String = if (tps.isEmpty()) "" else tps.joinToString(", ", "<", ">") { NameMapper.typeParam(it.name) }

    /** The Kotlin upper bound of a Go constraint: none for `any` and `comparable`, the interface for a method constraint; a type set (`~int | string`) has no Kotlin form. */
    private fun bound(tp: BindTypeParam): String? = bound(tp.constraint, tp.name)

    /** P-26 (owner decision 3): `cmp.Ordered` is `Comparable<T>` (the numbers, `String`, `Char` of Kotlin: `slices.Sort`, `slices.Max`, `cmp.Compare`); a type set without a core type stays omitted. */
    private fun bound(c: TypeRef, name: String): String? = when (c.kind) {
        "interface" -> if (c.unions.isEmpty() && c.methods.isEmpty() && c.embeds.all { it.kind == "named" && it.pkg.isEmpty() }) null else throw Unmappable("a type-set constraint")
        "named" -> {
            val decl = if (c.pkg.isEmpty()) null else index.type(c.pkg, c.name)
            when {
                c.pkg.isEmpty() -> null
                c.pkg == "cmp" && c.name == "Ordered" && decl != null && decl.underlying?.unions?.isNotEmpty() == true -> "kotlin.Comparable<${NameMapper.typeParam(name)}>"
                decl != null && decl.underlying?.unions?.isNotEmpty() == true -> throw Unmappable("the type-set constraint ${c.pkg}.${c.name}")
                // Q404: an unexported constraint (`intType` of `rand.N`) is a type set that the program cannot see: omitted, not an unbounded type parameter
                decl == null && c.name.firstOrNull()?.isLowerCase() == true -> throw Unmappable("the unexported constraint ${c.pkg}.${c.name}")
                decl == null -> null
                else -> types.map(c, Pos.ELEMENT).removeSuffix("?")
            }
        }
        else -> throw Unmappable("constraint kind '${c.kind}'")
    }

    /** `@gokotlin.GoName(...)` with the arguments that are not the default. */
    private fun annotation(name: String = "", pkg: String = "", recv: String = "", error: Boolean = false, asResult: Boolean = false, results: Int = 0, via: String = "", params: String = "", returns: String = "", typeParams: String = "", nonNull: String = ""): String {
        val args = ArrayList<String>()
        if (name.isNotEmpty()) args += "name = ${kotlinString(name)}"
        if (pkg.isNotEmpty()) args += "pkg = ${kotlinString(pkg)}" + StubGenerator.pkgNameArgument(pkg, this.pkg.name)
        if (recv.isNotEmpty()) args += "recv = ${kotlinString(recv)}"
        if (error) args += "error = true"
        if (asResult) args += "asResult = true"
        if (results != 0) args += "results = $results"
        if (via.isNotEmpty()) args += "via = ${kotlinString(via)}"
        if (params.isNotEmpty()) args += "params = ${kotlinString(params)}"
        if (returns.isNotEmpty()) args += "returns = ${kotlinString(returns)}"
        if (typeParams.isNotEmpty()) args += "typeParams = ${kotlinString(typeParams)}"
        if (nonNull.isNotEmpty()) args += "nonNull = ${kotlinString(nonNull)}"
        return "@gokotlin.GoName(${args.joinToString(", ")})"
    }

    private companion object {
        /** The underlying types of the named Go integer types that [integerConversions] covers. */
        val INTEGER_TYPES = setOf("int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "byte", "rune")
        /** Members that every Kotlin class has or that the stub adds: a Go method of that name keeps its Go spelling. */
        val RESERVED = setOf("copy", "toString", "hashCode", "equals")
        /** What a Go doc says about an error or a non-nil value, not about a nil result ([mentionsNilResult]): `non-nil`, `err is nil`, `err != nil`, `error == nil`, `nil error`. */
        val NIL_ABOUT_ERRORS = Regex("""\bnon-nil\b|\b(?:err|error|errors)\s*(?:is|==|!=|was)\s*(?:not\s+)?nil\b|\bnil\s+(?:err|error)s?\b""", RegexOption.IGNORE_CASE)

        /** A Go doc comment as KDoc: `*` followed by `/` and `/` followed by `*` would end or open a comment inside it. */
        fun kdoc(doc: String, indent: String, sb: StringBuilder) {
            if (doc.isBlank()) return
            sb.append(indent).append("/**\n")
            for (line in doc.trimEnd().lines()) {
                val text = line.trimEnd().replace("*/", "*&#47;").replace("/*", "&#47;*")
                sb.append(indent).append(if (text.isEmpty()) " *" else " * $text").append('\n')
            }
            sb.append(indent).append(" */\n")
        }

        /** A Kotlin string literal: ASCII only, `$` and the quote escaped. */
        fun kotlinString(s: String): String {
            val sb = StringBuilder("\"")
            for (c in s) when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '$' -> sb.append("\\$")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c.code < 0x20 || c.code > 0x7e -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
            return sb.append('"').toString()
        }

        /** The value of a Go interpreted string literal (`"a\tb"`, the form `go/constant` prints), or null when it is not one. */
        fun goUnquote(lit: String): String? {
            if (lit.length < 2 || lit[0] != '"' || lit.last() != '"') return null
            val sb = StringBuilder()
            var i = 1
            val end = lit.length - 1
            while (i < end) {
                val c = lit[i++]
                if (c != '\\') { sb.append(c); continue }
                if (i >= end) return null
                when (val e = lit[i++]) {
                    'a' -> sb.append('\u0007'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r')
                    't' -> sb.append('\t'); 'v' -> sb.append('\u000b'); '\\' -> sb.append('\\'); '"' -> sb.append('"'); '\'' -> sb.append('\'')
                    'x' -> { sb.append(lit.substring(i, i + 2).toInt(16).toChar()); i += 2 }
                    'u' -> { sb.append(lit.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    'U' -> { sb.appendCodePoint(lit.substring(i, i + 8).toInt(16)); i += 8 }
                    in '0'..'7' -> { sb.append(lit.substring(i - 1, i + 2).toInt(8).toChar()); i += 2 }
                    else -> return null
                }
            }
            return sb.toString()
        }
    }
}
