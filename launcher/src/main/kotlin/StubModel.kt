/**
 * P-253: the `gokt-bind` JSON schema v1 (docs/spec/06-go-interop.md#bind-json-schema-v1, `bind/internal/model/model.go`) read for the stub generator of the native `gokt`,
 * ported from the JVM's `stubgen/BindModel.kt` (removed in P-260). Members keep the order of the file, which `gokt-bind` sorts.
 */

/** A stub could not be generated (malformed bind JSON); an API that merely cannot be translated is omitted with a comment instead. */
class StubGenException(message: String) : Exception(message)

const val BIND_SCHEMA_VERSION = 1

class BindPackage(
    val path: String,
    val name: String,
    val module: String,
    val moduleVersion: String,
    val types: List<BindType>,
    val funcs: List<BindFunc>,
    val values: List<BindValue>,
    /** P-660: the types of an internal package, or without an exported name, that this package exports an alias of (`model.HiddenPackage`). */
    val hidden: List<HiddenTypes> = emptyList(),
)

/** The types of the package [path] (its clause name [name]) that only an exported alias of a bound package can name in Go (P-660). */
class HiddenTypes(val path: String, val name: String, val types: List<BindType>)

class BindType(
    val name: String,
    /** struct|interface|named|alias */
    val kind: String,
    val underlying: TypeRef?,
    val doc: String,
    val typeParams: List<BindTypeParam>,
    val fields: List<BindField>,
    val methods: List<BindMethod>,
    val implements: List<BindImplements>,
    /** Interfaces only (P-66): the named non-struct types of the imported packages that satisfy this interface, as `<import path>.<Name>`. */
    val implementedBy: List<String>,
    /** P-540: the method set of the Kotlin value in Go, one line per method whose text is the method's identity (`Read([]uint8)(int,error)`), sorted (`model.Type.MethodSet`). */
    val methodSet: List<String> = emptyList(),
) {
    /** P-660: a type of [BindPackage.hidden]: the generated Go writes the exported alias of it ([spellableNames]). Set per generation, as [BindFunc.listed]. */
    var hidden = false

    /** A named interface with no methods, embeds or type-set terms and no type parameters (`type Event any`, P-105): it is `Any?` in Kotlin. */
    val isEmptyInterface: Boolean
        get() {
            if (kind != "interface" || typeParams.isNotEmpty() || methods.isNotEmpty()) return false
            val u = underlying ?: return true
            return u.embeds.isEmpty() && u.unions.isEmpty() && u.methods.isEmpty()
        }
}

/**
 * [listed]: named by `bind.nonNull` (P-160, [resolveNonNull]); set per generation, the packages are parsed for each. [trusted] (functions, variables, methods of a type that
 * is no interface): listed by the built-in list (`NON_NULL_DEFAULTS`), whose Go documentation guarantees the value, so the stub declares it non-null without the check at
 * the call (P-320, ADR-0048 amendment). A field and an interface method of the list keep the check (a struct built in Kotlin, a Kotlin implementation may hold nil).
 */
class BindField(val name: String, val type: TypeRef, val embedded: Boolean, val tag: String) {
    var listed = false
}

/** [typeParams]: the type parameters of the method itself (Go 1.27, P-441), not those of its receiver. */
class BindMethod(
    val name: String, val pointerRecv: Boolean, val variadic: Boolean, val doc: String, val params: List<BindParam>, val results: List<BindParam>,
    val typeParams: List<BindTypeParam>,
) {
    var listed = false
    var trusted = false

    /** P-297: the indices of the `[]byte` parameters of an interface method that accept nil (`NIL_PARAM_DEFAULTS`). */
    var nilParams: Set<Int> = emptySet()
}

class BindFunc(val name: String, val variadic: Boolean, val doc: String, val typeParams: List<BindTypeParam>, val params: List<BindParam>, val results: List<BindParam>) {
    var listed = false
    var trusted = false
}

class BindParam(val name: String, val type: TypeRef)

class BindTypeParam(val name: String, val constraint: TypeRef)

class BindImplements(val iface: String, val viaPointer: Boolean)

class BindValue(val name: String, val kind: String, val type: TypeRef, val constValue: String, val doc: String) {
    var listed = false
    var trusted = false
}

class Term(val tilde: Boolean, val type: TypeRef)

/** A Go type reference: `kind` is basic|named|pointer|slice|array|map|chan|func|interface|struct|typeparam; the other members depend on it. */
class TypeRef(
    val kind: String,
    val name: String,
    val pkg: String,
    /** The package clause name of [pkg] when it differs from what the import path suggests (P-103); empty otherwise. */
    val pkgName: String,
    val args: List<TypeRef>,
    val elem: TypeRef?,
    val key: TypeRef?,
    val len: Long?,
    val dir: String,
    val variadic: Boolean,
    val params: List<BindParam>,
    val results: List<BindParam>,
    val fields: List<BindField>,
    val methods: List<BindMethod>,
    val embeds: List<TypeRef>,
    val unions: List<List<Term>>,
    val sealed: Boolean,
) {
    val isError: Boolean get() = kind == "named" && name == "error" && pkg.isEmpty()
}

/** The bind JSON [text] of one package. */
fun parseBindPackage(text: String): BindPackage {
    val v = try {
        parseJson(text)
    } catch (e: JsonException) {
        throw StubGenException("bind JSON: ${e.message}")
    }
    val m = bindObject(v, "package")
    val version = (m.get("schemaVersion") as? JsonNumber)?.text?.toIntOrNull()
    if (version != BIND_SCHEMA_VERSION) throw StubGenException("bind JSON schema version $version is not supported (this generator reads $BIND_SCHEMA_VERSION)")
    return BindPackage(
        bindStr(m, "path"), bindStr(m, "name"), bindStr(m, "module"), bindStr(m, "moduleVersion"),
        bindList(m, "types").map { bindTypeOf(it) }, bindList(m, "funcs").map { bindFuncOf(it) }, bindList(m, "values").map { bindValueOf(it) },
        bindList(m, "hidden").map { h -> HiddenTypes(bindStr(h, "path"), bindStr(h, "name"), bindList(h, "types").map { bindTypeOf(it) }) },
    )
}

private fun bindObject(v: JsonValue?, what: String): JsonObject {
    if (v is JsonObject) return v
    throw StubGenException("bind JSON: $what is not an object")
}

private fun bindList(m: JsonObject, key: String): List<JsonObject> {
    val v = m.get(key)
    if (v !is JsonArray) return emptyList()
    return v.items.map { bindObject(it, key) }
}

private fun bindStr(m: JsonObject, key: String): String {
    val v = m.get(key)
    return if (v is JsonText) v.text else ""
}

private fun bindBool(m: JsonObject, key: String): Boolean {
    val v = m.get(key)
    return v is JsonBool && v.value
}

private fun bindTypeOf(m: JsonObject): BindType {
    val u = m.get("underlying")
    val implementedBy = m.get("implementedBy")
    val methodSet = m.get("methodSet")
    return BindType(
        bindStr(m, "name"), bindStr(m, "kind"), if (u is JsonObject) typeRefOf(u) else null, bindStr(m, "doc"),
        bindList(m, "typeParams").map { bindTypeParamOf(it) }, bindList(m, "fields").map { bindFieldOf(it) }, bindList(m, "methods").map { bindMethodOf(it) },
        bindList(m, "implements").map { BindImplements(bindStr(it, "iface"), bindBool(it, "viaPointer")) },
        if (implementedBy is JsonArray) implementedBy.items.map { jsonItemText(it) } else emptyList(),
        if (methodSet is JsonArray) methodSet.items.map { jsonItemText(it) } else emptyList(),
    )
}

/** `toString()` of an element the JVM reader made: a string itself, a number its text. */
private fun jsonItemText(v: JsonValue): String {
    if (v is JsonText) return v.text
    if (v is JsonNumber) return v.text
    if (v is JsonBool) return v.value.toString()
    return "null"
}

private fun bindFieldOf(m: JsonObject): BindField = BindField(bindStr(m, "name"), typeRefOf(bindObject(m.get("type"), "field type")), bindBool(m, "embedded"), bindStr(m, "tag"))

private fun bindParamOf(m: JsonObject): BindParam = BindParam(bindStr(m, "name"), typeRefOf(bindObject(m.get("type"), "param type")))

private fun bindTypeParamOf(m: JsonObject): BindTypeParam = BindTypeParam(bindStr(m, "name"), typeRefOf(bindObject(m.get("constraint"), "constraint")))

private fun bindMethodOf(m: JsonObject): BindMethod = BindMethod(
    bindStr(m, "name"), bindBool(m, "pointerRecv"), bindBool(m, "variadic"), bindStr(m, "doc"), bindList(m, "params").map { bindParamOf(it) }, bindList(m, "results").map { bindParamOf(it) },
    bindList(m, "typeParams").map { bindTypeParamOf(it) },
)

private fun bindFuncOf(m: JsonObject): BindFunc = BindFunc(
    bindStr(m, "name"), bindBool(m, "variadic"), bindStr(m, "doc"), bindList(m, "typeParams").map { bindTypeParamOf(it) }, bindList(m, "params").map { bindParamOf(it) },
    bindList(m, "results").map { bindParamOf(it) },
)

private fun bindValueOf(m: JsonObject): BindValue =
    BindValue(bindStr(m, "name"), bindStr(m, "kind"), typeRefOf(bindObject(m.get("type"), "value type")), bindStr(m, "constValue"), bindStr(m, "doc"))

private fun typeRefOf(m: JsonObject): TypeRef {
    val elem = m.get("elem")
    val key = m.get("key")
    val len = m.get("len")
    val unions = ArrayList<List<Term>>()
    val u = m.get("unions")
    if (u is JsonArray) {
        for (group in u.items) {
            if (group !is JsonArray) throw StubGenException("bind JSON: a union is not a list")
            unions.add(group.items.map { t -> val tm = bindObject(t, "term"); Term(bindBool(tm, "tilde"), typeRefOf(bindObject(tm.get("type"), "term type"))) })
        }
    }
    return TypeRef(
        bindStr(m, "kind"), bindStr(m, "name"), bindStr(m, "pkg"), bindStr(m, "pkgName"),
        bindList(m, "args").map { typeRefOf(it) },
        if (elem is JsonObject) typeRefOf(elem) else null, if (key is JsonObject) typeRefOf(key) else null,
        if (len is JsonNumber) len.text.toLongOrNull() else null, bindStr(m, "dir"), bindBool(m, "variadic"),
        bindList(m, "params").map { bindParamOf(it) }, bindList(m, "results").map { bindParamOf(it) },
        bindList(m, "fields").map { bindFieldOf(it) }, bindList(m, "methods").map { bindMethodOf(it) },
        bindList(m, "embeds").map { typeRefOf(it) }, unions, bindBool(m, "sealed"),
    )
}

/**
 * The import paths of the Go packages that the exported API of [p] names in a type, other than the package itself and the predeclared ones; sorted (`referencedPackages`,
 * P-19, Q156): it depends on the API alone, so the binding cache stays stable.
 */
fun referencedPackagesOf(p: BindPackage): List<String> {
    val found = ArrayList<String>()
    for (t in p.types + p.hidden.flatMap { it.types }) {
        referencedIn(t.underlying, p.path, found)
        for (tp in t.typeParams) referencedIn(tp.constraint, p.path, found)
        for (f in t.fields) referencedIn(f.type, p.path, found)
        for (m in t.methods) {
            for (x in m.params) referencedIn(x.type, p.path, found)
            for (x in m.results) referencedIn(x.type, p.path, found)
        }
    }
    for (f in p.funcs) {
        for (tp in f.typeParams) referencedIn(tp.constraint, p.path, found)
        for (x in f.params) referencedIn(x.type, p.path, found)
        for (x in f.results) referencedIn(x.type, p.path, found)
    }
    for (v in p.values) referencedIn(v.type, p.path, found)
    return found.distinct().sorted()
}

private fun referencedIn(t: TypeRef?, self: String, found: MutableList<String>) {
    if (t == null) return
    if (t.kind == "named" && t.pkg.isNotEmpty() && t.pkg != self) found.add(t.pkg)
    for (a in t.args) referencedIn(a, self, found)
    referencedIn(t.elem, self, found)
    referencedIn(t.key, self, found)
    for (x in t.params) referencedIn(x.type, self, found)
    for (x in t.results) referencedIn(x.type, self, found)
    for (f in t.fields) referencedIn(f.type, self, found)
    for (m in t.methods) {
        for (x in m.params) referencedIn(x.type, self, found)
        for (x in m.results) referencedIn(x.type, self, found)
    }
    for (e in t.embeds) referencedIn(e, self, found)
    for (u in t.unions) for (term in u) referencedIn(term.type, self, found)
}
