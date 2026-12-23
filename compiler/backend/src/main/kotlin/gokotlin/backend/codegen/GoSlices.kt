package gokotlin.backend.codegen

import gokotlin.backend.GoktContext
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.name.Name

/**
 * P-443: the marker calls that `GoSliceFieldLowering` puts around the elements of a Go slice whose element type Kotlin holds in another form. A marker is a function with one parameter and no
 * body, whose [GoStub] says what it does ([GoStub.recv]) and the conversion token of the slice ([GoStub.returns]): the rest of the backend sees a call of a Go declaration, whose
 * argument Go takes as it is (`GoNilReads`), and [GoCalls] emits the conversion.
 */
object GoSlices {
    /** A Kotlin element as the Go element. */
    const val ELEMENT = "slice-element"
    /** A Kotlin list as the Go slice that is appended. */
    const val ITEMS = "slice-items"
    /** The Go element that a `get` reads as the Kotlin element: a struct is a copy. */
    const val GET = "slice-get"
    /** The Go struct element that a `get` reads, itself: `&xs[i]`. */
    const val PLACE = "slice-place"
    /** The Go slice as a Kotlin list, a snapshot. */
    const val LIST = "slice-list"

    /** The Go slice itself, the value of a field with the same Go elements: `a.items = b.items`. */
    const val SLICE = "slice"

    private val OPS = setOf(ELEMENT, ITEMS, GET, PLACE, LIST, SLICE)

    private var IrSimpleFunction.sliceStub: GoStub? by irAttribute(copyByDefault = true)

    /** The [GoStub] of the marker [f], null for any other function. */
    fun marker(f: IrSimpleFunction): GoStub? = f.sliceStub

    fun isMarker(stub: GoStub): Boolean = stub.recv in OPS

    /** The read [c] of a Go slice field or variable as a `MutableList`: the address of the place (`&s.Names`), whatever its elements are. */
    fun isPlace(c: IrCall): Boolean {
        val f = c.symbol.owner
        return f.correspondingPropertySymbol?.owner?.getter === f && TypeMapper.isMutableList(f.returnType) && GoStub.ofFunction(f) != null
    }

    /** The conversion token of the Go slice that [c] reads: the getter of a stub's field or variable of the type `MutableList` whose elements are converted; null for anything else. */
    fun fieldToken(c: IrCall): String? {
        if (!isPlace(c)) return null
        return GoStub.ofFunction(c.symbol.owner)?.returns?.firstOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** The conversion token of one element of a slice of the token [token] (the inverse of the stub generator's `conv` of a slice). */
    fun elementToken(token: String): String = when {
        token == "vals" -> "val"
        token == "bytes2" -> "bytes"
        token == "errors" -> "error"
        token.startsWith("nums:") -> token.removePrefix("nums:")
        token.startsWith("fns:") -> "fn:" + token.removePrefix("fns:")
        else -> "!"
    }

    fun describe(token: String): String = when {
        token == "vals" -> "structs by value"
        token == "bytes2" -> "byte slices"
        token == "errors" -> "errors"
        token.startsWith("nums:") -> "`${token.removePrefix("nums:")}`"
        token.startsWith("fns:") -> "functions"
        else -> "elements without a conversion"
    }

    /** The read-only `List<E>` of the `MutableList<E>` [t]. */
    fun readOnly(t: IrType): IrType {
        val mutable = t as? IrSimpleType ?: return t
        val list = mutable.classOrNull?.owner?.superTypes?.firstOrNull { it.classFqName?.asString() == "kotlin.collections.List" } as? IrSimpleType ?: return t
        return IrSimpleTypeImpl(list.classifier, false, mutable.arguments, emptyList())
    }

    /** The element type `E` of the list type [t]. */
    fun elementOf(t: IrType): IrType? = ((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type

    /** The marker call [op] of [argument] with a result of the Kotlin type [type]. */
    fun call(ctx: GoktContext, op: String, token: String, type: IrType, argument: IrExpression): IrCall {
        val f = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier(op)
            returnType = type
            visibility = DescriptorVisibilities.PUBLIC
            isExternal = true
        }
        f.addValueParameter("x", argument.type)
        // the package fragment of the element's class (`kotlin.collections`) as the parent: never printed, no Go name is asked for
        f.parent = ctx.irBuiltIns.anyClass.owner.parent
        f.sliceStub = GoStub(name = op, pkg = "", recv = op, error = false, asResult = false, results = 1, via = "", params = listOf(""), returns = listOf(token))
        return IrCallImpl(argument.startOffset, argument.endOffset, type, f.symbol, typeArgumentsCount = 0).also { it.arguments[0] = argument }
    }

    /** The [GET] of a struct as the [PLACE] of the same element; null for any other element, which has no place. */
    fun toPlace(ctx: GoktContext, get: IrCall): IrCall? {
        val stub = marker(get.symbol.owner)?.takeIf { it.recv == GET && it.returns.firstOrNull() == "vals" } ?: return null
        return call(ctx, PLACE, stub.returns[0], get.type, get.arguments[0]!!)
    }
}
