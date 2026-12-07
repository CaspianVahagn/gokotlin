package gokotlin.driver.stubgen

/**
 * The `gokt-bind` JSON schema v1 (docs/spec/06-go-interop.md#bind-json-schema-v1, `bind/internal/model/model.go`) read into Kotlin. Members keep the order
 * of the file, which `gokt-bind` sorts.
 */
class BindPackage(
    val path: String,
    val name: String,
    val module: String,
    val moduleVersion: String,
    val types: List<BindType>,
    val funcs: List<BindFunc>,
    val values: List<BindValue>,
) {
    companion object {
        const val SCHEMA_VERSION = 1

        fun parse(text: String): BindPackage = from(Json.parse(text).asMap("package"))

        @Suppress("UNCHECKED_CAST")
        private fun Any?.asMap(what: String): Map<String, Any?> = this as? Map<String, Any?> ?: throw StubGenException("bind JSON: $what is not an object")

        @Suppress("UNCHECKED_CAST")
        private fun Map<String, Any?>.list(key: String): List<Map<String, Any?>> = (this[key] as? List<Any?>).orEmpty().map { it.asMap(key) }

        private fun Map<String, Any?>.str(key: String): String = this[key] as? String ?: ""
        private fun Map<String, Any?>.bool(key: String): Boolean = this[key] == true

        private fun from(m: Map<String, Any?>): BindPackage {
            val version = (m["schemaVersion"] as? Long)?.toInt()
            if (version != SCHEMA_VERSION) throw StubGenException("bind JSON schema version $version is not supported (this generator reads $SCHEMA_VERSION)")
            return BindPackage(
                m.str("path"), m.str("name"), m.str("module"), m.str("moduleVersion"),
                m.list("types").map(::type), m.list("funcs").map(::func), m.list("values").map(::value),
            )
        }

        private fun type(m: Map<String, Any?>) = BindType(
            m.str("name"), m.str("kind"), (m["underlying"] as? Map<*, *>)?.let { ref(it.asMap("underlying")) }, m.str("doc"),
            m.list("typeParams").map(::typeParam), m.list("fields").map(::field), m.list("methods").map(::method),
            m.list("implements").map { BindImplements(it.str("iface"), it.bool("viaPointer")) },
            (m["implementedBy"] as? List<*>).orEmpty().map { it.toString() },
        )

        private fun field(m: Map<String, Any?>) = BindField(m.str("name"), ref(m["type"].asMap("field type")), m.bool("embedded"), m.str("tag"))
        private fun param(m: Map<String, Any?>) = BindParam(m.str("name"), ref(m["type"].asMap("param type")))
        private fun typeParam(m: Map<String, Any?>) = BindTypeParam(m.str("name"), ref(m["constraint"].asMap("constraint")))

        private fun method(m: Map<String, Any?>) = BindMethod(
            m.str("name"), m.bool("pointerRecv"), m.bool("variadic"), m.str("doc"), m.list("params").map(::param), m.list("results").map(::param),
        )

        private fun func(m: Map<String, Any?>) = BindFunc(
            m.str("name"), m.bool("variadic"), m.str("doc"), m.list("typeParams").map(::typeParam), m.list("params").map(::param), m.list("results").map(::param),
        )

        private fun value(m: Map<String, Any?>) = BindValue(m.str("name"), m.str("kind"), ref(m["type"].asMap("value type")), m.str("constValue"), m.str("doc"))

        @Suppress("UNCHECKED_CAST")
        private fun ref(m: Map<String, Any?>): TypeRef = TypeRef(
            kind = m.str("kind"), name = m.str("name"), pkg = m.str("pkg"), pkgName = m.str("pkgName"),
            args = m.list("args").map(::ref),
            elem = (m["elem"] as? Map<String, Any?>)?.let(::ref), key = (m["key"] as? Map<String, Any?>)?.let(::ref),
            len = m["len"] as? Long, dir = m.str("dir"), variadic = m.bool("variadic"),
            params = m.list("params").map(::param), results = m.list("results").map(::param),
            fields = m.list("fields").map(::field), methods = m.list("methods").map(::method),
            embeds = m.list("embeds").map(::ref),
            unions = (m["unions"] as? List<Any?>).orEmpty().map { u -> (u as List<Any?>).map { t -> val tm = t.asMap("term"); Term(tm.bool("tilde"), ref(tm["type"].asMap("term type"))) } },
            sealed = m.bool("sealed"),
        )
    }
}

/**
 * The import paths of the Go packages that the exported API of [this] names in a type (a parameter, a result, a field, an embedded type, a constraint, the type
 * arguments of those), other than the package itself and the predeclared ones; sorted. The rule of the transitive binding (P-19, Q156): it depends on the API of
 * the package alone, never on which members a program uses, so the binding cache stays stable.
 */
fun BindPackage.referencedPackages(): List<String> {
    val found = java.util.TreeSet<String>()
    fun ref(t: TypeRef?) {
        if (t == null) return
        if (t.kind == "named" && t.pkg.isNotEmpty() && t.pkg != path) found += t.pkg
        t.args.forEach(::ref); ref(t.elem); ref(t.key)
        t.params.forEach { ref(it.type) }; t.results.forEach { ref(it.type) }
        t.fields.forEach { ref(it.type) }
        t.methods.forEach { m -> m.params.forEach { ref(it.type) }; m.results.forEach { ref(it.type) } }
        t.embeds.forEach(::ref)
        t.unions.forEach { u -> u.forEach { ref(it.type) } }
    }
    for (t in types) {
        ref(t.underlying)
        t.typeParams.forEach { ref(it.constraint) }
        t.fields.forEach { ref(it.type) }
        t.methods.forEach { m -> m.params.forEach { ref(it.type) }; m.results.forEach { ref(it.type) } }
    }
    for (f in funcs) {
        f.typeParams.forEach { ref(it.constraint) }
        f.params.forEach { ref(it.type) }; f.results.forEach { ref(it.type) }
    }
    values.forEach { ref(it.type) }
    return found.toList()
}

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
    /** Interfaces only (P-66): the named non-struct types of the imported packages that satisfy this interface (`syscall.Signal` for `os.Signal`), as `<import path>.<Name>`. */
    val implementedBy: List<String> = emptyList(),
) {
    /** A named interface with no methods, embeds or type-set terms and no type parameters (`type Event any`, P-105): it is `Any?` in Kotlin. */
    val isEmptyInterface: Boolean
        get() = kind == "interface" && typeParams.isEmpty() && methods.isEmpty() && underlying?.let { it.embeds.isEmpty() && it.unions.isEmpty() && it.methods.isEmpty() } != false
}

class BindField(val name: String, val type: TypeRef, val embedded: Boolean, val tag: String)
class BindMethod(val name: String, val pointerRecv: Boolean, val variadic: Boolean, val doc: String, val params: List<BindParam>, val results: List<BindParam>)
class BindFunc(val name: String, val variadic: Boolean, val doc: String, val typeParams: List<BindTypeParam>, val params: List<BindParam>, val results: List<BindParam>)
class BindParam(val name: String, val type: TypeRef)
class BindTypeParam(val name: String, val constraint: TypeRef)
class BindImplements(val iface: String, val viaPointer: Boolean)
class BindValue(val name: String, val kind: String, val type: TypeRef, val constValue: String, val doc: String)
class Term(val tilde: Boolean, val type: TypeRef)

/** A Go type reference: `kind` is basic|named|pointer|slice|array|map|chan|func|interface|struct|typeparam; the other members depend on it. */
class TypeRef(
    val kind: String,
    val name: String = "",
    val pkg: String = "",
    /** The package clause name of [pkg] when it differs from what the import path suggests (`tea` for `charm.land/bubbletea/v2`, P-103); empty otherwise. */
    val pkgName: String = "",
    val args: List<TypeRef> = emptyList(),
    val elem: TypeRef? = null,
    val key: TypeRef? = null,
    val len: Long? = null,
    val dir: String = "",
    val variadic: Boolean = false,
    val params: List<BindParam> = emptyList(),
    val results: List<BindParam> = emptyList(),
    val fields: List<BindField> = emptyList(),
    val methods: List<BindMethod> = emptyList(),
    val embeds: List<TypeRef> = emptyList(),
    val unions: List<List<Term>> = emptyList(),
    val sealed: Boolean = false,
) {
    val isError: Boolean get() = kind == "named" && name == "error" && pkg.isEmpty()
}
