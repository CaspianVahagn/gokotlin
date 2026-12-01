package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import gokotlin.goast.GoNames as GoSyntax

/**
 * The rules that turn a Kotlin name into a Go name (plan D22, section 3.2). All of them are pure functions of the name, so the
 * result never depends on iteration order of anything unordered.
 *
 * - invalid characters (backticked Kotlin names: `my name`) become `_`, a leading digit gets a `_` in front;
 * - a Go keyword, a predeclared identifier the generated code uses, `init`, and a name of the shape `_t<digits>` (the compiler
 *   temporaries) get the suffix `_` (`type` -> `type_`, `len` -> `len_`, `_t1` -> `_t1_`), repeated until the name is free;
 * - `public` (the Kotlin default) declarations are exported (`fib` -> `Fib`), `internal` / `private` ones are unexported;
 * - `main` of package `main` stays `main`.
 */
object GoNameRules {
    /** The predeclared identifiers that generated code refers to (types of the primitive mapping, `len`, `append`, `nil`, ...): a Kotlin name must not shadow them. */
    val PREDECLARED: Set<String> = linkedSetOf(
        "bool", "byte", "rune", "string", "error", "any",
        "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "float32", "float64",
        "true", "false", "nil", "iota", "len", "cap", "append", "copy", "make", "new", "panic", "recover",
    )

    /** Qualifiers of the packages generated code imports; a local of that name would shadow the import. */
    val IMPORT_QUALIFIERS: Set<String> = linkedSetOf(
        "fmt", "math", "strconv", "strings", "errors", "os", "rt",
        // standard packages that `@GoIntrinsic` templates of the stdlib name (S2-06, S2-03); a package added there is added here
        "slices", "maps", "sort", "cmp", "utf8", "unicode", "bytes", "rand", "time", "sync", "bufio", "io",
        // the rt subpackage the String conversions of S2-07 name
        "strutil",
    )

    private val TEMPORARY = Regex("_t[0-9]+")

    /** Characters that are not allowed in a Go identifier become `_`; an empty result or a leading digit gets a `_` prefix. */
    fun sanitize(name: String): String {
        if (GoSyntax.isValidIdentifier(name)) return name
        val cleaned = name.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
        return if (cleaned.isEmpty() || cleaned[0].isDigit()) "_$cleaned" else cleaned
    }

    /** True when [name] (already sanitised) cannot be used as it is. */
    fun needsEscape(name: String): Boolean =
        name in GoSyntax.KEYWORDS || name in PREDECLARED || name == "init" || name == "_" || TEMPORARY.matches(name)

    /** Export rule: the first letter is upper case for an exported name, lower case otherwise (Go exports by the case of the first letter). */
    fun withCase(name: String, exported: Boolean): String =
        if (exported) name.replaceFirstChar { it.uppercaseChar() } else name.replaceFirstChar { it.lowercaseChar() }

    /** The Kotlin default visibility is `public` -> exported; everything else is unexported. */
    fun isExported(d: IrDeclaration): Boolean =
        (d as? IrDeclarationWithVisibility)?.visibility == DescriptorVisibilities.PUBLIC
}

/**
 * The one authority for Go names of one Go package (all user files together): computed once, before code generation, from
 * the declarations only, in declaration order (files in the given order). IrToGo asks it for declarations and references alike.
 *
 * Package level ([top], [property]): case by visibility, escape, overload mangling (`parse_String`, `parse_Int` when several
 * functions end up with one name), then clashes of whatever kind (`foo` / `Foo` both exported, a property and a function, two
 * files) are resolved by a numeric suffix (`Foo_2`) in declaration order. Members (S3-01) are meant to join the same scheme:
 * they register entries in [PackageScope] with their own desired names.
 *
 * Locals ([local]): a name is kept as written unless it is invalid, a keyword, a predeclared identifier, an import qualifier,
 * a compiler temporary shape or a package-level Go name (a local `sum` must not hide the function `sum` that the same body
 * calls); then it is escaped with a `_` suffix. The mapping is per top-level declaration, so the same Kotlin name always
 * gets the same Go name inside it.
 */
class GoNaming(userFiles: List<IrFile>) {
    private val functions = HashMap<IrSimpleFunction, String>() // lookups only, never iterated
    private val properties = HashMap<IrProperty, String>()
    private val locals = HashMap<IrDeclaration, String>()

    /** Every package-level Go name, to keep imports and locals away from them. */
    val packageLevelNames: Set<String>

    init {
        val entries = collectEntries(userFiles)
        val scope = PackageScope()
        resolve(entries, scope)
        for (e in entries) {
            when (val d = e.decl) {
                is IrSimpleFunction -> functions[d] = e.goName
                is IrProperty -> properties[d] = e.goName
                else -> {}
            }
        }
        packageLevelNames = scope.taken
        for (file in userFiles) for (d in file.declarations) nameLocals(d)
    }

    /** The Go name of a top-level function, including the custom accessors of a property (`GetX` / `SetX`). */
    fun top(f: IrSimpleFunction): String? = functions[f]

    /** The Go name of the package variable of a top-level property. */
    fun property(p: IrProperty): String? = properties[p]

    /** The Go name of a local variable, parameter or local function; an unknown or compiler-made declaration keeps its own name. */
    fun local(d: IrDeclaration): String = locals[d] ?: when (d) {
        is IrVariable -> d.name.asString()
        is IrValueParameter -> d.name.asString()
        is IrSimpleFunction -> d.name.asString()
        else -> error("not a local declaration: $d")
    }

    // ------------------------------------------------------------ package level

    /** What a package-level declaration wants to be called, before clashes are resolved. */
    private class Entry(val decl: IrDeclaration, val isFunction: Boolean, val base: String, val cased: String, val params: List<String>) {
        var isMain = false
        var desired = cased
        var escaped = false
        lateinit var goName: String
    }

    private fun collectEntries(files: List<IrFile>): List<Entry> {
        val out = ArrayList<Entry>()
        fun function(f: IrSimpleFunction) {
            val extension = f.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
            val base = GoNameRules.sanitize(Builtins.goFunctionName(f))
            val full = if (extension != null) typeName(extension.type) + "_" + base else base // extension hook (S3-10)
            out += Entry(f, true, base, GoNameRules.withCase(full, GoNameRules.isExported(f)), f.parameters.map { typeName(it.type) })
        }
        for (file in files) for (d in file.declarations) {
            when (d) {
                is IrSimpleFunction -> function(d)
                is IrProperty -> {
                    if (d.backingField != null) {
                        val base = GoNameRules.sanitize(d.name.asString())
                        out += Entry(d, false, base, GoNameRules.withCase(base, GoNameRules.isExported(d)), emptyList())
                    }
                    for (accessor in listOfNotNull(d.getter, d.setter)) {
                        if (accessor.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) function(accessor)
                    }
                }
                else -> {}
            }
        }
        return out
    }

    private fun resolve(entries: List<Entry>, scope: PackageScope) {
        // `main` of package main keeps its name: the function without parameters (or the only one)
        val mains = entries.filter { it.isFunction && it.base == "main" && it.decl is IrSimpleFunction && (it.decl as IrSimpleFunction).correspondingPropertySymbol == null }
        (mains.singleOrNull() ?: mains.singleOrNull { it.params.isEmpty() })?.isMain = true
        val byCased = LinkedHashMap<String, MutableList<Entry>>()
        for (e in entries) if (e.isFunction) byCased.getOrPut(e.cased) { ArrayList() } += e
        // overloads: every function of a shared name is mangled by its parameter types
        for ((_, group) in byCased) {
            if (group.size < 2) continue
            for (e in group.filter { !it.isMain }) e.desired = e.cased + "_" + (e.params.joinToString("_").ifEmpty { "None" })
        }
        for (e in entries) {
            e.escaped = !e.isMain && (GoNameRules.needsEscape(e.desired) || e.desired == "main")
            if (e.isMain) e.desired = "main"
        }
        val count = HashMap<String, Int>()
        for (e in entries) if (!e.escaped) count.merge(e.desired, 1, Int::plus)
        // 1. names that nobody else wants, 2. clashing plain names (first one wins, the rest get `_2`, `_3`), 3. escaped names
        for (e in entries) if (!e.escaped && count.getValue(e.desired) == 1) e.goName = scope.numbered(e.desired)
        for (e in entries) if (!e.escaped && count.getValue(e.desired) > 1) e.goName = scope.numbered(e.desired)
        for (e in entries) if (e.escaped) e.goName = scope.suffixed(e.desired)
    }

    /** The taken Go names of the package, with the three ways of picking a free one. */
    private class PackageScope {
        val taken = LinkedHashSet<String>()

        /** `name`, else `name_2`, `name_3`, ... */
        fun numbered(name: String): String {
            if (taken.add(name)) return name
            var n = 2
            while (!taken.add("${name}_$n")) n++
            return "${name}_$n"
        }

        /** `name_`, `name__`, ... for an escaped name. */
        fun suffixed(name: String): String {
            var s = "${name}_"
            while (!taken.add(s)) s += "_"
            return s
        }
    }

    /** Short, identifier-safe name of a parameter type for overload mangling: `String`, `IntArray`, `ListInt`, `StringOrNull`. */
    private fun typeName(t: IrType): String {
        if (t !is IrSimpleType) return "Any"
        val base = t.classFqName?.shortName()?.asString() ?: "Any"
        val args = t.arguments.joinToString("") { (it as? IrTypeProjection)?.type?.let(::typeName) ?: "Any" }
        return GoNameRules.sanitize(base + args + if (t.isMarkedNullable()) "OrNull" else "")
    }

    // ------------------------------------------------------------ locals

    private fun nameLocals(root: IrDeclaration) {
        val roots: List<IrElement> = when (root) {
            is IrSimpleFunction -> listOf(root)
            is IrProperty -> listOfNotNull(root.backingField?.initializer, root.getter, root.setter).filter { it !is IrFunction || it.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }
            else -> emptyList()
        }
        val found = ArrayList<IrDeclaration>()
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { found += declaration; super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { found += declaration; super.visitValueParameter(declaration) }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration !in roots) found += declaration
                super.visitSimpleFunction(declaration)
            }
        }
        for (r in roots) r.accept(visitor, null)
        if (found.isEmpty()) return
        val shown = found.filter { isNamed(it) }
        fun fine(n: String) = GoSyntax.isValidIdentifier(n) && !GoNameRules.needsEscape(n) && n !in GoNameRules.IMPORT_QUALIFIERS && n !in packageLevelNames
        val claimed = LinkedHashSet<String>() // temporaries and special names occupy their names too
        for (d in found) rawName(d)?.let { claimed += it }
        val mapping = LinkedHashMap<String, String>()
        for (d in shown) rawName(d)!!.let { if (fine(it)) mapping[it] = it }
        for (d in shown) {
            val raw = rawName(d)!!
            if (raw in mapping) continue
            var n = GoNameRules.sanitize(raw)
            if (!fine(n)) n += "_"
            while (n in claimed || n in mapping.values) n += "_"
            mapping[raw] = n
        }
        for (d in shown) locals[d] = mapping.getValue(rawName(d)!!)
    }

    private fun rawName(d: IrDeclaration): String? = when (d) {
        is IrVariable -> d.name.asString()
        is IrValueParameter -> d.name.asString()
        is IrSimpleFunction -> d.name.asString()
        else -> null
    }

    /** User-written names only: compiler temporaries keep their own `_t<n>`, special names (`<anonymous>`, `<unused var>`) have none. */
    private fun isNamed(d: IrDeclaration): Boolean {
        val name = rawName(d) ?: return false
        if (name.startsWith("<")) return false
        return !(d is IrVariable && d.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)
    }
}
