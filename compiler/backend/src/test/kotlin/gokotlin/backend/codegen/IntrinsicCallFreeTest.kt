package gokotlin.backend.codegen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * P-275: [IntrinsicSpec.isCallFree], what the evaluation-order spill of `ExpressionToStatementLowering` counts as no call. A form that may call something
 * must be false (a missing temporary is a silently wrong order); a form that runs no code may be false too (one temporary more).
 */
class IntrinsicCallFreeTest {
    private fun free(target: String, into: String? = null, statement: Boolean = false, refTarget: String? = null) =
        IntrinsicSpec(target, into, statement, refTarget = refTarget).isCallFree

    @Test
    fun `operators, indexes, built-ins without code and literals run no code`() {
        for (t in listOf("len(\$0)", "cap(\$0)", "\$0[\$1]", "\$0 + \$1", "\$0.Field", "[]\$T0{\$*}", "min(\$0, \$1)", "int64(\$0)", "string(\$0)", "!\$0", "\$0 == nil")) {
            assertEquals(true, free(t), t)
        }
    }

    @Test
    fun `a function, a method, a function value, a receive or a conversion to another type is a call`() {
        for (t in listOf(
            "fmt.Println", "strconv.Itoa(\$0)", "rt.Ptr(\$0)", "\$0.Len()", "\$0(\$1)", "<-\$0", "time.Duration(\$0)", "rt.Map[\$T0](\$0)", "f(\$0)[0]",
            "x.len(\$0)", "(\$0)(\$1)",
        )) {
            assertEquals(false, free(t), t)
        }
    }

    @Test
    fun `a statement form or an alternative form with a call is no call-free intrinsic`() {
        assertEquals(false, free("len(\$0)", into = "\$0"))
        assertEquals(false, free("len(\$0)", statement = true))
        assertEquals(false, free("\$0[\$1]", refTarget = "rt.Lookup(\$0, \$1)"))
    }
}
