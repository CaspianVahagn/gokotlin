package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import java.util.Collections
import java.util.WeakHashMap

/**
 * Nested classes (P-15, ADR-0015): a class, interface, object or enum declared in a class, interface or object (not `inner`, not in a
 * companion object) is lifted to the declarations of its file, right behind its outer class (depth first, source order). Go has no nested
 * types, so every later pass and the codegen see a file-level class; [NestedClasses] remembers the outer class, from which
 * [gokotlin.backend.codegen.GoNaming] derives the Go name (`LookupFound` for `Lookup.Found`). The Kotlin name stays the simple one (`toString`).
 * An `inner` class stays where it is and is reported by the class codegen.
 */
class NestedClassLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            if (isStdlib(file)) continue
            if (file.declarations.none { it is IrClass && it.declarations.any(::liftable) }) continue
            val out = ArrayList<IrDeclaration>()
            fun visit(d: IrDeclaration) {
                out += d
                if (d !is IrClass) return
                val nested = d.declarations.filterIsInstance<IrClass>().filter(::liftable)
                if (nested.isEmpty()) return
                d.declarations.removeAll(nested.toSet())
                for (n in nested) {
                    n.parent = file
                    NestedClasses.register(n, d)
                    visit(n)
                }
            }
            for (d in file.declarations.toList()) visit(d)
            file.declarations.clear()
            file.declarations += out
        }
    }

    /**
     * The stdlib is compiled with the program (its `Map.Entry` must stay nested: the type mapper knows it by that name; the `GoTag.Json` shortcut annotations
     * are recognised by that name, P-20); user code cannot declare `kotlin.*` or `gokotlin`.
     */
    private fun isStdlib(file: IrFile): Boolean = file.packageFqName.asString().let { it == "kotlin" || it.startsWith("kotlin.") || it == "gokotlin" }

    private fun liftable(d: IrDeclaration): Boolean = d is IrClass && !d.isCompanion && !d.isInner
}

/**
 * The Kotlin names of every lifted nested class, outermost first (of a lifted local class, P-317: the enclosing declaration's name and its own) (identity keys, weak: one compilation's classes never leak into the next).
 * The values are plain strings on purpose: a value that reached an IR element (the outer class reaches the key through its file) would keep the whole IR alive.
 */
object NestedClasses {
    private val paths: MutableMap<IrClass, List<String>> = Collections.synchronizedMap(WeakHashMap())

    fun register(nested: IrClass, outer: IrClass) { paths[nested] = path(outer) + nested.name.asString() }

    /** A local class lifted to its file (P-317): [path] is the name of the declaration it was in and its own (`[table, Case]`, Go `tableCase`). */
    fun registerLocal(local: IrClass, path: List<String>) { paths[local] = path }

    /** True when [c] was a nested class (or a local class, P-317) that a lowering lifted. */
    fun isLifted(c: IrClass): Boolean = c in paths

    /** The Kotlin names from the outermost class to [c]: `[Lookup, Found]`. */
    fun path(c: IrClass): List<String> = paths[c] ?: listOf(c.name.asString())

    /** Number of live entries (the regression test of the leak). */
    fun liveEntries(): Int = paths.size
}
