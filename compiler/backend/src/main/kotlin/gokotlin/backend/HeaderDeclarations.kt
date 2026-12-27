package gokotlin.backend

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.primaryConstructor
import java.util.IdentityHashMap

/**
 * P-198c (ADR-0045 B', amendment "Amended in P-198c"): the library headers a program is compiled against, and the Go names they record. A header file (P-198b,
 * `@file:gokotlin.internal.GoHeader`) is analysed and lowered with the program, its declarations are reachable from the program's code, but no Go is generated for
 * it: the library's Go is the library's own compile. Every Go name of a header declaration is the one its `@gokotlin.internal.GoHeaderNames("role=Name", ...)`
 * records ([roles]); [gokotlin.backend.codegen.GoNaming] takes them from here and computes none (ADR-0045 P-198 rule 1).
 *
 * Read from the IR before the lowerings, keyed by declaration identity (the lowerings keep it, as P-198b's writer relies on): a class's annotation also carries the
 * names of its primary constructor (`new`, `init`, `default.<param>`) and of the members fir2ir generates for it, prefixed with their Kotlin name (`copy.method=Copy`,
 * `valueOf.func=ColorValueOf`). The P-230 helper of a default argument is made by a lowering: its name is the `default.<param>` role of the function or constructor
 * ([defaultHelper]).
 */
class HeaderDeclarations private constructor(
    /** The header files, in the order given. */
    val files: List<IrFile>,
    private val roles: IdentityHashMap<IrDeclaration, LinkedHashMap<String, String>>,
    private val defaults: IdentityHashMap<IrFunction, LinkedHashMap<String, String>>,
) {
    private val fileSet: Set<IrFile> = files.toHashSet()

    /** True when [file] is one of the header files. */
    fun isHeader(file: IrFile?): Boolean = file != null && file in fileSet

    /** True when [d] is declared in a header file. */
    fun declares(d: IrDeclaration): Boolean = isHeader(d.fileOrNull)

    /** The recorded `role -> Go name` of [d] (unqualified), in header order; empty when the header records none. */
    fun roles(d: IrDeclaration): Map<String, String> = roles[d].orEmpty()

    /** The recorded Go name of [d] for [role], or null. */
    fun name(d: IrDeclaration, role: String): String? = roles[d]?.get(role)

    /** Every declaration that has recorded names, in header order (files, then declaration order). */
    val declarations: List<IrDeclaration> get() = order

    private val order = ArrayList<IrDeclaration>()

    /** Every recorded P-230 helper name, in header order. */
    val defaultHelperNames: List<String> get() = defaultOrder.flatMap { defaults.getValue(it).values }

    private val defaultOrder = ArrayList<IrFunction>()

    /** The Go name of the P-230 helper of the default of parameter [param] of [f] (`default.<param>`), or null when the header records none. */
    fun defaultHelper(f: IrFunction, param: String): String? = defaults[f]?.get(param)

    companion object {
        const val NAMES_ANNOTATION = "gokotlin.internal.GoHeaderNames"
        const val FILE_ANNOTATION = "gokotlin.internal.GoHeader"
        const val EFFECTS_ANNOTATION = "gokotlin.internal.GoHeaderEffects"

        private val GENERATED = setOf(IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER, IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER, IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER)
        private val CONSTRUCTOR_ROLES = setOf("new", "init", gokotlin.backend.codegen.VarargWrites.ROLE, gokotlin.backend.codegen.VarargWrites.QUIET_ROLE)

        /** True when [file] is a library header (`@file:gokotlin.internal.GoHeader`, P-198b): what a lowering asks that has no [HeaderDeclarations] at hand. */
        fun isHeaderFile(file: IrFile?): Boolean = file != null && file.annotations.any { it.type.classFqName?.asString() == FILE_ANNOTATION }

        /** True when [d] is declared in a library header ([isHeaderFile]). */
        fun inHeader(d: IrDeclaration): Boolean = isHeaderFile(d.fileOrNull)

        /** The Go name that the header records for [d] and [role] (read from its annotation; a class's own roles only), or null. */
        fun recordedName(d: IrDeclaration, role: String): String? = recorded(d).firstOrNull { it.first == role }?.second

        /** Reads the names of [files] (the IR of the header files, before the lowerings). */
        fun read(files: List<IrFile>): HeaderDeclarations {
            val roles = IdentityHashMap<IrDeclaration, LinkedHashMap<String, String>>()
            val defaults = IdentityHashMap<IrFunction, LinkedHashMap<String, String>>()
            val order = ArrayList<IrDeclaration>()
            val defaultOrder = ArrayList<IrFunction>()
            fun put(d: IrDeclaration, role: String, name: String) {
                if (role.startsWith("default.") && d is IrFunction) {
                    if (!defaults.containsKey(d)) defaultOrder += d
                    defaults.getOrPut(d) { LinkedHashMap() }[role.removePrefix("default.")] = name
                    return
                }
                if (!roles.containsKey(d)) order += d
                roles.getOrPut(d) { LinkedHashMap() }[role] = name
            }
            fun visit(d: IrDeclaration) {
                for ((role, name) in recorded(d)) {
                    if (d is IrClass) {
                        // the slot of a class also names its primary constructor and the members fir2ir generates (P-198b)
                        val primary = d.primaryConstructor
                        when {
                            role.startsWith("default.") || role in CONSTRUCTOR_ROLES -> primary?.let { put(it, role, name) }
                            '.' in role -> {
                                val member = role.substringBefore('.')
                                d.declarations.firstOrNull { it.origin in GENERATED && (it as? IrDeclarationWithName)?.name?.asString() == member }?.let { put(it, role.substringAfter('.'), name) }
                            }
                            else -> put(d, role, name)
                        }
                    } else put(d, role, name)
                }
                when (d) {
                    is IrClass -> for (m in d.declarations) visit(m)
                    is IrEnumEntry -> d.correspondingClass?.let { c -> for (m in c.declarations) visit(m) }
                    is IrProperty -> {} // the accessors' names are roles of the property (`get=X`, `getfunc=x`)
                    else -> {}
                }
            }
            for (f in files) for (d in f.declarations) visit(d)
            return HeaderDeclarations(files, roles, defaults).also { it.order += order; it.defaultOrder += defaultOrder }
        }

        /** P-693: what the header [file] records of the `toString`, `equals`, `hashCode` and `compareTo` of its classes ([gokotlin.backend.lower.MemberEffects.records]); empty for any other file. */
        fun effects(file: IrFile): List<String> = strings(file.annotations.firstOrNull { it.type.classFqName?.asString() == EFFECTS_ANNOTATION })

        private fun strings(annotation: IrConstructorCall?): List<String> = (annotation?.arguments?.getOrNull(0) as? IrVararg)?.elements.orEmpty().mapNotNull { (it as? IrConst)?.value as? String }

        /** The `role=Name` strings of `@GoHeaderNames` on [d], split; empty without the annotation. */
        private fun recorded(d: IrDeclaration): List<Pair<String, String>> {
            val values = strings(d.annotations.firstOrNull { it.type.classFqName?.asString() == NAMES_ANNOTATION })
            return values.mapNotNull { v -> v.indexOf('=').takeIf { it > 0 }?.let { i -> v.substring(0, i) to v.substring(i + 1) } }
        }
    }
}
