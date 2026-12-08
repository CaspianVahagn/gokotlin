package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-138: `val titles = xs.filter { }.map { }` is lowered to the loops that fill a local called `result_1` and `val titles = result_1`. The local takes the name `titles` and IrToGo prints
 * the `val` as the same Go variable ([ExpressionToStatementLowering]). That only works when the local is the plain slice / map / set the `val` is; a boxed `MutableList` (`*[]T`) has to be
 * dereferenced, so before the Go names are made such a local gets its own name back.
 */
object HoistedNames {
    private val original = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<IrVariable, Name>())

    /** The local [r] was renamed to the name of a `val` that copies it; its name before. */
    fun renamed(r: IrVariable, was: Name) { original[r] = was }

    /** Gives every renamed local for which [aliasable] is false its name back. */
    fun restoreUnless(files: List<IrFile>, aliasable: (IrVariable) -> Boolean) {
        if (original.isEmpty()) return
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                original[declaration]?.let { was -> if (!aliasable(declaration)) { declaration.name = was; original.remove(declaration) } }
                super.visitVariable(declaration)
            }
        }, null)
    }
}
