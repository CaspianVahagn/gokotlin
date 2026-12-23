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
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.name.Name

/**
 * P-452: a Go field or variable of the type `map[K]Struct` is the same case: its values are pointers in Kotlin (token [MAP]). The read of it is the Go map itself, which Go shares by reference,
 * and each use converts what it moves.
 *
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

    /** P-452: the value of a key of a Go map of structs, `V?`: a pointer to a copy, null for a missing key. Its parameters are the map and the key. */
    const val MAP_GET = "map-get"

    /** The conversion token of a Go `map[K]Struct` (P-429). */
    const val MAP = "mapvals"

    private val OPS = setOf(ELEMENT, ITEMS, GET, PLACE, LIST, SLICE, MAP_GET)

    private var IrSimpleFunction.sliceStub: GoStub? by irAttribute(copyByDefault = true)

    /** The [GoStub] of the marker [f], null for any other function. */
    fun marker(f: IrSimpleFunction): GoStub? = f.sliceStub

    fun isMarker(stub: GoStub): Boolean = stub.recv in OPS

    /** The read [c] of a Go slice field or variable as a `MutableList`: the address of the place (`&s.Names`), whatever its elements are. */
    fun isPlace(c: IrCall): Boolean {
        val f = c.symbol.owner
        return f.correspondingPropertySymbol?.owner?.getter === f && TypeMapper.isMutableList(f.returnType) && GoStub.ofFunction(f) != null
    }

    /** P-452: the read [c] of a Go field or variable of the type `map[K]Struct` as a `MutableMap`: the Go map itself, not the `map[K]*Struct` of its Kotlin type. */
    fun isMapPlace(c: IrCall): Boolean {
        val f = c.symbol.owner
        return f.correspondingPropertySymbol?.owner?.getter === f && TypeMapper.isMap(f.returnType) && !f.returnType.isMarkedNullable() && GoStub.ofFunction(f)?.returns?.firstOrNull() == MAP
    }

    /** The conversion token of the Go slice or map that [c] reads: the getter of a stub's field or variable of the type `MutableList` whose elements are converted; null for anything else. */
    fun fieldToken(c: IrCall): String? {
        if (isMapPlace(c)) return MAP
        if (!isPlace(c)) return null
        return GoStub.ofFunction(c.symbol.owner)?.returns?.firstOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** The conversion token of one element of a slice of the token [token] (the inverse of the stub generator's `conv` of a slice). */
    fun elementToken(token: String): String = when {
        token == "vals" || token == MAP -> "val"
        token == "bytes2" -> "bytes"
        token == "errors" -> "error"
        token.startsWith("nums:") -> token.removePrefix("nums:")
        token.startsWith("fns:") -> "fn:" + token.removePrefix("fns:")
        else -> "!"
    }

    fun describe(token: String): String = when {
        token == "vals" || token == MAP -> "structs by value"
        token == "bytes2" -> "byte slices"
        token == "errors" -> "errors"
        token.startsWith("nums:") -> "`${token.removePrefix("nums:")}`"
        token.startsWith("fns:") -> "functions"
        else -> "elements without a conversion"
    }

    /** The read-only `List<E>` of the `MutableList<E>` [t], the `Map<K, V>` of a `MutableMap<K, V>`. */
    fun readOnly(t: IrType): IrType {
        val mutable = t as? IrSimpleType ?: return t
        val list = mutable.classOrNull?.owner?.superTypes?.firstOrNull { it.classFqName?.asString().let { n -> n == "kotlin.collections.List" || n == "kotlin.collections.Map" } } as? IrSimpleType ?: return t
        return IrSimpleTypeImpl(list.classifier, false, mutable.arguments, emptyList())
    }

    /** The element type `E` of the list type [t], the value type of a map type. */
    fun elementOf(t: IrType): IrType? = ((t as? IrSimpleType)?.arguments?.lastOrNull() as? IrTypeProjection)?.type

    /** The marker call [op] of [arguments] with a result of the Kotlin type [type]. */
    fun call(ctx: GoktContext, op: String, token: String, type: IrType, vararg arguments: IrExpression): IrCall {
        val f = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier(op)
            returnType = type
            visibility = DescriptorVisibilities.PUBLIC
            isExternal = true
        }
        for ((i, a) in arguments.withIndex()) f.addValueParameter(if (i == 0) "x" else "key", a.type)
        // the package fragment of the element's class (`kotlin.collections`) as the parent: never printed, no Go name is asked for
        f.parent = ctx.irBuiltIns.anyClass.owner.parent
        f.sliceStub = GoStub(name = op, pkg = "", recv = op, error = false, asResult = false, results = 1, via = "", params = arguments.map { "" }, returns = listOf(token))
        return IrCallImpl(arguments[0].startOffset, arguments[0].endOffset, type, f.symbol, typeArgumentsCount = 0).also { for ((i, a) in arguments.withIndex()) it.arguments[i] = a }
    }

    private var IrCall.mapStub: Boolean? by irAttribute(copyByDefault = true)

    /** P-452: [c] is an operation of `MutableMap` on a Go map of structs itself: the old value that it returns (`val old = s.items.remove(k)`) is read as [MAP_GET]. */
    fun markOnMap(c: IrCall) { c.mapStub = true }
    fun isOnMap(c: IrCall): Boolean = c.mapStub == true

    /** The [GET] of a struct as the [PLACE] of the same element; null for any other element, which has no place. */
    fun toPlace(ctx: GoktContext, get: IrCall): IrCall? {
        val stub = marker(get.symbol.owner)?.takeIf { it.recv == GET && it.returns.firstOrNull() == "vals" } ?: return null
        return call(ctx, PLACE, stub.returns[0], get.type, get.arguments[0]!!)
    }
}
