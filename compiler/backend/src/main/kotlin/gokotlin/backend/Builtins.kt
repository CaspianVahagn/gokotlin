package gokotlin.backend

import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.Operators
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.name.FqName

/** How a callee is realised in Go. */
sealed interface CalleeKind {
    /** `@GoBuiltin("pkg/path.Name")`: [path] is the import path, [name] the Go function. */
    data class GoFunction(val path: String, val name: String) : CalleeKind

    /** A Kotlin primitive operator or comparison intrinsic that becomes a Go operator. */
    data class Operator(val op: String, val unary: Boolean = false) : CalleeKind

    /** A member of a Kotlin primitive (`Int.plus`, `Long.ushr`, `Int.toLong`, `Char.<get-code>`), translated by `codegen.Operators`. */
    data class Primitive(val owner: String, val name: String) : CalleeKind

    /** `f(x)` on a value of a function type (`Function1.invoke`): a Go call of the value itself, the dispatch receiver is the function. */
    data object Invoke : CalleeKind

    /** A local `fun` of user code: a Go closure variable of the same name. */
    data object LocalFunction : CalleeKind

    /** A top-level function from user code. */
    data object UserFunction : CalleeKind

    data class Unsupported(val what: String) : CalleeKind
}

object Builtins {
    private val GO_BUILTIN = FqName("gokotlin.internal.GoBuiltin")
    private const val IR_INTRINSICS = "kotlin.internal.ir"

    private val INTRINSIC_OPS: Map<String, String> = linkedMapOf(
        "less" to "<", "lessOrEqual" to "<=", "greater" to ">", "greaterOrEqual" to ">=", "EQEQ" to "==",
        "ieee754equals" to "==", // statically typed Float/Double `==`: Go compares IEEE, NaN != NaN as in Kotlin
    )
    private val COMPARABLE = Operators.OWNERS + setOf("kotlin.String")

    fun classify(callee: IrSimpleFunction, argCount: Int): CalleeKind {
        goBuiltin(callee)?.let { return it }
        val parent = callee.parent
        val name = callee.name.asString()
        if (parent is IrPackageFragment && parent.packageFqName.asString() == IR_INTRINSICS) {
            return when (name) {
                "not" -> CalleeKind.Operator("!", unary = true)
                in INTRINSIC_OPS -> CalleeKind.Operator(INTRINSIC_OPS.getValue(name))
                else -> CalleeKind.Unsupported("intrinsic $IR_INTRINSICS.$name")
            }
        }
        if (parent is IrFunction && callee.visibility == DescriptorVisibilities.LOCAL) return CalleeKind.LocalFunction
        if (parent is IrClass && name == "invoke" && FuncTypes.isFunctionClass(parent.kotlinFqName.asString())) return CalleeKind.Invoke
        if (parent is IrClass) {
            val owner = parent.kotlinFqName.asString()
            if (owner == "kotlin.Boolean" && name == "not") return CalleeKind.Operator("!", unary = true)
            if (owner in Operators.OWNERS) return CalleeKind.Primitive(owner, name)
            return CalleeKind.Unsupported("call to ${parent.kotlinFqName}.$name")
        }
        if (parent is IrFile && !callee.isFakeOverride) return CalleeKind.UserFunction
        return CalleeKind.Unsupported("call to $name")
    }

    fun isComparable(fqName: String?): Boolean = fqName in COMPARABLE

    private fun goBuiltin(callee: IrSimpleFunction): CalleeKind.GoFunction? {
        val ann: IrConstructorCall = callee.annotations.firstOrNull { it.type.classFqName == GO_BUILTIN } ?: return null
        val target = (ann.arguments.firstOrNull() as? IrConst)?.value as? String ?: return null
        val cut = target.lastIndexOf('.')
        if (cut <= 0) return null
        return CalleeKind.GoFunction(target.substring(0, cut), target.substring(cut + 1))
    }
}
