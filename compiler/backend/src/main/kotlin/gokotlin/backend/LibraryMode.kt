package gokotlin.backend

import gokotlin.backend.codegen.GoNaming
import gokotlin.backend.codegen.MapKeys
import gokotlin.backend.codegen.PackageMap
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.fileOrNull

/**
 * P-198d (ADR-0045 B', amendment "Amended in P-198d"): a compile of a library alone, for the programs that use it through its header. Under A the program-wide scans of
 * [IrToGo.generate] saw the program's files too and made the helpers a program needs from the library: the key struct of a data class it uses as a map key, the erased
 * interface of a class it star-projects, the Go function of an `inline fun` it names as `::f`, the P-230 helper of a default it leaves out. Here the program is not
 * compiled, so the [demand] says which of them to make, on top of what the library's own files need; nothing else is made (no dead code).
 *
 * The keys of the demand are Go names as the library's header records them ([GoNaming.headerNames]). They are found with a naming of the library made when the
 * defaults are lowered ([resolve], called by [gokotlin.backend.lower.DefaultArgsLowering], which makes the P-230 helpers there); [IrToGo.generate] checks that its
 * own naming gives each found declaration the same name ([verify]). Library-mode naming keeps the names of the source independent of the demand: the helpers made on
 * demand (key structs, default helpers) yield on a clash, and the erased interface is no entry of the naming ([GoNaming] with `libraryMode`).
 *
 * How a key finds its declaration, all within the Kotlin package of the key:
 * - `keyStructs`, `erasedInterfaces` (`lib.Point`): the class whose role `type` is the name; a key struct needs a data class that can be a key ([MapKeys.problem]), an
 *   erased interface a generic class that has one ([TypeMapper.isErasable]).
 * - `inlineReferences` (`lib.Twice`): the function whose role `func` (or `method`, or a member written `<type>_<method>`, `Box_Map`, the form P-198c writes) is the name.
 *   A member, or a function that is not `inline`, has its Go anyway: nothing to make.
 * - `defaultHelpers` (`lib.Greet.greeting`): the function or constructor whose role `func`, `new`, `init` or `method` is the middle part, or a member written
 *   `<type>_<method>` (`Cart_Add`, unambiguous where two classes have a method of one name), with a parameter of the last part's name that has a default. A `method`
 *   name that several classes have matches each of them (each gets its helper).
 * - `companionStarts` (`lib.L`, P-654): the class whose role `type` is the name; its companion must be lazy ([GoNaming.lazyCompanion]).
 *
 * A key that finds nothing, or a class that cannot have the helper, is an error: the program asked for a name that this library does not have.
 *
 * P-198f: with [selection] the compile is one pass of a library with `@file:GoBuild` files (P-126), which sees only the files of one selection; a key a pass cannot
 * serve may be served by another (a class or a defaulted parameter of one variant). Its problem is then kept in [unserved] (`<kind> <key>` -> message) instead of
 * being reported; the driver reports the keys that no pass served.
 */
class LibraryMode(val demand: LibraryDemand, private val packages: PackageMap, private val userFiles: List<IrFile>, private val selection: Boolean = false) {
    /** P-198f: with [selection], the keys this pass could not serve, in the order of the demand, each with the message of its first problem. */
    val unserved: Map<String, String> get() = unservedKeys
    private val unservedKeys = LinkedHashMap<String, String>()

    /** What [resolve] found; null before it ran. */
    var resolved: Resolved? = null
        private set

    /** The declarations the demand names, in the demand's order; [defaults] (the parameters, by index, whose P-230 helper is made) in the order of the source. */
    class Resolved(
        val keyClasses: List<IrClass>,
        val erasedClasses: List<IrClass>,
        val inlineFunctions: List<IrSimpleFunction>,
        val defaults: List<Pair<IrFunction, Int>>,
        /** P-654: the companions whose start another package calls. */
        val startedCompanions: List<IrClass>,
        /** Per found declaration the `role=Name` its key was matched by: [verify] checks them against the final naming. */
        internal val checks: List<Pair<IrDeclaration, String>>,
    )

    /** Finds the declarations of the [demand] (once); errors go to [diagnostics]. Without a demand no naming is made. */
    fun resolve(diagnostics: GoktDiagnostics): Resolved {
        resolved?.let { return it }
        val r = if (demand.isEmpty) Resolved(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()) else Resolver(diagnostics).run()
        resolved = r
        return r
    }

    /** P-198d: reports every found declaration whose Go name in [names] (the naming of code generation) is not the one its key was matched by. */
    fun verify(names: GoNaming, diagnostics: GoktDiagnostics) {
        val r = resolved ?: return
        for ((d, entry) in r.checks) if (entry !in names.headerNames(d)) {
            diagnostics.report(GoktDiagnostic(null, 0, 0, "internal error: the library demand found ${describe(d)} by `$entry`, but code generation names it ${names.headerNames(d).joinToString(", ").ifEmpty { "nothing" }}"))
        }
    }

    private inner class Resolver(private val diagnostics: GoktDiagnostics) {
        /** (Kotlin package, role, Go name) -> declarations, in the order of the files and their declarations. */
        private val index = LinkedHashMap<Triple<String, String, String>, MutableList<IrDeclaration>>()
        private val checks = ArrayList<Pair<IrDeclaration, String>>()
        /** A method's `type=` entry of its class and its `method=` entry; lookups only. */
        private val members = HashMap<IrDeclaration, Pair<String, String>>()
        /** The position of each declaration in the walk (files, then declarations in order); lookups only. */
        private val order = HashMap<IrDeclaration, Int>()

        fun run(): Resolved {
            val names = GoNaming(userFiles, packages, libraryMode = true)
            for (f in userFiles) for (d in f.declarations) walk(d, f.packageFqName.asString(), names)
            val keys = LinkedHashSet<IrClass>()
            for (key in demand.keyStructs) for (c in classes(key, "keyStructs")) {
                val problem = MapKeys.problem(c)
                if (problem != null) error("keyStructs", key, "${describe(c)} cannot be a map key: $problem") else keys += c
            }
            val erased = LinkedHashSet<IrClass>()
            for (key in demand.erasedInterfaces) for (c in classes(key, "erasedInterfaces")) {
                if (!TypeMapper.isErasable(c)) error("erasedInterfaces", key, "${describe(c)} has no erased interface (only a generic class that is final, open, abstract or sealed has one)") else erased += c
            }
            val inline = LinkedHashSet<IrSimpleFunction>()
            for (key in demand.inlineReferences) {
                val split = split(key)
                if (split == null) { error("inlineReferences", key, "it is no `<package>.<Go name>`"); continue }
                val (pkg, name) = split
                val found = find(pkg, listOf("func", "method", MEMBER), name).filterIsInstance<IrSimpleFunction>()
                if (found.isEmpty()) { error("inlineReferences", key, "the library has no function of that Go name"); continue }
                // a member, or a function that is not inline, has its Go function anyway
                for (f in found) if (f.isInline && f.parent is IrFile) inline += f
            }
            val defaults = LinkedHashSet<Pair<IrFunction, Int>>()
            for (key in demand.defaultHelpers) {
                val param = key.substringAfterLast('.', "")
                val split = if (param.isEmpty()) null else split(key.substringBeforeLast('.'))
                if (split == null) { error("defaultHelpers", key, "it is no `<package>.<function Go name>.<parameter>`"); continue }
                val (pkg, name) = split
                val functions = find(pkg, listOf("func", "new", "init", "method", MEMBER), name).filterIsInstance<IrFunction>()
                val found = functions.mapNotNull { f -> f.parameters.indexOfFirst { it.kind == IrParameterKind.Regular && it.name.asString() == param && it.defaultValue != null }.takeIf { it >= 0 }?.let { f to it } }
                if (found.isEmpty()) {
                    error("defaultHelpers", key, if (functions.isEmpty()) "the library has no function of that Go name" else "${describe(functions.first())} has no parameter `$param` with a default")
                    continue
                }
                defaults += found
            }
            val started = LinkedHashSet<IrClass>()
            for (key in demand.companionStarts) for (c in classes(key, "companionStarts")) {
                val companion = c.declarations.firstOrNull { it is IrClass && it.isCompanion } as IrClass?
                if (companion == null || !names.lazyCompanion(companion)) error("companionStarts", key, "${describe(c)} has no companion object that runs code when it is first used") else started += companion
            }
            // the helpers are made (and placed after their declaration) in the order of the source, not of the keys: a constructor's before a method's of one class, as a program calling them in that order makes them
            return Resolved(keys.toList(), erased.toList(), inline.toList(), defaults.sortedWith(compareBy({ order.getValue(it.first) }, { it.second })), started.toList(), checks)
        }

        private fun walk(d: IrDeclaration, pkg: String, names: GoNaming) {
            if (d is IrSimpleFunction && d.isFakeOverride) return
            if (d !is IrClass && d !is IrFunction) return
            order[d] = order.size
            for (entry in names.headerNames(d)) {
                val role = entry.substringBefore('=')
                index.getOrPut(Triple(pkg, role, entry.substringAfter('='))) { ArrayList() } += d
                // a method is also `<type>_<method>`, the form that names one member of one class
                if (role == "method") (d.parent as? IrClass)?.let { c -> names.headerNames(c).firstOrNull { it.startsWith("type=") }?.let { t ->
                    members[d] = t to entry
                    index.getOrPut(Triple(pkg, MEMBER, t.removePrefix("type=") + "_" + entry.substringAfter('='))) { ArrayList() } += d
                } }
            }
            if (d is IrClass) for (m in d.declarations) walk(m, pkg, names)
        }

        /** The declarations of [pkg] that have one of [roles] named [name]; each found one is checked by [verify] with its role. */
        private fun find(pkg: String, roles: List<String>, name: String): List<IrDeclaration> {
            val out = LinkedHashSet<IrDeclaration>()
            for (role in roles) for (d in index[Triple(pkg, role, name)].orEmpty()) if (out.add(d)) {
                if (role == MEMBER) {
                    val (type, method) = members.getValue(d)
                    checks += (d.parent as IrClass) to type
                    checks += d to method
                } else checks += d to "$role=$name"
            }
            return out.toList()
        }

        private fun classes(key: String, kind: String): List<IrClass> {
            val (pkg, name) = split(key) ?: run { error(kind, key, "it is no `<package>.<Go name>`"); return emptyList() }
            return find(pkg, listOf("type"), name).filterIsInstance<IrClass>().ifEmpty { error(kind, key, "the library has no class of that Go name"); emptyList() }
        }

        /** `lib.sub.Point` -> (`lib.sub`, `Point`); a name without a package is in the default package. */
        private fun split(key: String): Pair<String, String>? {
            val name = key.substringAfterLast('.')
            return if (name.isEmpty()) null else key.substringBeforeLast('.', "") to name
        }

        private fun error(kind: String, key: String, why: String) {
            val message = "the library demand ($kind) names `$key`, which this library cannot provide: $why"
            if (selection) unservedKeys.putIfAbsent("$kind $key", message) else diagnostics.report(GoktDiagnostic(null, 0, 0, message))
        }
    }

    private fun describe(d: IrDeclaration): String = when (d) {
        is IrClass -> "class ${d.name}"
        is org.jetbrains.kotlin.ir.declarations.IrConstructor -> "the constructor of ${(d.parent as? IrClass)?.name}"
        is IrFunction -> "function ${d.name}"
        else -> "declaration"
    } + (d.fileOrNull?.let { " (${it.fileEntry.name.substringAfterLast('/')})" } ?: "")

    private companion object {
        /** The index role of a method as `<type>_<method>` (no header role). */
        const val MEMBER = "member"
    }
}
