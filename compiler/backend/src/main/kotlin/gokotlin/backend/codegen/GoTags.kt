package gokotlin.backend.codegen

import gokotlin.goast.BasicLit
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull

/**
 * A class with struct tags (`@GoTags` on it, a preset, `@GoTag` / `@GoTag.<Key>` / `@GoTagRaw` on a property): made for a Go codec that reads its fields by
 * reflection (`encoding/json`, `encoding/xml`, a database mapper). P-340 reads its slices as possibly nil ([GoNilReads]), P-419 gives its public
 * `ByteArray` properties a Go `[]byte` field ([TaggedBytes]; it leaves out [privateProperties]: the header of a library drops a private property, P-198).
 * Reads the annotations only, no diagnostics.
 */
fun hasStructTags(c: IrClass, privateProperties: Boolean = true): Boolean {
    fun tag(a: IrConstructorCall): Boolean {
        val fq = a.type.classFqName?.asString() ?: return false
        return fq.startsWith("gokotlin.GoTag") || a.type.classOrNull?.owner?.annotations?.any { it.type.classFqName?.asString() == "gokotlin.GoTags" } == true
    }
    return c.annotations.any(::tag) ||
        c.declarations.any { d -> d is IrProperty && (privateProperties || d.visibility != org.jetbrains.kotlin.descriptors.DescriptorVisibilities.PRIVATE) && d.annotations.any(::tag) }
}

/** How a tag name is derived from the Kotlin property name (`gokotlin.GoTagNaming`, P-20, ADR-0016). */
enum class TagNaming { AsWritten, SnakeCase, KebabCase, PascalCase, LowerCase }

/**
 * One `key:"value"` pair of a struct tag, before the property name is known. [name] empty means "the property name converted by [naming]";
 * [options] follow the name after commas; [skip] is the value `-`; [bare] is a value that is only the [options] joined by commas (`binding:"required,min=1"`).
 */
data class KeySpec(val key: String, val name: String = "", val options: List<String> = emptyList(), val naming: TagNaming = TagNaming.AsWritten, val skip: Boolean = false, val bare: Boolean = false)

/** An entry of the tag of a property: a key pair, or text that is written as it is (`@GoTagRaw`). */
sealed interface TagItem {
    data class Key(val spec: KeySpec) : TagItem
    data class Raw(val text: String) : TagItem
}

/** The pure part of struct tags (P-20, ADR-0016): names, escaping, key order and precedence. No IR in here. */
object GoTagText {
    /** A tag key: not empty, no space or control character, no `:` and no `"` (the shape that `reflect.StructTag.Get` parses). */
    fun isValidKey(k: String): Boolean = k.isNotEmpty() && k.all { it > ' ' && it != ':' && it != '"' && it != '\u007f' }

    /**
     * The words of a Kotlin name: split at `_`, `-`, space, at a lower-case letter or digit followed by an upper-case letter, and at the end of an
     * acronym (`HTTPServer` is `HTTP`, `Server`; `httpURL` is `http`, `URL`).
     */
    fun words(name: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun flush() { if (cur.isNotEmpty()) { out += cur.toString(); cur.setLength(0) } }
        for (i in name.indices) {
            val ch = name[i]
            if (ch == '_' || ch == '-' || ch == ' ') { flush(); continue }
            if (ch.isUpperCase() && cur.isNotEmpty()) {
                val prev = name[i - 1]
                val next = name.getOrNull(i + 1)
                if (prev.isLowerCase() || prev.isDigit() || (prev.isUpperCase() && next != null && next.isLowerCase())) flush()
            }
            cur.append(ch)
        }
        flush()
        return out
    }

    fun convert(name: String, naming: TagNaming): String {
        if (naming == TagNaming.AsWritten) return name
        val ws = words(name).ifEmpty { return name }
        return when (naming) {
            TagNaming.AsWritten -> name
            TagNaming.SnakeCase -> ws.joinToString("_") { it.lowercase() }
            TagNaming.KebabCase -> ws.joinToString("-") { it.lowercase() }
            TagNaming.PascalCase -> ws.joinToString("") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
            TagNaming.LowerCase -> ws.joinToString("") { it.lowercase() }
        }
    }

    /** The unquoted value of [s] for the property [property]. */
    fun value(s: KeySpec, property: String): String = when {
        s.skip -> "-"
        s.bare -> s.options.joinToString(",")
        else -> (listOf(s.name.ifEmpty { convert(property, s.naming) }) + s.options).joinToString(",")
    }

    /**
     * The tag text of [property]: the class keys in their order (a key that the property names itself takes the property's spec), then the
     * keys only on the property in source order. Pairs are separated by one space; the value is quoted like Go's `strconv.Quote`.
     */
    fun render(property: String, classKeys: List<KeySpec>, items: List<TagItem>): String {
        val own = items.filterIsInstance<TagItem.Key>().associateBy { it.spec.key }
        val out = ArrayList<String>()
        for (k in classKeys) out += pair(own[k.key]?.spec?.let { named(it, k) } ?: k, property)
        val inClass = classKeys.mapTo(HashSet()) { it.key }
        for (it in items) when (it) {
            is TagItem.Key -> if (it.spec.key !in inClass) out += pair(it.spec, property)
            is TagItem.Raw -> out += it.text
        }
        return out.joinToString(" ")
    }

    /** P-446 (NG-007): a property's tag that gives no name (`@GoTag.Json(omitEmpty = true)`) has its own options and the name that the class's tag of the key makes. */
    private fun named(own: KeySpec, ofClass: KeySpec): KeySpec =
        if (own.skip || own.bare || own.name.isNotEmpty() || own.naming != TagNaming.AsWritten) own else own.copy(name = ofClass.name, naming = ofClass.naming)

    private fun pair(s: KeySpec, property: String) = s.key + ":" + BasicLit.quote(value(s, property))
}

/**
 * Reads `@GoTag`, `@GoTag.<Key>`, `@GoTags`, `@GoTagRaw` and the presets (an annotation whose class carries `@GoTags`) from the IR and builds the
 * Go struct tag of a property (S5-09, P-20, ADR-0016). Problems are diagnostics at the annotation, never exceptions.
 */
class GoTagReader(private val host: ClassHost) {
    private companion object {
        const val PKG = "gokotlin."
        val SHORTCUTS = setOf("Json", "Xml", "Yaml", "Toml", "Db", "Form", "Binding", "Validate")
    }

    private class Args(val ann: IrConstructorCall) {
        private fun arg(name: String) = ann.symbol.owner.parameters.indexOfFirst { it.name.asString() == name }.takeIf { it >= 0 }?.let { ann.arguments.getOrNull(it) }
        fun string(name: String): String? = if (arg(name) == null) "" else (arg(name) as? IrConst)?.value as? String
        fun bool(name: String): Boolean? = if (arg(name) == null) false else (arg(name) as? IrConst)?.value as? Boolean
        fun strings(name: String): List<String>? {
            val v = arg(name) ?: return emptyList()
            val els = (v as? IrVararg)?.elements ?: return null
            return els.map { (it as? IrConst)?.value as? String ?: return null }
        }
        fun naming(name: String): TagNaming? {
            val v = arg(name) ?: return TagNaming.AsWritten
            val n = (v as? IrGetEnumValue)?.symbol?.owner?.name?.asString() ?: return null
            return TagNaming.entries.firstOrNull { it.name == n }
        }
    }

    private fun fq(a: IrConstructorCall): String? = a.type.classFqName?.asString()

    private fun isTagAnnotation(a: IrConstructorCall): Boolean {
        val n = fq(a) ?: return false
        return n == "${PKG}GoTag" || n == "${PKG}GoTags" || n == "${PKG}GoTagRaw" || (n.startsWith("${PKG}GoTag.") && n.removePrefix("${PKG}GoTag.") in SHORTCUTS)
    }

    private fun presetOf(a: IrConstructorCall): IrClass? =
        a.type.classOrNull?.owner?.takeIf { c -> c.annotations.any { fq(it) == "${PKG}GoTags" } }

    /** The items that [anns] (the annotations of a property or class) stand for, in source order; null after a diagnostic. */
    private fun items(anns: List<IrConstructorCall>, at: IrElement, nested: Boolean = false): List<Pair<IrElement, TagItem>>? {
        val out = ArrayList<Pair<IrElement, TagItem>>()
        for (a in anns) {
            val n = fq(a)
            if (n != null && isTagAnnotation(a)) out += item(a)?.map { a to it } ?: return null
            else if (!nested) presetOf(a)?.let { p -> out += items(p.annotations.filter { fq(it) == "${PKG}GoTags" }, a, true)?.map { a to it.second } ?: return null }
        }
        return out
    }

    private fun item(a: IrConstructorCall): List<TagItem>? {
        val args = Args(a)
        fun bad(what: String): List<TagItem>? { host.problem(a, "@${fq(a)!!.removePrefix(PKG)}: $what must be a literal"); return null }
        fun key(spec: KeySpec) = listOf(TagItem.Key(spec))
        val n = fq(a)!!.removePrefix(PKG)
        when (n) {
            "GoTag" -> {
                val k = args.string("key") ?: return bad("the key")
                val name = args.string("name") ?: return bad("the name")
                val opts = args.strings("options") ?: return bad("the options")
                if (!GoTagText.isValidKey(k)) {
                    host.problem(a, "@GoTag(\"${k.replace("\\", "\\\\").replace("\"", "\\\"")}\"...) is not a tag key: the whole-text form is gone, write @GoTag(\"json\", \"id\") or @GoTag.Json(\"id\"), or @GoTagRaw(\"...\") for a tag the shortcuts do not cover (P-20)")
                    return null
                }
                return key(KeySpec(k, name, opts))
            }
            "GoTagRaw" -> return listOf(TagItem.Raw(args.string("value") ?: return bad("the text")))
            "GoTags" -> {
                val keys = args.strings("keys") ?: return bad("the keys")
                val name = args.string("name") ?: return bad("the name")
                val omit = args.bool("omitEmpty") ?: return bad("omitEmpty")
                val naming = args.naming("naming") ?: return bad("naming")
                for (k in keys) if (!GoTagText.isValidKey(k)) { host.problem(a, "@GoTags: '$k' is not a tag key"); return null }
                if (keys.isEmpty()) { host.problem(a, "@GoTags without a key"); return null }
                return keys.map { TagItem.Key(KeySpec(it, name, if (omit) listOf("omitempty") else emptyList(), naming)) }
            }
        }
        // the typed shortcuts: `GoTag.Json` ...
        val short = n.removePrefix("GoTag.")
        val key = short.lowercase()
        if (short == "Binding" || short == "Validate") return key(KeySpec(key, options = args.strings("rules") ?: return bad("the rules"), bare = true))
        val name = args.string("name") ?: return bad("the name")
        val skip = args.bool("skip") ?: return bad("skip")
        // the options in the order of the declaration, each a Boolean parameter that is the option of the same (lower-case) name
        val optionNames = when (short) {
            "Json" -> listOf("omitEmpty" to "omitempty", "omitZero" to "omitzero", "string" to "string")
            "Xml" -> listOf("attr" to "attr", "chardata" to "chardata", "innerxml" to "innerxml", "omitEmpty" to "omitempty")
            "Yaml" -> listOf("omitEmpty" to "omitempty", "flow" to "flow", "inline" to "inline")
            "Toml" -> listOf("omitEmpty" to "omitempty")
            else -> emptyList()
        }
        val opts = ArrayList<String>()
        for ((param, text) in optionNames) if (args.bool(param) ?: return bad(param)) opts += text
        return key(KeySpec(key, name, opts, skip = skip))
    }

    /** The class-level keys of [c] (`@GoTags` on it, directly or through a preset); null after a diagnostic, empty without any. */
    fun classKeys(c: IrClass): List<KeySpec>? {
        val its = items(c.annotations.filter { fq(it) == "${PKG}GoTags" || presetOf(it) != null }, c) ?: return null
        val keys = its.mapNotNull { (it.second as? TagItem.Key)?.spec }
        val seen = HashSet<String>()
        for ((at, i) in its) if (i is TagItem.Key && !seen.add(i.spec.key)) { host.problem(at, "duplicate tag key '${i.spec.key}' on class ${c.name}"); return null }
        return keys
    }

    /** True when [p] has a tag annotation of its own. */
    fun hasOwn(p: IrProperty): Boolean = p.annotations.any { isTagAnnotation(it) || presetOf(it) != null }

    /** The tag text of [p] with the class keys [classKeys]; null when it has none (or after a diagnostic). */
    fun tag(p: IrProperty, classKeys: List<KeySpec>): String? {
        val its = items(p.annotations, p) ?: return null
        val seen = HashSet<String>()
        for ((at, i) in its) if (i is TagItem.Key && !seen.add(i.spec.key)) { host.problem(at, "duplicate tag key '${i.spec.key}' on '${p.name}'"); return null }
        val text = try { GoTagText.render(p.name.asString(), classKeys, its.map { it.second }) } catch (e: IllegalArgumentException) { host.problem(p, "a tag name has a character that Go cannot write"); return null }
        return text.ifEmpty { null }
    }
}
