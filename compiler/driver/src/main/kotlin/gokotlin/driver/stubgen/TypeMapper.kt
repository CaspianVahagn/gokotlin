package gokotlin.driver.stubgen

/** A Go type with no Kotlin form (`unsafe.Pointer`, complex numbers, an anonymous struct): the API that mentions it is omitted with this reason, never reported as an error. */
class Unmappable(val reason: String) : Exception(reason, null, false, false)

/** Where a Go type is written: decides nullability and the collection kind (`[]T` is `List<T>` in a parameter or result, `MutableList<T>` in a field or variable, ADR-0009). */
enum class Pos {
    /** A parameter of a function or method that Kotlin calls: a pointer is nullable (`T?`, P-19 Q158: Go may take `nil` there, a non-null argument needs no check), so is an interface (`http.ListenAndServe(addr, nil)`). */
    PARAM,

    /** A type nested in another (an element, a key, a type argument, an alias target, a constraint, the type of a variable): a pointer is non-null, as `[]*T` holds non-nil pointers. */
    ELEMENT,

    /** A value that Go hands to Kotlin code that implements or receives a call (a parameter of a Go callback or of an interface method): never `null` unless Go's type is `error` or `any`. */
    RECEIVED,

    RESULT,
    FIELD,
}

/** What the generator knows of the packages it was given: a declaration by import path and name. */
class PackageIndex(packages: List<BindPackage>) {
    private val byPath: Map<String, BindPackage> = packages.associateBy { it.path }
    private val types: Map<Pair<String, String>, BindType> = packages.flatMap { p -> p.types.map { (p.path to it.name) to it } }.toMap()

    /**
     * P-66: the interfaces of the bound packages that a type of another bound package satisfies without that package being able to name them (`syscall.Signal` is an `os.Signal`):
     * type (`syscall.Signal`) to its interfaces (`os.Signal`), sorted. Only interfaces that are bound count.
     */
    private val satisfied: Map<String, List<String>> = java.util.TreeMap<String, java.util.TreeSet<String>>().also { m ->
        for (p in packages) for (t in p.types) for (impl in t.implementedBy) m.getOrPut(impl) { java.util.TreeSet() } += p.path + "." + t.name
    }.mapValues { it.value.toList() }

    fun interfacesSatisfiedBy(qualified: String): List<String> = satisfied[qualified].orEmpty()

    fun pkg(path: String): BindPackage? = byPath[path]
    fun type(pkg: String, name: String): BindType? = types[pkg to name]
    fun type(qualified: String): BindType? {
        val dot = qualified.lastIndexOf('.')
        return if (dot < 0) null else type(qualified.substring(0, dot), qualified.substring(dot + 1))
    }
}

/** The named types that the stubs mention without a declaration (a package that was not bound, an unexported type): they become opaque classes. Sorted, so the output is deterministic. */
class OpaqueTypes {
    private val found = java.util.TreeMap<Pair<String, String>, Int>(compareBy({ it.first }, { it.second }))

    private val names = java.util.TreeMap<String, String>()

    fun add(pkg: String, name: String, typeArgs: Int, pkgName: String = "") {
        found.merge(pkg to name, typeArgs, ::maxOf)
        if (pkgName.isNotEmpty()) names[pkg] = pkgName
    }
    /** The package clause name of an unbound package that the bind data of a reference carried (empty: what the import path suggests). */
    fun packageName(pkg: String): String = names[pkg].orEmpty()
    fun inPackage(pkg: String): List<Pair<String, Int>> = found.filterKeys { it.first == pkg }.map { (k, v) -> k.second to v }
    val packages: List<String> get() = found.keys.map { it.first }.distinct()
}

/**
 * Go type -> Kotlin type text (the table of plan section S5.3). A type of another stub package is written with its package (`go.net.url.URL`); a Kotlin
 * standard type is written bare unless the package declares a type of the same name (`go.math.big.Int` would hide `Int`), then fully qualified.
 * Integer types: Go has unsigned and 32-bit types that gokotlin has no counterpart for (D3), they take the signed Kotlin type of the same width (ADR-0009).
 */
class TypeMapper(
    private val index: PackageIndex,
    private val pkg: String,
    private val shadowed: Set<String>,
    private val opaque: OpaqueTypes,
) {
    /** The type parameters in scope: a `typeparam` reference is one of them. */
    var typeParams: Set<String> = emptySet()

    /** P-26: the type parameters that a Kotlin signature writes as their core type (`S ~[]E` is `List<E>`): a reference to one is the mapped core type. */
    var substitutions: Map<String, TypeRef> = emptyMap()

    fun std(name: String, qualifier: String = "kotlin"): String = if (name in shadowed) "$qualifier.$name" else name

    fun map(t: TypeRef, pos: Pos): String = when (t.kind) {
        "basic" -> basic(t.name)
        "named" -> named(t, pos)
        "typeparam" -> substitutions[t.name]?.let { map(it, pos) } ?: NameMapper.typeParam(t.name)
        "pointer" -> pointer(t, pos)
        "slice" -> slice(t, pos)
        // P-47: `[N]byte` and the arrays of the primitives that need no conversion are copied: a `ByteArray` (P-166) / `List<T>` in Kotlin ([conv] says how), the other arrays stay `Array<T>`
        // (and a call that needs one is reported)
        "array" -> when {
            arrayToken(t) == "!" -> "${std("Array")}<${map(t.elem!!, Pos.ELEMENT)}>"
            isByte(t.elem!!) -> std("ByteArray")
            else -> "${std("List", "kotlin.collections")}<${map(t.elem, Pos.ELEMENT)}>"
        }
        "map" -> {
            val kind = if (pos == Pos.FIELD) "MutableMap" else "Map"
            "${std(kind, "kotlin.collections")}<${map(t.key!!, Pos.ELEMENT)}, ${map(t.elem!!, Pos.ELEMENT)}>"
        }
        "chan" -> {
            // P-137: `<-chan time.Time` is a `RecvValChan<Time>`: the element is converted when it is received
            val name = when (t.dir) { "recv" -> if (conv(t.elem!!) == "val") "RecvValChan" else "RecvChan"; "send" -> "SendChan"; else -> "Chan" }
            nullable("${std(name)}<${map(t.elem!!, Pos.ELEMENT)}>", pos)
        }
        "func" -> function(t, pos)
        "interface" -> if (t.methods.isEmpty() && t.embeds.isEmpty() && t.unions.isEmpty()) "${std("Any")}?" else throw Unmappable("an interface type written in place")
        // `chan struct{}` is the signal channel: gokotlin writes the empty struct of a type argument `Unit` (D9)
        "struct" -> if (t.fields.isEmpty()) std("Unit") else throw Unmappable("an anonymous struct type")
        else -> throw Unmappable("type kind '${t.kind}'")
    }

    /**
     * P-160 (ADR-0048): the non-null Kotlin type of the result [t] when the stub declares it non-null (`(T, error)`, `bind.nonNull`, a functional option), or null when [t] has no `nil` that
     * means "absent" there: a pointer to a bound or opaque type (`File`), a pointer to a slice (`MutableList<T>`), a non-empty interface or a defined func type (`Conn`, `Cmd`), a func value, a
     * channel. Left as they are: a pointer to a basic type (`Int?` is the Go `*int`, `Int` would be another Go type), a pointer to a type parameter, `error` and `any` (their `nil` is a value), slices
     * and maps (never null in a result), struct values. The call checks the Go value (`rt.NonNil`).
     */
    fun nonNullResult(t: TypeRef): String? {
        val eligible = when (t.kind) {
            "pointer" -> t.elem?.let { e -> (e.kind == "named" && e.pkg.isNotEmpty()) || e.kind == "slice" } == true
            "named" -> t.pkg.isNotEmpty() && !isIterator(t)
            "func", "chan" -> true
            else -> false
        }
        if (!eligible) return null
        if (t.kind == "func") return function(t, Pos.ELEMENT)
        return map(t, Pos.RESULT).takeIf { it.endsWith("?") }?.removeSuffix("?")
    }

    /**
     * P-236 (GK-058, ADR-0048 amendment): the Kotlin type of the slice result [t] with non-null elements when a `bind.nonNull` symbol declares them so and they can be nil in Go: an
     * interface element (`[]DirEntry` of `os.ReadDir` is `List<DirEntry>`, not `List<DirEntry?>`). Null for anything else: a slice whose elements are non-null already (`[]*T`, `[]string`,
     * a func element), `[]byte`, `[]error` and `[]any` (their nil is a value). The call checks every element (`rt.NonNil`).
     */
    fun nonNullElements(t: TypeRef): String? {
        val e = t.elem?.takeIf { t.kind == "slice" && !isByte(it) } ?: return null
        if (!map(e, Pos.ELEMENT).endsWith("?")) return null
        val element = nonNullResult(e) ?: return null
        return "${std("List", "kotlin.collections")}<$element>"
    }

    /** P-160: [t] is a defined func type of the package of the stub, or an alias of one (`progress.Option`, `lipgloss.LightDarkFunc`), not generic. */
    fun isOwnFuncType(t: TypeRef): Boolean = t.kind == "named" && t.pkg == pkg && t.args.isEmpty() && index.type(t.pkg, t.name)?.let(::isFuncType) == true

    /** `nil` is plausible in a result or a field, not in a parameter. */
    private fun nullable(text: String, pos: Pos): String = if (pos == Pos.ELEMENT || pos == Pos.RECEIVED || pos == Pos.PARAM) text else "$text?"

    /** A pointer is nullable in a parameter that Kotlin passes (Q158), a result and a field; not where Go hands one to Kotlin code (RECEIVED) or inside another type. */
    private fun nullablePointer(text: String, pos: Pos): String = if (pos == Pos.ELEMENT || pos == Pos.RECEIVED) text else "$text?"

    private fun basic(name: String): String = when (name) {
        "bool", "untyped bool" -> std("Boolean")
        "string", "untyped string" -> std("String")
        "int", "int32", "untyped int", "untyped rune" -> std("Int")
        "int8" -> std("Byte")
        "int16" -> std("Short")
        "int64" -> std("Long")
        // P-07 (Q155): the unsigned types are the unsigned Kotlin types of the same value range (D3: `uint` is `UInt`, 64 bit like `Int`); a `[]byte` is a `ByteArray` (see [slice])
        "uint", "uint32" -> std("UInt")
        "uint8", "byte" -> std("UByte")
        "uint16" -> std("UShort")
        "uint64", "uintptr" -> std("ULong")
        "float32" -> std("Float")
        "float64", "untyped float" -> std("Double")
        "rune" -> std("Char")
        "complex64", "complex128", "untyped complex" -> throw Unmappable("complex numbers have no Kotlin type")
        "unsafe.Pointer" -> throw Unmappable("unsafe.Pointer has no Kotlin type")
        else -> throw Unmappable("basic type '$name'")
    }

    private fun named(t: TypeRef, pos: Pos): String {
        if (t.pkg.isEmpty()) return when (t.name) {
            "error" -> "${std("GoError")}?"
            "any" -> "${std("Any")}?"
            "comparable" -> std("Any")
            else -> throw Unmappable("predeclared type '${t.name}'")
        }
        // P-80: a Go iterator is a Kotlin `Sequence` (ADR-0023: `Sequence<T>` is `iter.Seq[T]`); `iter.Seq2[K, V]` yields `Pair<K, V>`
        if (isIterator(t)) {
            val args = t.args.map { map(it, Pos.ELEMENT) }
            return "${std("Sequence", "kotlin.sequences")}<${if (args.size == 2) "${std("Pair")}<${args[0]}, ${args[1]}>" else args[0]}>"
        }
        val decl = index.type(t.pkg, t.name)
        if (decl == null) opaque.add(t.pkg, t.name, t.args.size, t.pkgName)
        val args = if (t.args.isEmpty()) "" else t.args.joinToString(", ", "<", ">") { map(it, Pos.ELEMENT) }
        val text = NameMapper.qualified(t.pkg, t.name, pkg) + args
        // P-154: a defined func type is nilable where Go may hold `nil` (a result, a field, a parameter), not inside another type
        val nilable = decl != null && pos != Pos.RECEIVED && ((isNilable(decl) && !isEmptyInterface(decl)) || (isFuncType(decl) && pos != Pos.ELEMENT))
        return if (nilable) "$text?" else text
    }

    /** An interface value can be `nil` anywhere (`http.ListenAndServe(addr, nil)`). */
    /** A named empty interface, or an alias of one (`Msg = uv.Event`): `Any?` in Kotlin, which needs no `?` of its own (P-105). */
    private fun isEmptyInterface(decl: BindType): Boolean =
        decl.isEmptyInterface || (decl.kind == "alias" && decl.underlying?.let { u -> u.kind == "named" && u.pkg.isNotEmpty() && index.type(u.pkg, u.name)?.let(::isEmptyInterface) == true } == true)

    private fun isNilable(decl: BindType): Boolean = decl.kind == "interface" ||
        (decl.kind == "alias" && decl.underlying?.let { u -> u.kind == "interface" || (u.kind == "named" && u.pkg.isNotEmpty() && index.type(u.pkg, u.name)?.let(::isNilable) == true) } == true)

    /**
     * P-154: a defined Go func type (`type Cmd func() Msg`, bubbletea) or an alias of one, or of a func type: its Kotlin type is a function type (or a class that can be called),
     * which Go holds as `nil` like any func value. The rule 1 of the stubs writes a function value `(…)?` in a result, so the named form is `Cmd?` too.
     */
    private fun isFuncType(decl: BindType): Boolean = when (decl.kind) {
        "named" -> decl.underlying?.kind == "func"
        "alias" -> decl.underlying?.let { u -> u.kind == "func" || (u.kind == "named" && u.pkg.isNotEmpty() && index.type(u.pkg, u.name)?.let(::isFuncType) == true) } == true
        else -> false
    }

    private fun pointer(t: TypeRef, pos: Pos): String {
        val e = t.elem!!
        return when (e.kind) {
            // a pointer to a value type is the nullable type in gokotlin (`Int?` is `*int`), to a slice it is the `MutableList` itself (ADR-0004)
            "basic" -> map(e, Pos.ELEMENT) + "?"
            "slice" -> nullablePointer("${std("MutableList", "kotlin.collections")}<${map(e.elem!!, Pos.ELEMENT)}>", pos)
            "named" -> {
                if (e.pkg.isEmpty()) throw Unmappable("pointer to the predeclared type '${e.name}'")
                val decl = index.type(e.pkg, e.name)
                if (decl != null && decl.kind == "interface") throw Unmappable("pointer to an interface")
                if (decl != null && decl.kind == "alias") throw Unmappable("pointer to the alias ${e.name}")
                nullablePointer(map(e, Pos.ELEMENT).removeSuffix("?"), pos)
            }
            "typeparam" -> nullablePointer(map(e, Pos.ELEMENT), pos)
            else -> throw Unmappable("pointer to a ${e.kind} type")
        }
    }

    private fun slice(t: TypeRef, pos: Pos): String {
        // P-166 (GK-036, ADR-0009 amendment): a `[]byte` is a `ByteArray` in every position (a field too: an array is mutable already), the `[]int8` that `String.toByteArray()` and
        // `ByteArray.decodeToString()` work on; the call converts it with `rt.Bytes` / `rt.Int8s`, which share the memory
        if (isByte(t.elem!!)) return std("ByteArray")
        val kind = if (pos == Pos.FIELD) "MutableList" else "List"
        return "${std(kind, "kotlin.collections")}<${map(t.elem, Pos.ELEMENT)}>"
    }

    /**
     * P-47: `bytes[N]` for `[N]byte`, `arr[N]` for an array of a primitive type that Kotlin has as it is (`[4]int64`), else `!`. Kotlin holds the array as a `List<T>`, a copy of its elements:
     * a result is sliced from a temporary, a parameter is the Go conversion `[N]T(list)` (a list shorter than N panics, a longer one is cut).
     */
    private fun arrayToken(t: TypeRef): String {
        val e = t.elem!!
        val n = t.len ?: return "!"
        return when {
            isByte(e) -> "bytes[$n]"
            e.kind == "basic" && conv(e).isEmpty() -> "arr[$n]"
            else -> "!"
        }
    }

    private fun isByte(t: TypeRef): Boolean = t.kind == "basic" && (t.name == "uint8" || t.name == "byte")

    /** `func(A, B) R` is `(A, B) -> R`; a Go result list of 2 or 3 is a `Pair` / `Triple` (an `error` among them is a `GoError?` value, a function value cannot throw). */
    private fun function(t: TypeRef, pos: Pos): String {
        val params = t.params.joinToString(", ") { map(it.type, Pos.RECEIVED) }
        val ret = tuple(t.results.map { map(it.type, Pos.RESULT) })
        val text = "($params) -> $ret"
        return if (pos == Pos.PARAM || pos == Pos.ELEMENT || pos == Pos.RECEIVED) text else "($text)?"
    }

    /** The Kotlin return type for [values]: `Unit`, the type, a `Pair` or a `Triple`. */
    fun tuple(values: List<String>): String = when (values.size) {
        0 -> std("Unit")
        1 -> values[0]
        2 -> "${std("Pair")}<${values.joinToString(", ")}>"
        3 -> "${std("Triple")}<${values.joinToString(", ")}>"
        else -> throw Unmappable("${values.size} results (Kotlin has Pair and Triple)")
    }

    /**
     * How the Kotlin form of the Go type [t] differs from the Go type (S5-07, the `params` / `returns` of `@GoName`): the empty string when the Go mapping of the
     * Kotlin type is the Go type itself, else the conversion that the call codegen applies: `val` (a struct passed or returned by value, which Kotlin holds as a
     * pointer), `bytes` (`[]byte`, which Kotlin holds as `[]int8`), `error` (an `error` value, which Kotlin holds as a `GoError`), the Go integer type that has
     * no Kotlin counterpart of its own (`int32`, `uint32`, `uintptr`: `int` and `uint` are `Int` and `UInt`, P-07), or `!` for a type that no conversion handles (the call is reported by the codegen).
     */
    fun conv(t: TypeRef): String = when (t.kind) {
        "basic" -> when (t.name) {
            "int32", "uint32", "uintptr" -> t.name
            "int", "int8", "int16", "int64", "uint", "uint8", "byte", "uint16", "uint64", "float32", "float64", "rune", "bool", "string", "untyped int", "untyped rune", "untyped float", "untyped string", "untyped bool" -> ""
            else -> "!"
        }
        "named" -> named(t)
        "pointer" -> {
            val e = t.elem!!
            when {
                e.kind == "named" && e.pkg.isNotEmpty() && e.args.isEmpty() -> index.type(e.pkg, e.name).let { d -> if (d == null || d.kind == "struct") "" else "!" }
                // P-108: `*Select[T]`, a pointer to an instance of a generic struct, is the pointer a stub class is (a result or a receiver); the type arguments must be ones that Kotlin writes the same way
                e.kind == "named" && e.pkg.isNotEmpty() && isGenericStruct(e) && plainArguments(e) -> ""
                // P-47: `*int32` (`atomic.AddInt32`) has no Kotlin form (`Int?` is a `*int`): `!*int32` names the reason in the diagnostic
                e.kind == "basic" -> conv(e).let { if (it.isEmpty()) "" else "!*" + e.name }
                e.kind == "slice" -> if (conv(e).isEmpty()) "" else "!"
                // `*T` of a generic type (`atomic.Pointer[T].Load`): the nullable `T?`, the same Go type for a `T` that is not a struct (a class argument is reported at the call, Q159)
                e.kind == "typeparam" -> ""
                else -> "!"
            }
        }
        "slice" -> {
            val e = t.elem!!
            when {
                isByte(e) -> "bytes"
                // `[][]byte` (`bytes.Join`): the list of byte lists, converted element by element
                e.kind == "slice" && isByte(e.elem!!) -> "bytes2"
                conv(e).isEmpty() -> ""
                // P-115: `[]Option[T]` / `[]Point`, structs by value: Kotlin holds a `List` of pointers (`[]*Option[T]`), converted element by element (`rt.DerefAll` / `rt.PtrAll`)
                conv(e) == "val" -> "vals"
                else -> "!"
            }
        }
        "map" -> if (conv(t.key!!).isEmpty() && conv(t.elem!!).isEmpty()) "" else "!"
        "chan" -> if (conv(t.elem!!).isEmpty() || (t.dir == "recv" && conv(t.elem) == "val")) "" else "!"
        "func" -> funcConv(t)
        "array" -> arrayToken(t)
        "typeparam" -> substitutions[t.name]?.let(::conv) ?: ""
        "interface", "struct" -> ""
        else -> "!"
    }

    /**
     * A Go function type: `""` when Kotlin's function type is the same Go type, `fn:<params>><result>` (P-65) when a Kotlin lambda needs a wrapper (`http.Client.CheckRedirect`,
     * `func(req *Request, via []*Request) error`): one token per parameter separated by `;`, then `>` and the token of the result. A parameter may be an `error`, a `[]byte` or a struct by value (`val`, P-110: `func(time.Time) Msg`), a result an `error`,
     * a `[]byte` or a struct by value; two or three results (P-47, a `Pair` / `Triple` in Kotlin) are separated by `;` as well (`fn:>;error`). The wrapper converts the Go values that Go passes to the Kotlin ones
     * and the results back. Anything else is `!`.
     */
    private fun funcConv(t: TypeRef): String {
        if (t.results.size > 3 || t.variadic) return "!"
        val ps = t.params.map { conv(it.type) }
        val rs = t.results.map { conv(it.type) }
        // two or three results are a `Pair` / `Triple` in Kotlin: the function value always needs the wrapper (P-47)
        if (t.results.size < 2 && ps.all { it.isEmpty() } && rs.all { it.isEmpty() }) return ""
        if (ps.any { it != "" && it != "error" && it != "bytes" && it != "val" } || rs.any { it != "" && it != "error" && it != "bytes" && it != "vals" && it != "val" }) return "!"
        return "fn:" + ps.joinToString(";") + ">" + rs.joinToString(";")
    }

    /** `iter.Seq[V]` and `iter.Seq2[K, V]` (P-80). */
    private fun isIterator(t: TypeRef): Boolean = t.pkg == "iter" && ((t.name == "Seq" && t.args.size == 1) || (t.name == "Seq2" && t.args.size == 2))

    private fun named(t: TypeRef): String {
        if (t.pkg.isEmpty()) return if (t.name == "error") "error" else ""
        // P-80: `Sequence<V>` is the Go `iter.Seq[V]` itself (no conversion) when the element needs none; `iter.Seq2[K, V]` is converted to and from `iter.Seq[*rt.Pair[K, V]]` (`seq2`)
        if (isIterator(t)) return when {
            // P-131 (Q418): an iterator of structs by value / of byte slices converts each element (`rt.SeqPtrs` / `rt.SeqInt8s`); a Seq2 with converted elements stays reported
            t.name == "Seq" && conv(t.args[0]) == "val" -> "seqvals"
            t.name == "Seq" && conv(t.args[0]) == "bytes" -> "seqbytes"
            t.args.any { conv(it).isNotEmpty() } -> "!"
            t.name == "Seq2" -> "seq2"
            else -> ""
        }
        // P-108: a generic struct by value (`Option[T]`) is held as a pointer like any struct (`val`); a generic interface (`Accessor[T]`) is the interface itself
        if (t.args.isNotEmpty()) return if (plainArguments(t)) index.type(t.pkg, t.name)?.let { d -> if (d.kind == "struct") "val" else if (d.kind == "interface") "" else null } ?: "!" else "!"
        // P-47: a type of a package that is not bound (it is not reached by the transitive binding either): `!?pkg.Name` names it in the diagnostic
        val decl = index.type(t.pkg, t.name) ?: return "!?${t.pkg}.${t.name}"
        return when (decl.kind) {
            "struct" -> "val"
            "alias" -> decl.underlying?.let(::conv) ?: "!"
            else -> ""
        }
    }

    private fun isGenericStruct(t: TypeRef): Boolean = t.args.isNotEmpty() && index.type(t.pkg, t.name)?.kind == "struct"

    /**
     * P-108: the type arguments of the instance [t] of a generic Go type are ones whose Kotlin type is the same Go type as the argument: a type parameter, a type without conversion
     * (`string`, a class that is a pointer to a struct, an interface, a named non-struct type). A struct by value (`Option[image.Point]`, Kotlin holds `*Point`) or an argument that is itself
     * converted is not.
     */
    private fun plainArguments(t: TypeRef): Boolean = t.args.all { a ->
        when (a.kind) {
            "typeparam" -> true
            // P-115: `Accessor[[]T]` (huh's `MultiSelect.Accessor`) is a `List<T>` in Kotlin, the same Go slice when the element needs no conversion
            "slice" -> conv(a).isEmpty()
            "basic" -> conv(a).isEmpty()
            "pointer" -> a.elem?.kind == "named" && a.elem.args.isEmpty() && a.elem.pkg.isNotEmpty() && conv(a).isEmpty()
            "named" -> a.args.isEmpty() && (a.pkg.isEmpty() || index.type(a.pkg, a.name)?.kind?.let { it != "struct" } == true) && conv(a).isEmpty()
            else -> false
        }
    }

    /** `Result<R>` for the `fResult` twin of a function that can fail. */
    fun resultOf(value: String): String = "${std("Result")}<$value>"

    fun unit(): String = std("Unit")
    fun goError(): String = std("GoError")
}
