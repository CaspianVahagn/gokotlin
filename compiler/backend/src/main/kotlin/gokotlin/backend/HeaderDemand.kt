package gokotlin.backend

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-198c (ADR-0045 B', rule 2): the helpers that the program needs from the library headers it is compiled against ([LibraryDemand]), computed from the program's IR
 * after the lowerings (so the `inline` bodies of the headers are the program's code by then), and the ones of them that the headers do not name.
 *
 * - **key structs**: the header classes that [gokotlin.backend.codegen.MapKeys.scan] finds as a `Map` / `Set` key in the program's files (with the data classes in
 *   their fields, as the scan adds them): the program writes `lib.PointKey`, `p.AsKey()`;
 * - **erased interfaces**: the header classes that [gokotlin.backend.codegen.ErasedClasses.scan] finds star-projected in the program's files (`lib.BoxAny`);
 * - **inline references**: a header `inline fun` that a program file references (`::f`) or still calls after the inliner: the library must have its Go function;
 * - **default helpers**: a P-230 helper of a header function or constructor that a program file calls;
 * - **companion starts** (P-654): the lazy companions of header classes whose first use is in the program ([starts], known when the program's Go is generated).
 *
 * Keys ([LibraryDemand]): `<Kotlin package>.<Go name>` as the header records it (`lib.Point`, `lib.Twice`); a method is `<package>.<type>_<method>` (`lib.Box_Map`), a
 * default helper `<package>.<function>.<parameter>` with the function's `func` (top level), `new` (constructor) or `<type>_<method>` (method: `lib.Cart_Add.qty`) name. Sorted, so deterministic. A key struct,
 * erased interface or default helper that the header does not name ([missing]) is an error: the library's compile did not generate it (Q906), and a program never
 * computes a library Go name (rule 1).
 */
internal object HeaderDemand {
    /** [demand] by the Kotlin package of the header declarations (a package belongs to one library), sorted; [missing] sorted by file, line, column and message. */
    class Result(val demand: java.util.SortedMap<String, LibraryDemand>, val missing: List<GoktDiagnostic>)

    fun scan(program: List<IrFile>, header: HeaderDeclarations, keyClasses: Set<IrClass>, erased: Set<IrClass>, defaultHelpers: Map<IrValueParameter, IrSimpleFunction>): Result {
        val byPackage = java.util.TreeMap<String, LibraryDemand>()
        fun of(d: IrDeclaration): LibraryDemand = byPackage.getOrPut(d.fileOrNull?.packageFqName?.asString().orEmpty()) { LibraryDemand() }
        val missing = ArrayList<GoktDiagnostic>()
        val missingKeys = HashSet<String>() // one report per missing name
        fun at(d: IrDeclaration, message: String) {
            val f = d.fileOrNull ?: return
            if (!missingKeys.add(message)) return
            missing += GoktDiagnostic(f.fileEntry.name, f.fileEntry.getLineNumber(d.startOffset) + 1, f.fileEntry.getColumnNumber(d.startOffset) + 1, message)
        }
        for (c in keyClasses) if (header.declares(c)) {
            val type = qualified(c, header.name(c, "type") ?: continue)
            of(c).keyStructs += type
            if (header.name(c, "key") == null) at(c, "the library header records no key struct for `${c.name}` (role `key`), which the program uses as a Map or Set key: the library's compile must generate the program's demand (ADR-0045 P-198 rule 2, P-198d)")
        }
        for (c in erased) if (header.declares(c)) {
            val type = qualified(c, header.name(c, "type") ?: continue)
            of(c).erasedInterfaces += type
            if (header.name(c, "erased") == null) at(c, "the library header records no erased interface for `${c.name}` (role `erased`), which the program star-projects: the library's compile must generate the program's demand (ADR-0045 P-198 rule 2, P-198d)")
        }
        val helperParams = HashMap<IrSimpleFunction, IrValueParameter>() // lookups only
        for ((p, h) in defaultHelpers) if (header.declares(h)) helperParams[h] = p
        for (f in program) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                if (header.declares(callee)) {
                    if (callee.isInline) functionKey(callee, header)?.let { of(callee).inlineReferences += it }
                    if (callee.origin == GoktOrigins.DEFAULT_ARGUMENT) helperParams[callee]?.let { p ->
                        val owner = p.parent as? IrFunction
                        val key = owner?.let { functionKey(it, header) }
                        if (owner != null && key != null) {
                            of(owner).defaultHelpers += key + "." + p.name.asString()
                            if (header.defaultHelper(owner, p.name.asString()) == null) {
                                val entry = f.fileEntry
                                val message = "the library header records no helper for the default of `${p.name}` of `${owner.let { o -> if (o is IrConstructor) o.parentAsClassName() else (o as IrSimpleFunction).name.asString() }}` (role `default.${p.name}`), which this call needs: the library's compile must generate the program's demand (ADR-0045 P-198 rule 2, P-198d)"
                                if (missingKeys.add(key + "." + p.name.asString())) missing += GoktDiagnostic(entry.name, entry.getLineNumber(expression.startOffset) + 1, entry.getColumnNumber(expression.startOffset) + 1, message)
                            }
                        }
                    }
                }
                super.visitCall(expression)
            }
            override fun visitFunctionReference(expression: IrFunctionReference) {
                val target = expression.symbol.owner
                if (target.isInline && header.declares(target)) functionKey(target, header)?.let { of(target).inlineReferences += it }
                super.visitFunctionReference(expression)
            }
        }, null)
        return Result(byPackage, missing.sortedWith(compareBy({ it.file.orEmpty() }, { it.line }, { it.col }, { it.message })))
    }

    /** P-654: the demand of the companions [comps] (of header classes, in the order found) that the program starts, by package as in [scan]. */
    fun starts(comps: Collection<IrClass>, header: HeaderDeclarations): Map<String, LibraryDemand> {
        val byPackage = java.util.TreeMap<String, LibraryDemand>()
        for (comp in comps) {
            val owner = comp.parent as? IrClass ?: continue
            byPackage.getOrPut(comp.fileOrNull?.packageFqName?.asString().orEmpty()) { LibraryDemand() }.companionStarts += qualified(owner, header.name(owner, "type") ?: continue)
        }
        return byPackage
    }

    private fun IrConstructor.parentAsClassName(): String = (parent as? IrClass)?.name?.asString() ?: "?"

    /** `lib.Point` for the Go name [name] of a declaration of [d]'s Kotlin package. */
    private fun qualified(d: IrDeclaration, name: String): String =
        d.fileOrNull?.packageFqName?.asString().orEmpty().let { if (it.isEmpty()) name else "$it.$name" }

    /**
     * The demand key of the header function [f] (without the package): its `func` (package function, companion function), `new` (constructor), else for a method
     * `<type>_<method>` (`Cart_Add`: one member of one class, where two classes have a method of one name; [LibraryMode] reads the same form); null when the header
     * names none (an accessor: it has its Go anyway and no defaulted parameter).
     */
    private fun functionKey(f: IrFunction, header: HeaderDeclarations): String? {
        if (f is IrConstructor) return header.name(f, "new")?.let { qualified(f, it) }
        header.name(f, "func")?.let { return qualified(f, it) }
        val method = header.name(f, "method") ?: return null
        val owner = f.parent as? IrClass ?: return null
        return header.name(owner, "type")?.let { qualified(f, "${it}_$method") }
    }
}
