package gokotlin.backend.codegen

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.expressions.IrLoop
import java.util.IdentityHashMap

/**
 * Go labels of one function (S1-03 / S1-04). A loop only gets a label when some `break` / `continue` has to name it: a jump
 * out of an outer loop, or a `break` from inside a Go `switch` (which would otherwise leave the `switch`, not the loop). An unused label is
 * a Go compile error, so [isUsed] is asked after the body was generated.
 *
 * Names: the Kotlin label (`outer@ for` -> `outer:`), `loop` for an unnamed loop; a repeated name gets a number (`outer2`),
 * because Go labels are unique per function while Kotlin labels are only unique per nesting. Names follow the order of first use,
 * so the output is deterministic.
 *
 * P-841: a function literal shares the names of the function [around] it, although Go gives it labels of its own: `go build` crashes (`ssagen.(*state).stmt`) where the body of a `for`
 * over a Go function (a sequence) has a label that a literal of the same function has too. Go 1.27 keeps the first label of a name and Go 1.26 the last one
 * (`rangefunc.computeBranchNext`), so neither order is safe.
 */
class Labels(around: Labels? = null) {
    private val names = IdentityHashMap<IrLoop, String>() // lookup only, never iterated
    private val taken: MutableSet<String> = around?.taken ?: HashSet() // lookups only

    fun nameFor(loop: IrLoop): String = names.getOrPut(loop) {
        val kotlin = loop.label
        val base = if (kotlin != null && kotlin.isNotEmpty() && kotlin[0].isLetter() && kotlin.all { it.isLetterOrDigit() || it == '_' } && !isKeyword(kotlin)) kotlin else "loop"
        var name = base
        var n = 1
        while (!taken.add(name)) name = base + ++n
        name
    }

    private val continues = IdentityHashMap<IrLoop, String>() // lookup only, never iterated

    /** The label that a `continue` of a do-while loop jumps to (Q42): `cont`, `cont2`, ... in the order of first use. */
    fun continueFor(loop: IrLoop): String = continues.getOrPut(loop) {
        var name = "cont"
        var n = 1
        while (!taken.add(name)) name = "cont" + ++n
        name
    }

    fun continueUsed(loop: IrLoop): Boolean = continues.containsKey(loop)

    private val selects = IdentityHashMap<IrElement, String>() // lookup only, never iterated

    /** The label of a `select` that a `return@case` leaves (P-31): `_sel1`, `_sel2`, ... in the order of first use. */
    fun selectFor(select: IrElement): String = selects.getOrPut(select) { generateSequence(1) { it + 1 }.map { "_sel$it" }.first(taken::add) }

    fun selectUsed(select: IrElement): Boolean = selects.containsKey(select)

    fun isUsed(loop: IrLoop): Boolean = names.containsKey(loop)

    private fun isKeyword(s: String) = s in gokotlin.goast.GoNames.KEYWORDS
}
