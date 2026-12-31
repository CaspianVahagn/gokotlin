import go.unicode.toLower

/**
 * P-253: Go name -> Kotlin name and Go type -> Kotlin type of the native stub generator, ported from the JVM's `stubgen/NameMapper.kt` and
 * `TypeMapper.kt` (removed in P-260; docs/spec/06-go-interop.md#stub-mapping, ADR-0009). The stubs were byte-identical to the JVM generator's, and the JVM compiler reads them as
 * Kotlin source, so the character classes stay the JVM's: a `Char` of the JVM is a UTF-16 code unit, and a code point above U+FFFF is two surrogates, none of them a letter or a digit ([jvmLetter], ...).
 */

/** A method that exists for Go's own machinery (encoders call it), not for the program: a named type with only these is still an alias (P-14). */
fun isGoHook(name: String): Boolean = name.startsWith("Marshal") || name.startsWith("Unmarshal") || name == "GoString"

/** `Character.isLetter` of the UTF-16 units of [c]. */
fun jvmLetter(c: Char): Boolean = c.code < 0x10000 && c.isLetter()

fun jvmLetterOrDigit(c: Char): Boolean = c.code < 0x10000 && c.isLetterOrDigit()

fun jvmDigit(c: Char): Boolean = c.code < 0x10000 && c.isDigit()

fun jvmUpper(c: Char): Boolean = c.code < 0x10000 && c.isUpperCase()

fun jvmLower(c: Char): Boolean = c.code < 0x10000 && c.isLowerCase()

/** The UTF-16 units of [c]: 2 above U+FFFF. */
fun utf16Units(c: Char): Int = if (c.code >= 0x10000) 2 else 1

/** `String.lowercase()` of the JVM (`Locale.ROOT`): per code point, `İ` is `i̇` and a final capital sigma is `ς`. */
fun jvmLowercase(s: String): String {
    val cs = s.toCharArray()
    val sb = StringBuilder()
    for (k in cs.indices) {
        val c = cs[k]
        if (c.code == 0x130) {
            sb.append("i̇")
        } else if (c.code == 0x3A3 && k > 0 && isCased(cs[k - 1]) && (k + 1 >= cs.size || !isCased(cs[k + 1]))) {
            sb.append('ς')
        } else {
            sb.append(toLower(c))
        }
    }
    return sb.toString()
}

private fun isCased(c: Char): Boolean = jvmLetter(c) && (c.isUpperCase() || c.isLowerCase() || go.unicode.isTitle(c))

/** The Kotlin hard keywords (`NameMapper.KEYWORDS`). */
val STUB_KEYWORDS = listOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object", "package", "return",
    "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while",
)

private val BUILTIN_TYPES = listOf(
    "Int", "Long", "Short", "Byte", "UInt", "ULong", "UShort", "UByte", "Float", "Double", "Boolean", "Char", "String", "Any", "Unit", "Nothing",
    "Pair", "Triple", "List", "Map", "Set", "Result", "Array", "ByteArray", "Comparable", "GoError", "GoErrorValue",
)

/** The Go keywords (`GoNames.KEYWORDS`). */
private val GO_KEYWORDS = listOf(
    "break", "case", "chan", "const", "continue", "default", "defer", "else", "fallthrough", "for", "func", "go", "goto", "if", "import", "interface", "map", "package", "range",
    "return", "select", "struct", "switch", "type", "var",
)

/** A type parameter of a stub (P-26, Q404): a Go name that is a Kotlin type gets a trailing `_`. */
fun stubTypeParam(name: String): String = stubEscape(if (name in BUILTIN_TYPES) name + "_" else name)

/** A name as an identifier: a keyword or a name with a character Kotlin does not allow is written in backticks. */
fun stubEscape(name: String): String {
    var plain = name.isNotEmpty() && name !in STUB_KEYWORDS && name != "_"
    if (plain) {
        val first = name[0]
        if (!(jvmLetter(first) || first == '_')) plain = false
        for (c in name) if (!(jvmLetterOrDigit(c) || c == '_')) plain = false
    }
    return if (plain) name else "`" + name.replace("`", "_") + "`"
}

/**
 * `ServeHTTP` -> `serveHTTP`, `URL` -> `url`, `HTTPServer` -> `httpServer`: the leading run of capitals is lowered, except its last when a lower-case letter follows.
 * P-431 (EV-001): digits that follow the capitals belong to that word, so `RGBA8` -> `rgba8`, `HTTP2Server` -> `http2Server`, `X509KeyPair` -> `x509KeyPair`, `IPv4` -> `iPv4`.
 */
fun stubLowerCamel(name: String): String {
    if (name.isEmpty()) return name
    val cs = name.toCharArray()
    if (!jvmUpper(cs[0])) return name
    var run = 0
    while (run < cs.size && jvmUpper(cs[run])) run++
    var word = run
    while (word < cs.size && jvmDigit(cs[word])) word++
    val lower = when {
        word == cs.size -> cs.size
        run == 1 -> word
        jvmLower(cs[word]) -> word - 1
        else -> word
    }
    val head = StringBuilder()
    val tail = StringBuilder()
    for (k in cs.indices) if (k < lower) head.append(cs[k]) else tail.append(cs[k])
    return jvmLowercase(head.toString()) + tail.toString()
}

/** A parameter name: blank (`""`, `_`) names are `p<index>`; a keyword is escaped. */
fun stubParam(name: String, index: Int): String = if (name.isEmpty() || name == "_") "p$index" else stubEscape(name)

/** The Kotlin package of a Go import path: `net/http` -> `go.net.http`. */
fun stubKotlinPackage(importPath: String): String =
    "go." + importPath.split("/").joinToString(".") { seg -> seg.split(".").joinToString(".") { part -> stubEscape(stubSanitize(part)) } }

/**
 * P-303: the names of the Kotlin package of a Go import path as a source writes them, without backticks: `gopkg.in/yaml.v3` -> `go`, `gopkg`, `in`, `yaml`, `v3`. An import whose
 * names ([ScanName.names]) are these is the import of the package as a qualifier (`import go.gopkg.in.yaml.v3 as yaml`), not of a member.
 */
fun stubKotlinNames(importPath: String): List<String> {
    val out = arrayListOf("go")
    for (seg in importPath.split("/")) for (part in seg.split(".")) out.add(stubSanitize(part))
    return out
}

/** Characters that are not allowed in an identifier become `_` (each UTF-16 unit); a leading digit gets a `_` in front. */
fun stubSanitize(part: String): String {
    val sb = StringBuilder()
    for (c in part) {
        if (jvmLetterOrDigit(c) || c == '_') sb.append(c) else if (utf16Units(c) == 2) sb.append("__") else sb.append('_')
    }
    val s = sb.toString()
    return if (s.isEmpty() || jvmDigit(s[0])) "_$s" else s
}

/** `go.net.url.URL` (a type of another package), or the bare name inside its own package. */
fun stubQualified(pkg: String, name: String, from: String?): String = if (pkg == from) stubEscape(name) else stubKotlinPackage(pkg) + "." + stubEscape(name)

/** The package name Go guesses from an import path (`ImportRegistry.defaultName`): the last element, skipping a `/vN` suffix. */
fun goDefaultPackageName(path: String): String {
    val parts = path.split("/")
    var last = parts[parts.size - 1]
    if (parts.size > 1 && isMajorVersion(last)) last = parts[parts.size - 2]
    val sb = StringBuilder()
    for (c in last) {
        if (jvmLetterOrDigit(c) || c == '_') sb.append(c) else if (utf16Units(c) == 2) sb.append("__") else sb.append('_')
    }
    val cleaned = sb.toString()
    val ident = if (cleaned.isEmpty() || jvmDigit(cleaned[0])) "_$cleaned" else cleaned
    return if (ident in GO_KEYWORDS) "${ident}_" else ident
}

/** `v[0-9]+` */
private fun isMajorVersion(s: String): Boolean {
    if (s.length < 2 || s[0] != 'v') return false
    for (k in 1 until s.length) if (s[k] < '0' || s[k] > '9') return false
    return true
}

/** A Go type with no Kotlin form: the API that mentions it is omitted with this reason, never reported as an error. */
class Unmappable(val reason: String) : Exception(reason)

/** Where a Go type is written (`stubgen.Pos`): decides nullability and the collection kind. */
const val POS_PARAM = 0
const val POS_ELEMENT = 1
const val POS_RECEIVED = 2
const val POS_RESULT = 3
const val POS_FIELD = 4

/** What the generator knows of the packages it was given: a declaration by import path and name. */
class PackageIndex(packages: List<BindPackage>) {
    private val byPath = HashMap<String, BindPackage>()
    private val types = HashMap<String, BindType>()

    /** P-66: a type (`syscall.Signal`) to the bound interfaces it satisfies (`os.Signal`), sorted and distinct. */
    private val satisfied = HashMap<String, MutableList<String>>()

    /** P-540: the bound interfaces with methods, each under the first line of its method set ([interfacesWithin]); in the order of the packages. */
    private val byFirstMethod = HashMap<String, MutableList<Pair<String, BindType>>>()

    init {
        for (p in packages) {
            byPath[p.path] = p
            for (t in p.types) types[p.path + " " + t.name] = t
        }
        for (p in packages) for (t in p.types) for (impl in t.implementedBy) satisfied.getOrPut(impl) { ArrayList() }.add(p.path + "." + t.name)
        for (p in packages) for (t in p.types) {
            if (t.kind == "interface" && t.typeParams.isEmpty() && t.methodSet.isNotEmpty()) byFirstMethod.getOrPut(t.methodSet[0]) { ArrayList() }.add(Pair(p.path + "." + t.name, t))
        }
    }

    /**
     * P-540 (ADR-0066): the bound interfaces, whatever their package, whose method set is part of the method set of [t] (Go's rule, compared by the lines of `gokt-bind`), as
     * qualified names, sorted. [t] itself and the interfaces with the same method set are among them.
     */
    fun interfacesWithin(t: BindType): List<Pair<String, BindType>> {
        if (t.methodSet.isEmpty()) return emptyList()
        val own = t.methodSet.toSet()
        val out = ArrayList<Pair<String, BindType>>()
        for (line in t.methodSet) for (i in byFirstMethod[line].orEmpty()) if (i.second.methodSet.all { it in own }) out.add(i)
        return out.sortedWith { a, b -> a.first.compareTo(b.first) }
    }

    fun interfacesSatisfiedBy(qualified: String): List<String> =
        satisfied[qualified]?.distinct()?.sortedWith { a, b -> a.compareTo(b) } ?: emptyList()

    fun pkg(path: String): BindPackage? = byPath[path]

    fun type(pkg: String, name: String): BindType? = types[pkg + " " + name]

    fun type(qualified: String): BindType? {
        val dot = qualified.lastIndexOf(".")
        return if (dot < 0) null else type(qualified.substring(0, dot), qualified.substring(dot + 1))
    }
}

/** Go's rule of an exported identifier: its first letter is an upper-case letter (`token.IsExported`). */
fun isExportedName(name: String): Boolean = name.isNotEmpty() && go.unicode.isUpper(name.first())

/** The import path [path] is below an `internal` directory: Go code outside of its tree cannot import it. */
fun isInternalPackage(path: String): Boolean = "/$path/".contains("/internal/")

/** P-643: the name under which Go code outside of its package can write a type: `ImageBuf` of the package [pkg] (its clause name [pkgName]). */
class SpellableName(val pkg: String, val name: String, val pkgName: String)

/**
 * P-643: the exported aliases that [packages] (sorted) declare for types that Go code outside cannot write, because the package is internal or the name is not exported
 * (`type ImageBuf = image.ImageBuf` of `gg/internal/image`, `type Own = own`), under `<import path> <name>` of the type. The first alias by package and name counts. A generic type
 * has none: an alias may order its type parameters differently.
 */
fun spellableNames(packages: List<BindPackage>, types: TypeMapper): Map<String, SpellableName> {
    val out = HashMap<String, SpellableName>()
    for (p in packages) {
        if (isInternalPackage(p.path)) continue
        for (t in p.types.sortedWith { a, b -> a.name.compareTo(b.name) }) {
            if (t.kind != "alias" || t.typeParams.isNotEmpty()) continue
            val target = types.unaliased(t.underlying ?: continue)
            if (target.kind != "named" || target.pkg.isEmpty() || target.args.isNotEmpty()) continue
            if (isExportedName(target.name) && !isInternalPackage(target.pkg)) continue
            val key = target.pkg + " " + target.name
            if (out[key] == null) out[key] = SpellableName(p.path, t.name, p.name)
        }
    }
    return out
}

/** The named types that the stubs mention without a declaration: they become opaque classes. Sorted by package and name (JVM string order). */
class OpaqueTypes {
    private val found = HashMap<String, Int>()
    private val keys = ArrayList<Pair<String, String>>()
    private val names = HashMap<String, String>()

    fun add(pkg: String, name: String, typeArgs: Int, pkgName: String) {
        val k = pkg + " " + name
        val was = found[k]
        if (was == null) {
            keys.add(Pair(pkg, name))
            found[k] = typeArgs
        } else if (typeArgs > was) {
            found[k] = typeArgs
        }
        if (pkgName.isNotEmpty()) names[pkg] = pkgName
    }

    /** The package clause name of an unbound package that the bind data of a reference carried (empty: what the import path suggests). */
    fun packageName(pkg: String): String = names[pkg] ?: ""

    fun inPackage(pkg: String): List<Pair<String, Int>> =
        keys.filter { it.first == pkg }.sortedWith { a, b -> a.second.compareTo(b.second) }.map { Pair(it.second, found[it.first + " " + it.second]!!) }

    val packages: List<String> get() = keys.map { it.first }.distinct().sortedWith { a, b -> a.compareTo(b) }
}

/**
 * Go type -> Kotlin type text (the table of plan section S5.3, `stubgen.TypeMapper`). A type of another stub package is written with its package; a Kotlin standard type is
 * written bare unless the package declares a type of the same name, then fully qualified.
 */
class TypeMapper(private val index: PackageIndex, private val pkg: String, private val shadowed: Set<String>, private val opaque: OpaqueTypes) {
    /**
     * The type parameters in scope: a `typeparam` reference is one of them. P-441 (NG-008): one that is not has no declaration to refer to, so the stub's name of it would fail
     * the whole package in the frontend; the declaration that mentions it is left out instead. Null: not checked (a query outside of a declaration, `bind.nonNull`).
     */
    var typeParams: Set<String>? = emptySet()

    /** P-26: the type parameters that a Kotlin signature writes as their core type: a reference to one is the mapped core type. */
    var substitutions: Map<String, TypeRef> = emptyMap()

    fun std(name: String, qualifier: String = "kotlin"): String = if (name in shadowed) "$qualifier.$name" else name

    fun map(t: TypeRef, pos: Int): String {
        val k = t.kind
        if (k == "basic") return basic(t.name)
        if (k == "named") return named(t, pos)
        if (k == "typeparam") {
            val s = substitutions[t.name]
            if (s != null) return map(s, pos)
            val scope = typeParams
            if (scope != null && t.name !in scope) throw Unmappable("the type parameter ${t.name} is not one of the declaration")
            return stubTypeParam(t.name)
        }
        if (k == "pointer") return pointer(t, pos)
        if (k == "slice") return slice(t, pos)
        if (k == "array") {
            if (arrayToken(t) == "!") return "${std("Array")}<${map(t.elem!!, POS_ELEMENT)}>"
            if (isByte(t.elem!!)) return std("ByteArray")
            return "${std("List", "kotlin.collections")}<${map(t.elem, POS_ELEMENT)}>"
        }
        if (k == "map") {
            val kind = if (pos == POS_FIELD) "MutableMap" else "Map"
            return "${std(kind, "kotlin.collections")}<${map(t.key!!, POS_ELEMENT)}, ${map(t.elem!!, POS_ELEMENT)}>"
        }
        if (k == "chan") {
            val name = if (t.dir == "recv") (if (conv(t.elem!!) == "val") "RecvValChan" else "RecvChan") else if (t.dir == "send") "SendChan" else "Chan"
            return nullable("${std(name)}<${map(t.elem!!, POS_ELEMENT)}>", pos)
        }
        if (k == "func") return function(t, pos)
        if (k == "interface") {
            if (t.methods.isEmpty() && t.embeds.isEmpty() && t.unions.isEmpty()) return "${std("Any")}?"
            throw Unmappable("an interface type written in place")
        }
        if (k == "struct") {
            if (t.fields.isEmpty()) return std("Unit")
            throw Unmappable("an anonymous struct type")
        }
        throw Unmappable("type kind '${t.kind}'")
    }

    /** P-160 (ADR-0048): the non-null Kotlin type of the result [t] when the stub declares it non-null, or null when [t] has no `nil` that means "absent" there. */
    fun nonNullResult(t: TypeRef): String? {
        val eligible = if (t.kind == "pointer") {
            val e = t.elem?.let { unaliased(it) }
            // P-442: not `*time.Duration`: its non-null Kotlin type is the value, another Go type (as `*int`)
            e != null && ((e.kind == "named" && e.pkg.isNotEmpty() && !(index.type(e.pkg, e.name)?.let { isValueType(it) } ?: false)) || e.kind == "slice")
        } else if (t.kind == "named") {
            t.pkg.isNotEmpty() && !isIterator(t)
        } else {
            t.kind == "func" || t.kind == "chan"
        }
        if (!eligible) return null
        if (t.kind == "func") return function(t, POS_ELEMENT)
        val m = map(t, POS_RESULT)
        return if (m.endsWith("?")) m.removeSuffix("?") else null
    }

    /** P-236: the Kotlin type of the slice result [t] with non-null elements when they can be nil in Go (an interface element), else null. */
    fun nonNullElements(t: TypeRef): String? {
        if (t.kind != "slice") return null
        val e = t.elem ?: return null
        if (isByte(e)) return null
        if (!map(e, POS_ELEMENT).endsWith("?")) return null
        val element = nonNullResult(e) ?: return null
        return "${std("List", "kotlin.collections")}<$element>"
    }

    /** P-160: [t] is a defined func type of the package of the stub, or an alias of one, not generic. */
    fun isOwnFuncType(t: TypeRef): Boolean {
        if (t.kind != "named" || t.pkg != pkg || t.args.isNotEmpty()) return false
        val d = index.type(t.pkg, t.name) ?: return false
        return isFuncType(d)
    }

    private fun nullable(text: String, pos: Int): String = if (pos == POS_ELEMENT || pos == POS_RECEIVED || pos == POS_PARAM) text else "$text?"

    private fun nullablePointer(text: String, pos: Int): String = if (pos == POS_ELEMENT || pos == POS_RECEIVED) text else "$text?"

    private fun basic(name: String): String {
        if (name == "bool" || name == "untyped bool") return std("Boolean")
        if (name == "string" || name == "untyped string") return std("String")
        if (name == "int" || name == "int32" || name == "untyped int" || name == "untyped rune") return std("Int")
        if (name == "int8") return std("Byte")
        if (name == "int16") return std("Short")
        if (name == "int64") return std("Long")
        if (name == "uint" || name == "uint32") return std("UInt")
        if (name == "uint8" || name == "byte") return std("UByte")
        if (name == "uint16") return std("UShort")
        if (name == "uint64" || name == "uintptr") return std("ULong")
        if (name == "float32") return std("Float")
        if (name == "float64" || name == "untyped float") return std("Double")
        if (name == "rune") return std("Char")
        if (name == "complex64" || name == "complex128" || name == "untyped complex") throw Unmappable("complex numbers have no Kotlin type")
        if (name == "unsafe.Pointer") throw Unmappable("unsafe.Pointer has no Kotlin type")
        throw Unmappable("basic type '$name'")
    }

    private fun named(t: TypeRef, pos: Int): String {
        if (t.pkg.isEmpty()) {
            // P-868: Kotlin gives a Go function a GoError or a Go value that implements `error`; what Go gives, and what Kotlin code implements, stays a GoError
            if (t.name == "error") return "${std(if (pos == POS_PARAM) "GoErrorValue" else "GoError")}?"
            if (t.name == "any") return "${std("Any")}?"
            if (t.name == "comparable") return std("Any")
            throw Unmappable("predeclared type '${t.name}'")
        }
        if (isIterator(t)) {
            val args = t.args.map { map(it, POS_ELEMENT) }
            return "${std("Sequence", "kotlin.sequences")}<${if (args.size == 2) "${std("Pair")}<${args[0]}, ${args[1]}>" else args[0]}>"
        }
        val decl = index.type(t.pkg, t.name)
        if (decl == null) opaque.add(t.pkg, t.name, t.args.size, t.pkgName)
        val args = if (t.args.isEmpty()) "" else t.args.joinToString(", ", "<", ">") { map(it, POS_ELEMENT) }
        val text = stubQualified(t.pkg, t.name, pkg) + args
        val nilable = decl != null && pos != POS_RECEIVED && ((isNilable(decl) && !isEmptyInterface(decl)) || (isFuncType(decl) && pos != POS_ELEMENT))
        return if (nilable) "$text?" else text
    }

    /** A named empty interface, or an alias of one: `Any?` in Kotlin, which needs no `?` of its own (P-105). */
    private fun isEmptyInterface(decl: BindType): Boolean {
        if (decl.isEmptyInterface) return true
        if (decl.kind != "alias") return false
        val u = decl.underlying ?: return false
        if (u.kind != "named" || u.pkg.isEmpty()) return false
        val d = index.type(u.pkg, u.name) ?: return false
        return isEmptyInterface(d)
    }

    private fun isNilable(decl: BindType): Boolean {
        if (decl.kind == "interface") return true
        if (decl.kind != "alias") return false
        val u = decl.underlying ?: return false
        if (u.kind == "interface") return true
        if (u.kind != "named" || u.pkg.isEmpty()) return false
        val d = index.type(u.pkg, u.name) ?: return false
        return isNilable(d)
    }

    /** P-154: a defined Go func type or an alias of one, or of a func type. */
    private fun isFuncType(decl: BindType): Boolean {
        if (decl.kind == "named") return decl.underlying?.kind == "func"
        if (decl.kind != "alias") return false
        val u = decl.underlying ?: return false
        if (u.kind == "func") return true
        if (u.kind != "named" || u.pkg.isEmpty()) return false
        val d = index.type(u.pkg, u.name) ?: return false
        return isFuncType(d)
    }

    /**
     * P-643: the type that [t] is when it names an alias (`type ImageBuf = image.ImageBuf`), through every alias on the way and with the type arguments of a generic one; [t] itself
     * when it names no alias, or one that no bound package declares. Go has no cycle of aliases without a type of its own in between.
     */
    fun unaliased(t: TypeRef): TypeRef {
        var r = t
        while (r.kind == "named" && r.pkg.isNotEmpty()) {
            val d = index.type(r.pkg, r.name) ?: return r
            val target = d.underlying
            if (d.kind != "alias" || target == null || d.typeParams.size != r.args.size) return r
            if (r.args.isEmpty()) {
                r = target
            } else {
                val with = HashMap<String, TypeRef>()
                for (k in d.typeParams.indices) with[d.typeParams[k].name] = r.args[k]
                r = substituteTypeParams(target, with)
            }
        }
        return r
    }

    private fun pointer(t: TypeRef, pos: Int): String {
        val written = t.elem!!
        // P-643: a pointer to an alias is the pointer to its type, so what that type is decides
        val e = unaliased(written)
        if (e.kind == "basic") return map(e, POS_ELEMENT) + "?"
        if (e.kind == "slice") return nullablePointer("${std("MutableList", "kotlin.collections")}<${map(e.elem!!, POS_ELEMENT)}>", pos)
        if (e.kind == "named") {
            if (e.pkg.isEmpty()) throw Unmappable("pointer to the predeclared type '${e.name}'")
            val decl = index.type(e.pkg, e.name)
            if (decl != null && decl.kind == "interface") throw Unmappable("pointer to an interface")
            // P-442: `*time.Duration` is `Duration?` wherever it stands, as `*int` is `Int?`: Kotlin's `Duration` is the Go value, not a pointer
            if (decl != null && isValueType(decl)) return map(e, POS_ELEMENT) + "?"
            // P-643: under the name that the Go declaration has (`ImageBuf`), which is a `typealias` here; a generic type is written as itself
            val shown = if (written.args.isEmpty() && e.args.isEmpty()) written else e
            return nullablePointer(map(shown, POS_ELEMENT).removeSuffix("?"), pos)
        }
        if (e.kind == "typeparam") return nullablePointer(map(e, POS_ELEMENT), pos)
        throw Unmappable("pointer to a ${e.kind} type")
    }

    /**
     * P-442 (MQ-010, MQ-015): the stub of the named Go type [d] is a class whose Kotlin value is the Go value itself (`time.Duration`, `paho.UserProperties`), so its `T?` is Go's
     * `*T`. Not a func type (its `T?` is the func, nil is null), nor a map or slice type without methods, which may be a `typealias` of a Kotlin collection.
     */
    private fun isValueType(d: BindType): Boolean {
        val u = d.underlying ?: return false
        if (d.kind != "named" || d.typeParams.isNotEmpty()) return false
        if (u.kind == "map" || u.kind == "slice") return d.methods.any { !isGoHook(it.name) }
        return u.kind == "basic" || u.kind == "array" || u.kind == "chan"
    }

    private fun slice(t: TypeRef, pos: Int): String {
        if (isByte(t.elem!!)) return std("ByteArray")
        val kind = if (pos == POS_FIELD) "MutableList" else "List"
        return "${std(kind, "kotlin.collections")}<${map(t.elem, POS_ELEMENT)}>"
    }

    /** P-47: `bytes[N]` for `[N]byte`, `arr[N]` for an array of a primitive type that Kotlin has as it is, else `!`. */
    private fun arrayToken(t: TypeRef): String {
        val e = t.elem!!
        val n = t.len ?: return "!"
        if (isByte(e)) return "bytes[$n]"
        if (e.kind == "basic" && conv(e).isEmpty()) return "arr[$n]"
        return "!"
    }

    fun isByte(t: TypeRef): Boolean = t.kind == "basic" && (t.name == "uint8" || t.name == "byte")

    /** `func(A, B) R` is `(A, B) -> R`; a Go result list of 2 or 3 is a `Pair` / `Triple`. */
    private fun function(t: TypeRef, pos: Int): String {
        val params = t.params.joinToString(", ") { map(it.type, POS_RECEIVED) }
        val ret = tuple(t.results.map { map(it.type, POS_RESULT) })
        val text = "($params) -> $ret"
        return if (pos == POS_PARAM || pos == POS_ELEMENT || pos == POS_RECEIVED) text else "($text)?"
    }

    /** The Kotlin return type for [values]: `Unit`, the type, a `Pair` or a `Triple`. */
    fun tuple(values: List<String>): String {
        if (values.size == 0) return std("Unit")
        if (values.size == 1) return values[0]
        if (values.size == 2) return "${std("Pair")}<${values.joinToString(", ")}>"
        if (values.size == 3) return "${std("Triple")}<${values.joinToString(", ")}>"
        throw Unmappable("${values.size} results (Kotlin has Pair and Triple)")
    }

    /** How the Kotlin form of the Go type [t] differs from the Go type (S5-07, the `params` / `returns` of `@GoName`); see `TypeMapper.conv`. */
    fun conv(t: TypeRef): String {
        val k = t.kind
        if (k == "basic") {
            val n = t.name
            if (n == "int32" || n == "uint32" || n == "uintptr") return n
            if (n in PLAIN_BASICS) return ""
            return "!"
        }
        if (k == "named") return namedConv(t)
        if (k == "pointer") {
            val e = unaliased(t.elem!!)
            if (e.kind == "named" && e.pkg.isNotEmpty() && e.args.isEmpty()) {
                val d = index.type(e.pkg, e.name)
                return if (d == null || d.kind == "struct" || isValueType(d)) "" else "!"
            }
            if (e.kind == "named" && e.pkg.isNotEmpty() && isGenericStruct(e) && plainArguments(e)) return ""
            if (e.kind == "basic") {
                val c = conv(e)
                // P-442 (MQ-014): `*uint32` is `UInt?`, which Kotlin holds as `*uint`: a pointer to a converted copy where a value moves (a field, a result), reported as a parameter
                return if (c.isEmpty()) "" else if (c == "!") "!" else "ptr:$c"
            }
            if (e.kind == "slice") return if (conv(e).isEmpty()) "" else "!"
            if (e.kind == "typeparam") return ""
            return "!"
        }
        if (k == "slice") {
            val e = t.elem!!
            if (isByte(e)) return "bytes"
            if (e.kind == "slice" && isByte(e.elem!!)) return "bytes2"
            val c = conv(e)
            if (c.isEmpty()) return ""
            if (c == "val") return "vals"
            // P-429 (EV-009): a slice of the integers that Kotlin holds wider (`[]uint32` is `List<UInt>`, Go's `[]uint`) is copied element by element
            if (c == "int32" || c == "uint32" || c == "uintptr") return "nums:$c"
            // P-443: functions that need the wrapper (`[]func(Event) (bool, error)`) and errors, one by one
            if (c.startsWith("fn:")) return "fns:" + c.removePrefix("fn:")
            if (c == "error") return "errors"
            return "!"
        }
        if (k == "map") {
            if (!conv(t.key!!).isEmpty()) return "!"
            val c = conv(t.elem!!)
            // P-429 (EV-008): `map[string]Stat` (structs by value) is the `Map<String, Stat>` of pointers
            return if (c.isEmpty()) "" else if (c == "val") "mapvals" else "!"
        }
        if (k == "chan") return if (conv(t.elem!!).isEmpty() || (t.dir == "recv" && conv(t.elem) == "val")) "" else "!"
        if (k == "func") return funcConv(t)
        if (k == "array") return arrayToken(t)
        if (k == "typeparam") {
            val s = substitutions[t.name]
            return if (s != null) conv(s) else ""
        }
        if (k == "interface" || k == "struct") return ""
        return "!"
    }

    /** A Go function type: `""` when Kotlin's function type is the same Go type, `fn:<params>><result>` (P-65) when a lambda needs a wrapper, else `!`. */
    private fun funcConv(t: TypeRef): String {
        if (t.results.size > 3 || t.variadic) return "!"
        val ps = t.params.map { conv(it.type) }
        val rs = t.results.map { conv(it.type) }
        if (t.results.size < 2 && ps.all { it.isEmpty() } && rs.all { it.isEmpty() }) return ""
        if (ps.any { it != "" && it != "error" && it != "bytes" && it != "val" } || rs.any { it != "" && it != "error" && it != "bytes" && it != "vals" && it != "val" }) return "!"
        return "fn:" + ps.joinToString(";") + ">" + rs.joinToString(";")
    }

    /**
     * P-287: the `fn:` conversion of the defined Go func type [decl] that the stub writes as a `typealias` of its Kotlin function type although a lambda needs the wrapper of P-65
     * (an `error` parameter or result: `fs.WalkDirFunc` is `(String, DirEntry, GoError?) -> GoError?`): not generic, not variadic, no methods but Go-side hooks, at most one
     * result, and `error` the only conversion. P-314: also the results `(T, error)` with a `T` without a conversion (`jwt.Keyfunc`, `func(*Token) (any, error)`): the token's
     * result part is `;thrown` (`fn:>;thrown`), Kotlin's function type is `(Token?) -> Any?` ([thrownFunction]) and the `error` is the exception it throws. Null for any other
     * type, also for a func type that needs no conversion (the plain alias of P-14); a func type with three results, an `error` among several results that is not the last,
     * a converted `T`, or a `[]byte` / struct-by-value parameter stays a class that can be called.
     */
    fun funcAliasConv(decl: BindType): String? {
        val u = decl.underlying ?: return null
        if (decl.kind != "named" || u.kind != "func" || decl.typeParams.isNotEmpty() || u.variadic || u.results.size > 2 || !decl.methods.all { isGoHook(it.name) }) return null
        // P-304 (GK-112): a signature that names an unexported Go type (`type Opt func(*clientConfig) error`) stays the class of v0.7.1: no lambda can be written for it outside its
        // package (the wrapper would name `*clientConfig`), and a value that Go made goes back to Go as it is, an opaque value
        if (namesUnexported(u)) return null
        val c = funcConv(u)
        if (!c.startsWith("fn:")) return null
        val params = c.removePrefix("fn:").substringBefore(">").split(";")
        val results = c.substringAfter(">").split(";")
        if (!params.all { it == "" || it == "error" }) return null
        if (results.size == 1) return if (results[0] == "" || results[0] == "error") c else null
        // P-314: `(T, error)` (`jwt.Keyfunc`): a value without a conversion and the `error` last; Kotlin's function returns the `T` and throws for the error (the token `thrown`)
        if (results[0] == "" && results[1] == "error") return c.substringBefore(">") + ">;thrown"
        return null
    }

    /**
     * P-314: the Kotlin function type of the alias of the named Go func type [decl] whose results are `(T, error)` ([funcAliasConv] ends with `;thrown`): `(Token?) -> Any?` for
     * `func(*Token) (any, error)`, the `error` is what the function throws, not a value of a `Pair`. Null for any other type (its alias is [map] of the underlying type).
     */
    fun thrownFunction(decl: BindType): String? {
        if (funcAliasConv(decl)?.endsWith(";thrown") != true) return null
        val u = decl.underlying!!
        val params = u.params.joinToString(", ") { map(it.type, POS_RECEIVED) }
        return "($params) -> ${map(u.results[0].type, POS_RESULT)}"
    }

    /**
     * P-304: [t] names a Go type that is not exported (`*clientConfig`), anywhere in it: an element, a key, a type argument, a parameter or result of a func type, a field or a method
     * (or its name) of a struct or interface literal. Go code outside the type's package cannot write such a type.
     */
    fun namesUnexported(t: TypeRef): Boolean {
        if (t.kind == "named" && t.pkg.isNotEmpty() && !isExportedName(t.name)) return true
        if (t.kind == "struct" && t.fields.any { (!it.embedded && !isExportedName(it.name)) || namesUnexported(it.type) }) return true
        if (t.kind == "interface" && t.methods.any { m -> !isExportedName(m.name) || m.params.any { namesUnexported(it.type) } || m.results.any { namesUnexported(it.type) } }) return true
        if (t.elem != null && namesUnexported(t.elem)) return true
        if (t.key != null && namesUnexported(t.key)) return true
        return t.args.any { namesUnexported(it) } || t.params.any { namesUnexported(it.type) } || t.results.any { namesUnexported(it.type) } || t.embeds.any { namesUnexported(it) }
    }

    /** `iter.Seq[V]` and `iter.Seq2[K, V]` (P-80). */
    fun isIterator(t: TypeRef): Boolean = t.pkg == "iter" && ((t.name == "Seq" && t.args.size == 1) || (t.name == "Seq2" && t.args.size == 2))

    private fun namedConv(t: TypeRef): String {
        if (t.pkg.isEmpty()) return if (t.name == "error") "error" else ""
        if (isIterator(t)) {
            if (t.name == "Seq" && conv(t.args[0]) == "val") return "seqvals"
            if (t.name == "Seq" && conv(t.args[0]) == "bytes") return "seqbytes"
            if (t.args.any { conv(it).isNotEmpty() }) return "!"
            if (t.name == "Seq2") return "seq2"
            return ""
        }
        if (t.args.isNotEmpty()) {
            val d = index.type(t.pkg, t.name) ?: return "!"
            // P-429 (EV-002): an instance of a generic alias (`state.Signal[int]`, `type Signal[T any] = signals.Signal[T]`) converts as its target with the same type arguments
            if (d.kind == "alias") {
                val u = d.underlying ?: return "!"
                if (d.typeParams.size != t.args.size) return "!"
                val with = HashMap<String, TypeRef>()
                for (k in d.typeParams.indices) with[d.typeParams[k].name] = t.args[k]
                return conv(substituteTypeParams(u, with))
            }
            if (!plainArguments(t)) return "!"
            if (d.kind == "struct") return "val"
            if (d.kind == "interface") return ""
            return "!"
        }
        val decl = index.type(t.pkg, t.name) ?: return "!?${t.pkg}.${t.name}"
        if (decl.kind == "struct") return "val"
        // P-287: a defined func type that the stub writes as the alias of its Kotlin function type although a lambda needs a wrapper (`fs.WalkDirFunc`)
        val aliased = funcAliasConv(decl)
        if (aliased != null) return aliased
        if (decl.kind == "alias") {
            val u = decl.underlying ?: return "!"
            return conv(u)
        }
        return ""
    }

    private fun isGenericStruct(t: TypeRef): Boolean = t.args.isNotEmpty() && index.type(t.pkg, t.name)?.kind == "struct"

    /** P-108: the type arguments of the instance [t] of a generic Go type are ones whose Kotlin type is the same Go type as the argument. */
    private fun plainArguments(t: TypeRef): Boolean {
        for (a in t.args) {
            val ok = if (a.kind == "typeparam") {
                true
            } else if (a.kind == "slice" || a.kind == "basic") {
                conv(a).isEmpty()
            } else if (a.kind == "pointer") {
                val e = a.elem?.let { unaliased(it) }
                e != null && e.kind == "named" && e.args.isEmpty() && e.pkg.isNotEmpty() && conv(a).isEmpty()
            } else if (a.kind == "named") {
                a.args.isEmpty() && (a.pkg.isEmpty() || (index.type(a.pkg, a.name)?.kind?.let { it != "struct" } ?: false)) && conv(a).isEmpty()
            } else {
                false
            }
            if (!ok) return false
        }
        return true
    }

    /** `Result<R>` for the `fResult` twin of a function that can fail. */
    fun resultOf(value: String): String = "${std("Result")}<$value>"

    fun unit(): String = std("Unit")

    fun goError(): String = std("GoError")
}

private val PLAIN_BASICS = listOf(
    "int", "int8", "int16", "int64", "uint", "uint8", "byte", "uint16", "uint64", "float32", "float64", "rune", "bool", "string", "untyped int", "untyped rune", "untyped float",
    "untyped string", "untyped bool",
)

/** P-429: [t] with each reference to a type parameter of [with] replaced by its argument (the target of a generic alias at one instance). */
fun substituteTypeParams(t: TypeRef, with: Map<String, TypeRef>): TypeRef {
    if (t.kind == "typeparam") return with[t.name] ?: t
    fun sub(x: TypeRef?): TypeRef? = if (x == null) null else substituteTypeParams(x, with)
    fun subs(ps: List<BindParam>): List<BindParam> = ps.map { BindParam(it.name, substituteTypeParams(it.type, with)) }
    return TypeRef(
        t.kind, t.name, t.pkg, t.pkgName, t.args.map { substituteTypeParams(it, with) }, sub(t.elem), sub(t.key), t.len, t.dir, t.variadic, subs(t.params), subs(t.results),
        t.fields.map { BindField(it.name, substituteTypeParams(it.type, with), it.embedded, it.tag) }, t.methods, t.embeds.map { substituteTypeParams(it, with) }, t.unions, t.sealed,
    )
}
