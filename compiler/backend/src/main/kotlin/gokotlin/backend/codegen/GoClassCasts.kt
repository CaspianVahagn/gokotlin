package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.makeNotNull

/**
 * P-540 (ADR-0066): a type test or cast of a value whose static type is a Go class (a struct or a defined type of a binding stub) to a Go interface: `buffer as flate.Reader`,
 * `buffer is flate.Reader`. Go decides it when it compiles (`types.Implements`), and the stub says the answer: the class has every bound interface that it satisfies among its
 * supertypes, whatever package declares it. So a cast that holds is the assignment of the value, one that does not is an error that names the method, and a test is a constant.
 */
class GoClassCast private constructor(
    /** Why the Go type is no such interface, null when it is one. */
    val problem: String?,
    /** The package of the class is not bound: its stub has no members, so nothing is known about its methods. */
    val unknown: Boolean,
) {
    val holds: Boolean get() = problem == null

    companion object {
        private val OPERATORS = setOf(IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST, IrTypeOperator.IMPLICIT_CAST)

        /** What [e] is when it is such a test or cast, else null. A generic Go interface is none (Kotlin has no instantiation to ask for). */
        fun of(e: IrTypeOperatorCall): GoClassCast? {
            if (e.operator !in OPERATORS) return null
            val target = TypeMapper.goClass(e.typeOperand)?.takeIf { it.typeParameters.isEmpty() } ?: return null
            val from = TypeMapper.goClass(e.argument.type)?.takeIf { !GoStub.isInterface(it) } ?: return null
            // P-570: `x is T` of an inlined function whose `T` is the class of `x` itself
            if (!GoStub.isInterface(target)) return if (from === target && (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF)) GoClassCast(null, false) else null
            if (isSubclass(from, target)) return GoClassCast(null, false)
            val name = goName(from)
            if (from.declarations.none { it is IrSimpleFunction && !it.isFakeOverride } && !GoStub.isStruct(from) && !GoStub.isValue(from))
                return GoClassCast("whether Go's $name implements ${goName(target)} is not known, ${GoStub.whyUnbound(name, "import a declaration of it or add the package to `bind.extra` in gokt.yaml")}", true)
            return GoClassCast("Go's $name does not implement ${goName(target)}: ${reason(from, target)}", false)
        }

        private fun goName(c: IrClass): String = GoStub.of(c)!!.let { "${it.pkg}.${it.name}" }

        private fun isSubclass(c: IrClass, ancestor: IrClass): Boolean = c == ancestor || c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, ancestor) } == true }

        /** The first method of [target], by name, that [from] does not have, as Go names it. */
        private fun reason(from: IrClass, target: IrClass): String {
            val own = from.declarations.filterIsInstance<IrSimpleFunction>().filter { !it.isFakeOverride }.mapNotNull { f -> GoStub.of(f)?.takeIf { !it.asResult } }
            val wanted = target.declarations.filterIsInstance<IrSimpleFunction>().mapNotNull { GoStub.of(it) }.filter { it.recv == "interface" && !it.asResult }.map { it.name }.distinct().sorted()
            wanted.firstOrNull { n -> own.none { it.name == n } }?.let { return "the method $it is missing" }
            // a Kotlin value of a type that is no struct is the Go value itself, whose method set lacks the methods with a pointer receiver
            if (GoStub.isValue(from)) wanted.firstOrNull { n -> own.any { it.name == n && it.recv == "pointer" } }?.let { return "its method $it has a pointer receiver" }
            return "a method has another signature, is unexported or has no Kotlin form"
        }
    }
}
