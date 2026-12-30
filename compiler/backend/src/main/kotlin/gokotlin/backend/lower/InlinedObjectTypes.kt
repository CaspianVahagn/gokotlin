package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.util.AbstractTypeRemapper
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-580: the types of [file] that name the class of an anonymous object in a lambda that was inlined, which is in no file any more (`List<<anonymous>>` of
 * `List(2) { object : P { ... } }`, the object shares a `var` or uses a reified type parameter, else [InlinedObjectLowering] has moved it). They get the copy of the class.
 *
 * Each inlined body around a copy (an inline function with such a lambda, called twice) has a copy of the types too, so a type names the copy in the largest part of the tree
 * around it that has one copy only. A type that is around several copies is reported: Kotlin has one class there.
 */
internal class InlinedObjectTypes(private val file: IrFile, private val ctx: GoktContext) {
    /** An element that has copies in it: the copies by the class of the source. */
    private class Part(val element: IrElement, val copies: Map<IrElement, List<IrClass>>)

    private val present = HashSet<IrClass>() // lookups only
    private val sources = LinkedHashSet<IrElement>()

    fun name() {
        file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitBlock(expression: IrBlock) {
                ObjectLiteral.of(expression)?.cls?.let { c -> present += c; if (c.attributeOwnerId !== c) sources += c.attributeOwnerId }
                super.visitBlock(expression)
            }
        }, null)
        if (sources.isEmpty() || open(file).isEmpty()) return
        val parts = parts(file)
        val whole = merge(parts)
        for (p in parts) rename(p.element, p.copies.filter { (source, copies) -> copies.size == 1 && whole.getValue(source).size > 1 })
        rename(file, whole.filterValues { it.size == 1 })
        for (c in open(file)) {
            val fe = file.fileEntry
            val uses = if (CapturedValues.entries(c).isNotEmpty()) "reads an entry of a map that may change" else "uses a `var`, a local function, a function parameter or a reified type parameter of the function around it"
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(c.startOffset) + 1, fe.getColumnNumber(c.startOffset) + 1, "unsupported: a member of this anonymous object is used outside of its lambda, " +
                "the lambda is inlined in several places, and the object $uses: declare an interface with the member and write " +
                "it as the type (`List<P>(n) { object : P { ... } }`)"))
        }
    }

    /** The children of [e] that have copies; in each the types are renamed where a part of it has one copy and the child has several. */
    private fun parts(e: IrElement): List<Part> {
        val out = ArrayList<Part>()
        e.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                val inner = parts(element)
                val copies = LinkedHashMap<IrElement, List<IrClass>>(merge(inner))
                for (p in inner) rename(p.element, p.copies.filter { (source, cs) -> cs.size == 1 && copies.getValue(source).size > 1 })
                if (element is IrClass && element in present && element.attributeOwnerId !== element) copies[element.attributeOwnerId] = copies[element.attributeOwnerId].orEmpty() + element
                if (copies.isNotEmpty()) out += Part(element, copies)
            }
        }, null)
        return out
    }

    private fun merge(parts: List<Part>): Map<IrElement, List<IrClass>> {
        if (parts.size == 1) return parts[0].copies
        val out = LinkedHashMap<IrElement, List<IrClass>>()
        for (p in parts) for ((source, cs) in p.copies) out[source] = out[source].orEmpty() + cs
        return out
    }

    private fun rename(e: IrElement, copies: Map<IrElement, List<IrClass>>) {
        if (copies.isEmpty()) return
        e.remapTypes(object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? {
                if (type !is IrSimpleType) return null
                val arguments = remapTypeArguments(type.arguments)
                val copy = missing(type)?.let { copies[it.attributeOwnerId] }?.single()
                if (copy == null && arguments == null) return null
                return IrSimpleTypeImpl(copy?.symbol ?: type.classifier, type.nullability, arguments ?: type.arguments, type.annotations)
            }
        })
        // a member that is used through such a type is the copy's (`shared.sumOf { it.count }`)
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                val m = expression.symbol.takeIf { it.isBound }?.owner
                val copy = (m?.parent as? IrClass)?.takeIf { it !in present }?.let { copies[it.attributeOwnerId] }?.single()
                if (copy != null) functions(copy).firstOrNull { it.attributeOwnerId === m.attributeOwnerId }?.let { expression.symbol = it.symbol }
                super.visitCall(expression)
            }
        }, null)
    }

    private fun functions(c: IrClass): List<IrSimpleFunction> = c.declarations.flatMap { d -> when (d) { is IrSimpleFunction -> listOf(d); is IrProperty -> listOfNotNull(d.getter, d.setter); else -> emptyList() } }

    /** The class that [type] names when it is that of an inlined object, which is not in the file. */
    private fun missing(type: IrSimpleType): IrClass? = type.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { it !in present && it.attributeOwnerId in sources }

    /** The classes of the source that types in [e] name and that are in no file. */
    private fun open(e: IrElement): Set<IrClass> {
        val out = LinkedHashMap<IrElement, IrClass>()
        e.remapTypes(object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? {
                if (type is IrSimpleType) { missing(type)?.let { out.putIfAbsent(it.attributeOwnerId, it) }; remapTypeArguments(type.arguments) }
                return null
            }
        })
        return LinkedHashSet(out.values)
    }
}
