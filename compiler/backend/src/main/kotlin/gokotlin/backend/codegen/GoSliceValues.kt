package gokotlin.backend.codegen

import gokotlin.goast.GoExpr
import gokotlin.goast.Ident
import gokotlin.goast.Selector
import gokotlin.goast.Star
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.irAttribute

/**
 * P-799: the `add` of the stub class of a defined Go slice type (`net.Buffers`). Kotlin holds such a value as the Go slice itself, so `b.add(x)` is Go's `b = append(b, x)`: to every pass
 * it is a method with a pointer receiver (`@GoName(name = "append", recv = "pointer")`; a name that no Go method has, the methods of a stub are exported ones), as a Go method of the
 * type that grows it would be (`scanner.ErrorList.Add`).
 */
object GoSliceValues {
    private var IrCall.addsInPlace: Boolean? by irAttribute(copyByDefault = true)

    fun isAdd(stub: GoStub): Boolean = stub.recv == "pointer" && stub.name == "append"

    /** [inPlace]: evaluating the element cannot change the slice, so it may be `b = append(b, x)`; else `rt.Append(&b, x)`, which reads the slice after the element is evaluated. */
    fun markAdd(c: IrCall, inPlace: Boolean) { c.addsInPlace = inPlace }

    fun addsInPlace(c: IrCall): Boolean = c.addsInPlace == true

    /** [x] is a variable or a field that Go can assign and read twice: `b`, `c.Out`, `*p`; no call in it. */
    fun isPlace(x: GoExpr): Boolean = when (x) {
        is Ident -> true
        is Selector -> isPlace(x.x)
        is Star -> isPlace(x.x)
        else -> false
    }
}
