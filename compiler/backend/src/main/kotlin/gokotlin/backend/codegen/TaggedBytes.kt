package gokotlin.backend.codegen

import gokotlin.goast.Call
import gokotlin.goast.GoExpr
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Selector
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.types.classFqName

/**
 * P-419 (Q588 guard): a ByteArray is the Go `[]int8` (D3, P-166), which `encoding/json` writes as a number array (`[120]`) where Go's `[]byte` is base64
 * (`"eA=="`). The field of a ByteArray / `ByteArray?` property of a class with struct tags ([hasStructTags]) is a Go `[]byte`, so that a codec that reads
 * the struct by reflection sees Go's bytes; Kotlin code still reads and writes a ByteArray: a read of the field is the `[]int8` view of the same memory
 * (`rt.Int8s(m.Body)`), a store the `[]byte` view of the value (`m.Body = rt.Bytes(b)`, [GoCalls.bytesOf]); no copy either way, nil stays nil (null).
 *
 * The property is a field that Go's reflection sees and that Kotlin reads and writes as a field ([GoNameRules.hasAccessorMethods] false: no override,
 * no custom accessor, not `lateinit`, not of an open class, an interface, an enum or a value class): public, of a final class of the program (a data
 * class too, also a generic one), with an exported Go field name. Every other ByteArray field is the `[]int8` as before. The decision reads the
 * declarations alone (not the uses), so every file of a program, and a program that uses a library through its header, gives a field the same Go type.
 */
class TaggedBytes(private val names: GoNaming) {
    /** True when the Go field of [f] is a `[]byte` (see the class). */
    fun isField(f: IrField): Boolean {
        if (f.isStatic) return false
        val p = f.correspondingPropertySymbol?.owner ?: return false
        return p.backingField === f && isProperty(p)
    }

    /**
     * True when the field of the property [p] is a `[]byte` (see the class). The type is the getter's when there is no backing field in this compile (a class of a
     * library header, P-198, whose property lost its initialiser), so a program reads the field as the library's compile declared it.
     */
    fun isProperty(p: IrProperty): Boolean {
        if ((p.backingField?.type ?: p.getter?.returnType)?.classFqName?.asString() != BYTE_ARRAY) return false
        val c = p.parent as? IrClass ?: return false
        if (c.kind != ClassKind.CLASS || c.isValue || c.isCompanion || c.isExternal || GoStub.isStubClass(c) || names.type(c) == null) return false
        if (p.visibility != DescriptorVisibilities.PUBLIC || p.isFakeOverride || p.isDelegated || p.isLateinit || p.isConst || names.isEmbedded(p)) return false
        if (GoNameRules.hasAccessorMethods(p)) return false
        return names.field(p)?.firstOrNull()?.isUpperCase() == true && hasStructTags(c, privateProperties = false)
    }

    /** The read [g] of the field of [p]: the `[]int8` view `rt.Int8s(g)` of a [isProperty] field, else [g]. */
    fun read(p: IrProperty, g: GoExpr, rt: () -> String): GoExpr =
        if (isProperty(p)) view(g, rt()) else g

    companion object {
        const val BYTE_ARRAY = "kotlin.ByteArray"

        /** `rt.Int8s(g)`: the `[]int8` view of the `[]byte` field [g] (the package `rt` imported as [rt]). */
        fun view(g: GoExpr, rt: String): GoExpr = Call(Selector(Ident(rt, g.pos), "Int8s", g.pos), listOf(g), pos = g.pos)

        /** The Go type of a [isField] field. */
        val GO_BYTES: GoType = GoType.Slice(GoType.Named(null, "byte"))
    }
}
