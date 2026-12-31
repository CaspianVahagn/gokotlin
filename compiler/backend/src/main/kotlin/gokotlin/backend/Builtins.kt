package gokotlin.backend

import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.IntrinsicSpec
import gokotlin.backend.codegen.Operators
import gokotlin.backend.lower.IterableSources
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.name.FqName

/** How a callee is realised in Go. */
sealed interface CalleeKind {
    /** `@GoIntrinsic(template)` (S2-06): the call is the Go expression (or, with `into`, the assignment statement) the template describes. */
    data class GoIntrinsic(val spec: IntrinsicSpec) : CalleeKind

    /** A body-less function without a Go mapping: calling it is an error with a hint (S2-06). */
    data class NoMapping(val what: String) : CalleeKind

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

    /** `Array<T>` / `IntArray` / ... are Go slices: [op] is `size` (`len(a)`), `get` (`a[i]`) or `set` (`a[i] = v`, statement only). */
    data class ArrayOp(val op: String) : CalleeKind

    /** `arrayOf(...)`, `intArrayOf(...)`: a slice literal (the elements arrive as one `vararg`). */
    data object ArrayFactory : CalleeKind

    /** `String.plus(Any?)`: Go `+` with the right operand converted to a string (S1-05). */
    data object StringPlus : CalleeKind

    /** The default accessor of a top-level property: a read or write of the Go package variable of [property] (S1-09; its name is `GoNaming.property`). */
    data class PropertyRead(val property: IrProperty) : CalleeKind
    data class PropertyWrite(val property: IrProperty) : CalleeKind

    data class Unsupported(val what: String) : CalleeKind

    /** P-444: the `toString` (`hashCode`) of an array property in the generated member of a data class, `Arrays.toString` (`Arrays.hashCode`) of the JVM: of the elements. */
    data class ArrayMember(val hash: Boolean) : CalleeKind
}

object Builtins {
    private val GO_INTRINSIC = FqName("gokotlin.internal.GoIntrinsic")
    private const val IR_INTRINSICS = "kotlin.internal.ir"

    private val INTRINSIC_OPS: Map<String, String> = linkedMapOf(
        "less" to "<", "lessOrEqual" to "<=", "greater" to ">", "greaterOrEqual" to ">=", "EQEQ" to "==",
        "EQEQEQ" to "==", // identity; IrToGo accepts it for references of one class only
        "ieee754equals" to "==", // statically typed Float/Double `==`: Go compares IEEE, NaN != NaN as in Kotlin
    )
    private val COMPARABLE = Operators.OWNERS + setOf("kotlin.String")

    fun classify(callee: IrSimpleFunction, argCount: Int): CalleeKind {
        intrinsic(callee)?.let { return CalleeKind.GoIntrinsic(it) }
        val parent = callee.parent
        val name = callee.name.asString()
        if (parent is IrPackageFragment && parent.packageFqName.asString() == IR_INTRINSICS) {
            return when (name) {
                "not" -> CalleeKind.Operator("!", unary = true)
                in INTRINSIC_OPS -> CalleeKind.Operator(INTRINSIC_OPS.getValue(name))
                "dataClassArrayMemberToString" -> CalleeKind.ArrayMember(hash = false)
                "dataClassArrayMemberHashCode" -> CalleeKind.ArrayMember(hash = true)
                else -> CalleeKind.Unsupported("an operation of the compiler that has no Go form ($name)")
            }
        }
        if (parent is IrFunction && callee.visibility == DescriptorVisibilities.LOCAL) return CalleeKind.LocalFunction
        if (parent is IrClass && name == "invoke" && FuncTypes.isFunctionClass(parent.kotlinFqName.asString())) return CalleeKind.Invoke
        // the members of a companion object are package-level (S3-03): the companion is no class of ours here
        val packageLevel = parent is IrFile || (parent as? IrClass)?.isCompanion == true
        if (parent is IrClass && !parent.isCompanion) {
            val owner = parent.kotlinFqName.asString()
            if (owner in ARRAY_CLASSES) return when (name) {
                "<get-size>" -> CalleeKind.ArrayOp("size")
                "get", "set" -> CalleeKind.ArrayOp(name)
                "toString" -> CalleeKind.ArrayMember(hash = false) // P-503: `[a, b]`, as `"$a"`; the JVM prints the type and the identity
                else -> CalleeKind.Unsupported(noMapping(parent, callee))
            }
            // P-422 (Q1049): the only `CharSequence` is the Go string (a StringBuilder is no CharSequence), so `toString()` of either is the receiver
            if ((owner == "kotlin.CharSequence" || owner == "kotlin.String") && name == "toString") return CalleeKind.Primitive("kotlin.String", name)
            if (owner == "kotlin.String" && name == "plus") return CalleeKind.StringPlus
            if (owner == "kotlin.Boolean" && name == "not") return CalleeKind.Operator("!", unary = true)
            if (owner in Operators.OWNERS || (owner == "kotlin.String" && (name == "hashCode" || name == "compareTo" || name == "equals"))) return CalleeKind.Primitive(owner, name) // hashCode of String: S3-02
            if (owner.startsWith("kotlin.reflect.KSuspendFunction")) return CalleeKind.Unsupported("call of a reference to a suspend function")
            // P-505: `for (x in seq)` is a range loop; an iterator that the program holds would be a coroutine (`iter.Pull`) that nobody stops
            if (owner == "kotlin.sequences.Sequence" && name == "iterator")
                return CalleeKind.Unsupported("iterator() of a Sequence (an iterator read by hand would have to be stopped, and nobody would do that: use `for`, `zip` or `toList()`, or a class with `hasNext()` and `next()`)")
            return CalleeKind.Unsupported(noMapping(parent, callee))
        }
        if (parent is IrFile && parent.packageFqName.asString() == "kotlin" && name in ARRAY_FACTORIES) return CalleeKind.ArrayFactory
        val property = callee.correspondingPropertySymbol?.owner
        if (packageLevel && property != null && callee.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) {
            return if (callee.isSetter()) CalleeKind.PropertyWrite(property) else CalleeKind.PropertyRead(property)
        }
        // P-198c: a function of a library header has no body here, its Go is the library's own
        if (parent is IrFile && callee.body == null && !callee.isFakeOverride && !HeaderDeclarations.isHeaderFile(parent)) {
            // P-862: `until`, `downTo`, `step`, `reversed()` where a range would be a value, as `a..b` (`Operators.member`)
            if (parent.packageFqName.asString() == "kotlin.ranges" && IterableSources.isRange(callee.returnType))
                return CalleeKind.Unsupported("a range of `${callee.name.asString()}` used as a value; write it in a `for` loop, after `in`, or at the call that reads it (`(a until b).toList()`)")
            return CalleeKind.NoMapping("call of `${callee.name.asString()}`: a function without a body needs a `@GoIntrinsic(\"...\")` Go mapping")
        }
        if (packageLevel && !callee.isFakeOverride) return CalleeKind.UserFunction
        return CalleeKind.Unsupported("call of `$name`")
    }

    /** "`IntRange.iterator()` has no Go mapping": the member as a program writes it. */
    private fun noMapping(owner: IrClass, callee: IrSimpleFunction): String {
        val property = callee.correspondingPropertySymbol?.owner
        val member = property?.name?.asString() ?: "${callee.name.asString()}()"
        return "`${owner.name.asString()}.$member` has no Go mapping"
    }

    private val ARRAY_CLASSES: Set<String> = linkedSetOf(
        "kotlin.Array", "kotlin.BooleanArray", "kotlin.CharArray", "kotlin.ByteArray", "kotlin.ShortArray",
        "kotlin.IntArray", "kotlin.LongArray", "kotlin.FloatArray", "kotlin.DoubleArray",
    )
    private val ARRAY_FACTORIES: Set<String> = linkedSetOf(
        "arrayOf", "booleanArrayOf", "charArrayOf", "byteArrayOf", "shortArrayOf", "intArrayOf", "longArrayOf", "floatArrayOf", "doubleArrayOf",
    )

    fun isArrayClass(fq: String?): Boolean = fq in ARRAY_CLASSES

    /**
     * `xs[i]` of a `List`, `MutableList`, `Array` or a defined Go slice type: Go's index `xs[i]` of a slice, which runs no code (the element of a `Map` is not addressable in Go).
     * IrToGo asks it for `ptr(xs[i])` (Q152), the expression lowering for the evaluation order of the read (P-275).
     */
    fun isElementRead(c: org.jetbrains.kotlin.ir.expressions.IrCall): Boolean {
        val callee = c.symbol.owner
        if (callee.name.asString() != "get" || c.arguments.size != 2) return false
        val receiver = (callee.parent as? IrClass)?.kotlinFqName?.asString() ?: return false
        // P-316: and `x[i]` of a defined Go slice type (`go/scanner.ErrorList`), the same Go index
        return receiver == "kotlin.collections.List" || receiver == "kotlin.collections.MutableList" || receiver == "kotlin.collections.EntrySet" || receiver == "kotlin.Array" ||
            gokotlin.backend.codegen.GoStub.indexRead(c) == gokotlin.backend.codegen.GoStub.RangeKind.SLICE
    }

    private fun IrSimpleFunction.isSetter(): Boolean = correspondingPropertySymbol?.owner?.setter === this

    /**
     * The Kotlin-level base name of a top-level function: a custom property accessor is `getX` / `setX` (S1-09), everything else
     * keeps its name. Escaping, export case and overload mangling are `codegen.GoNaming` (S1-10); nothing else may print this.
     */
    fun goFunctionName(f: IrSimpleFunction): String {
        val property = f.correspondingPropertySymbol?.owner ?: return f.name.asString()
        val n = property.name.asString()
        return (if (property.setter === f) "set" else "get") + n.replaceFirstChar { it.uppercaseChar() }
    }

    fun isComparable(fqName: String?): Boolean = fqName in COMPARABLE

    /** Types whose Go type is the one that a Go function of the standard library writes in its signature (P-644): no nullable type, no interface, no list. */
    private val GO_FUNCTION_TYPES: Set<String> = linkedSetOf("kotlin.Boolean", "kotlin.Char", "kotlin.Double", "kotlin.Int", "kotlin.String")

    /** P-644: the package and name of the Go function of the same type that the stdlib function [f] is (`sqrt`: `math`, `Sqrt`), so that `::sqrt` is that function; null for any other. */
    fun goFunction(f: IrFunction): Pair<String, String>? {
        if (f.typeParameters.isNotEmpty() || (f.parameters.map { it.type } + f.returnType).any { it.isMarkedNullable() || it.classFqName?.asString() !in GO_FUNCTION_TYPES }) return null
        return intrinsic(f)?.goFunction(f.parameters.size)
    }

    /**
     * The `@GoIntrinsic` mapping of [f] (S2-06). A fake override (`MutableList.size` inherited from `List`) takes the mapping of the
     * declaration it comes from; an override that carries its own annotation wins.
     */
    fun intrinsic(f: IrFunction): IntrinsicSpec? {
        f.annotations.firstOrNull { it.type.classFqName == GO_INTRINSIC }?.let { ann ->
            val target = (ann.arguments.getOrNull(0) as? IrConst)?.value as? String ?: return null
            val into = ((ann.arguments.getOrNull(1) as? IrConst)?.value as? String)?.takeIf { it.isNotEmpty() }
            val ref = ((ann.arguments.getOrNull(3) as? IrConst)?.value as? String)?.takeIf { it.isNotEmpty() }
            val unordered = ((ann.arguments.getOrNull(4) as? IrConst)?.value as? String)?.takeIf { it.isNotEmpty() }
            val unit = ((ann.arguments.getOrNull(5) as? IrConst)?.value as? String)?.takeIf { it.isNotEmpty() }
            val equals = ((ann.arguments.getOrNull(6) as? IrConst)?.value as? String)?.takeIf { it.isNotEmpty() }
            val scalar = ((ann.arguments.getOrNull(7) as? IrConst)?.value as? String)?.takeIf { it.isNotEmpty() }
            return IntrinsicSpec(target, into, (ann.arguments.getOrNull(2) as? IrConst)?.value == true, ref, unordered, unit, equals, scalar)
        }
        if (f is IrSimpleFunction && f.isFakeOverride) {
            for (o in f.overriddenSymbols) intrinsic(o.owner)?.let { return it }
        }
        return null
    }
}
