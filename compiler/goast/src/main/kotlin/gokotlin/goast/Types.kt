package gokotlin.goast

enum class ChanDir { BOTH, SEND, RECV }

/** [doc]: the doc comment lines of the field (P-247), written above it. */
data class Field(val name: String?, val type: GoType, val tag: String? = null, val doc: List<String> = emptyList()) {
    init { name?.let { GoNames.requireIdentifier(it, "field name") } }
}

/** [doc]: the doc comment lines of the method (P-247), written above it. */
data class Method(val name: String, val sig: Signature, val doc: List<String> = emptyList()) {
    init { GoNames.requireIdentifier(name, "method name") }
}

data class UnionTerm(val tilde: Boolean, val type: GoType)

/** Go types. Nested so that `GoType.Slice`/`GoType.Map`/... do not clash with expression nodes or Kotlin collections. */
sealed interface GoType : GoNode {
    /** `pkg.Name[targs]`; [pkg] is the local qualifier chosen by the ImportRegistry. */
    data class Named(
        val pkg: String?,
        val name: String,
        val targs: List<GoType> = emptyList(),
        override val pos: SourcePos? = null,
    ) : GoType {
        init {
            pkg?.let { GoNames.requireIdentifier(it, "package qualifier") }
            GoNames.requireIdentifier(name, "type name")
        }
    }

    data class Pointer(val elem: GoType, override val pos: SourcePos? = null) : GoType
    data class Slice(val elem: GoType, override val pos: SourcePos? = null) : GoType

    /** [len] == null prints `[...]T` (only valid in composite literals). */
    data class Array(val len: GoExpr?, val elem: GoType, override val pos: SourcePos? = null) : GoType
    data class Map(val key: GoType, val value: GoType, override val pos: SourcePos? = null) : GoType
    data class Chan(val dir: ChanDir, val elem: GoType, override val pos: SourcePos? = null) : GoType
    data class Func(val sig: Signature, override val pos: SourcePos? = null) : GoType
    data class Struct(val fields: List<Field> = emptyList(), override val pos: SourcePos? = null) : GoType
    data class Interface(
        val methods: List<Method> = emptyList(),
        val embeds: List<GoType> = emptyList(),
        override val pos: SourcePos? = null,
    ) : GoType

    /** Constraint union `~int | string`. */
    data class Union(val terms: List<UnionTerm>, override val pos: SourcePos? = null) : GoType {
        init { require(terms.isNotEmpty()) }
    }

    data class Any(override val pos: SourcePos? = null) : GoType
}
