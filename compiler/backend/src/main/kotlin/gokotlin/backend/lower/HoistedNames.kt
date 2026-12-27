package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-138: `val titles = xs.filter { }.map { }` is lowered to the loops that fill a local called `result_1` and `val titles = result_1`. The local takes the name `titles` and IrToGo prints
 * the `val` as the same Go variable ([ExpressionToStatementLowering]). That only works when the local is the plain slice / map / set the `val` is; a boxed `MutableList` (`*[]T`) has to be
 * dereferenced, so before the Go names are made such a local gets its own name back. So does one whose Go type is not the one of the `val` (P-771: `val q: List<Shape> = m.values.first()` of a
 * `Map<Int, List<Sq>>`): every read of the `val` was typed for the wider type, and the declaration has to convert.
 *
 * P-249 (Q612): the registry is process-wide, so it holds its locals weakly, like [FusedLocals] and [NestedClasses] (IR elements compare by identity). A strong map kept every
 * local whose name stayed (the aliasable ones are never removed) and through its parents the IR module, the FIR (`FirMetadataSource`) and the light trees of the whole compile: a
 * warm compiler grew by about 235 MB per genki build.
 */
object HoistedNames {
    private val original = java.util.Collections.synchronizedMap(java.util.WeakHashMap<IrVariable, Name>())

    /** The local [r] was renamed to the name of a `val` that copies it; its name before. */
    fun renamed(r: IrVariable, was: Name) { original[r] = was }

    /** Gives every renamed local its name back that is read by the declaration of a `val` with its name, for which [aliasable] (the local, the `val`) is false. */
    fun restoreUnless(files: List<IrFile>, aliasable: (IrVariable, IrVariable) -> Boolean) {
        if (original.isEmpty()) return
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                val source = (declaration.initializer as? IrGetValue)?.symbol?.owner as? IrVariable
                if (source != null && !aliasable(source, declaration)) {
                    if (source.name == declaration.name) original.remove(declaration)?.let { declaration.name = it } // it was named after [source]
                    original.remove(source)?.let { source.name = it }
                }
                super.visitVariable(declaration)
            }
        }, null)
    }
}
