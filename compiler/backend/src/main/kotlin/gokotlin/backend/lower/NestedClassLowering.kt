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

    /** The stdlib is compiled with the program (its `Map.Entry` must stay nested: the type mapper knows it by that name); user code cannot declare `kotlin.*`. */
    private fun isStdlib(file: IrFile): Boolean = file.packageFqName.asString().let { it == "kotlin" || it.startsWith("kotlin.") }

    private fun liftable(d: IrDeclaration): Boolean = d is IrClass && !d.isCompanion && !d.isInner
}

/** The outer class of every lifted nested class (identity keys, weak: one compilation's classes never leak into the next). */
object NestedClasses {
    private val outers: MutableMap<IrClass, IrClass> = Collections.synchronizedMap(WeakHashMap())

    fun register(nested: IrClass, outer: IrClass) { outers[nested] = outer }

    fun outerOf(c: IrClass): IrClass? = outers[c]

    /** The Kotlin names from the outermost class to [c]: `[Lookup, Found]`. */
    fun path(c: IrClass): List<String> {
        val out = ArrayList<String>()
        var cur: IrClass? = c
        while (cur != null) { out += cur.name.asString(); cur = outerOf(cur) }
        return out.asReversed()
    }
}
