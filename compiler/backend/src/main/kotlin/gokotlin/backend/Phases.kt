package gokotlin.backend

import gokotlin.backend.lower.ExpressionToStatementLowering
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment

/** Everything a lowering may need besides the module itself. */
class GoktContext(val irBuiltIns: IrBuiltIns, val diagnostics: GoktDiagnostics)

/** One IR -> IR transformation of the gokotlin pipeline (spec 01-pipeline.md#lowering-order). */
fun interface GoktLowering {
    fun lower(module: IrModuleFragment, ctx: GoktContext)
}

/**
 * The ordered lowering list. Holds the passes implemented so far (S1-02 expression-to-statement); later tickets insert in the order of the spec's
 * "Lowering order" diagram (inline S2-01, default args S1-06, local functions S1-07, ranges S1-04,
 * templates S1-05, classes S3, try/catch S4, expression-to-statement S1-02, naming S1-10).
 * Reordering is allowed and must be recorded here.
 */
object Phases {
    val lowerings: List<GoktLowering> = listOf(ExpressionToStatementLowering())

    fun run(module: IrModuleFragment, ctx: GoktContext) {
        for (l in lowerings) {
            l.lower(module, ctx)
            if (ctx.diagnostics.hasErrors) return
        }
    }
}
