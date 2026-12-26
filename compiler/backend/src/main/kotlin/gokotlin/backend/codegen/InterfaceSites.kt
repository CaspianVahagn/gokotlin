package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import gokotlin.goast.Signature
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * P-377 (Q880): the type tests and casts to an interface of Go that are the type assertion of their site. `rt.Is[I]` / `rt.As[I]` / `rt.AsOrNil[I]` are inlined
 * (P-369), but instantiated with an interface they assert through the dictionary of the generic function (`runtime.assertE2I2`, no cache); `_, ok := x.(I)` at
 * the site has Go's per-site cache. Go writes that assertion only as a statement (an `if` init, a declaration), so [gokotlin.backend.lower.ExpressionToStatementLowering] puts a
 * candidate that is part of a larger expression into a temporary of its own (`val _t1 = x as I`), and IrToGo declares a variable, or the `if`, by the assertion.
 *
 * IR only (the lowering runs before TypeMapper knows the classes of the program): a candidate is `x is I`, `x !is I`, `x as I` or `x as? I` where
 * - `I` is a non-null, non-generic interface or open / abstract / sealed class of the program (a Go interface, ADR-0002), or a non-generic Go interface of a binding stub;
 * - `x` is a value whose Go type is an interface: a read of a local or a regular parameter, a call or a field read, typed `Any` / `Any?` (Go's `any`) or another
 *   interface of the same kind (P-384: also one that `I` does not extend, `ip as InlineRejecter` of an `InlineParser`).
 * IrToGo checks the Go it made (the inlined rt helper of the interface) before it writes the assertion; anything else keeps its form. P-384: between two interfaces
 * that are not subtype and supertype, it also checks that `go vet` accepts the assertion ([goAssertable]): vet reports "impossible type assertion" when the Go
 * method sets of the two have a method of the same Go name with different signatures (no type can implement both). Such a pair keeps `rt.Is` / `rt.As`, also
 * as the temporary that the lowering made for it (`_t1 := rt.As[I](x, "I")`, in the same place).
 */
object InterfaceSites {
    fun candidate(e: IrTypeOperatorCall): Boolean {
        when (e.operator) {
            IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST -> {}
            else -> return false
        }
        if (e.typeOperand.isMarkedNullable()) return false
        // P-409: a test that also looks into a GoError is the helper `rt.IsGo` / `rt.AsGo`, no assertion of the site
        if (unwrapsGoError(e)) return false
        val target = ifaceClass(e.typeOperand) ?: return false
        if (!goInterfaceValue(e.argument)) return false
        val operand = e.argument.type
        if (operand.classFqName?.asString() == "kotlin.Any") return true
        val from = ifaceClass(operand.makeNotNull()) ?: return false
        return from != target
    }

    /**
     * P-384: whether `go vet` accepts the assertion `x.(I)` of the [candidate] [e]: always for an `Any` operand and for a target that extends the operand's interface
     * (its Go interface embeds the operand's), else when the Go method sets of the two ([GoMethodSets]) have no method of the same Go name with another signature.
     */
    fun goAssertable(e: IrTypeOperatorCall, sets: GoMethodSets): Boolean {
        val target = ifaceClass(e.typeOperand) ?: return false
        val operand = e.argument.type
        if (operand.classFqName?.asString() == "kotlin.Any") return true
        val from = ifaceClass(operand.makeNotNull()) ?: return false
        return isSubclass(target, from) || sets.compatible(from, target)
    }

    /**
     * P-386 (Q886): whether `go vet` accepts the assertion `x.(T)` (or the case `T` of a type switch on `x`) of the narrowing forms (the narrowing `if`, the
     * smart cast, the type switch), for an operand of the Kotlin type [operand] and a target [target]. vet (ifaceassert) looks only at an assertion from one
     * Go interface to another: an operand or target that is no Go interface with methods (`any`, a class, a primitive, a type parameter) passes. Between two
     * interfaces it passes when one extends the other non-generic one (the Go interface embeds the other's; a generic one may be instantiated with other type
     * arguments, `Source[int64]` of an `IntSource : Source<Int>`) or when their Go method sets ([GoMethodSets]) have no method of the same Go name with
     * another signature; anything not known (a class without an IR class, an rt interface such as `Iterable` or `Throwable` whose Go
     * methods the sets do not know) does not, and IrToGo asserts on `any(x)` instead, which vet does not look into and which gives the same answer.
     */
    fun assertable(operand: IrType, target: IrType, sets: GoMethodSets): Boolean {
        if (!TypeMapper.isInterface(target) || TypeMapper.isGoAny(target)) return true
        if (!TypeMapper.isInterface(operand) || TypeMapper.isGoAny(operand)) return true
        val from = classOf(operand.makeNotNull()) ?: return false
        val to = classOf(target.makeNotNull()) ?: return false
        return (from.typeParameters.isEmpty() && isSubclass(to, from)) || (to.typeParameters.isEmpty() && isSubclass(from, to)) || sets.compatible(from, to)
    }

    private fun classOf(t: IrType): IrClass? = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner

    /**
     * P-409 (Q841): whether [e] (`is`, `!is`, `as`, `as?`, or the smart cast after one of them) tests a value that may hold a `GoError` for a Go interface: the
     * operand's static type is `Any`, `Throwable` or `Exception` (nullable or not; the classes that a `GoError` is), the target a non-generic interface of a
     * binding stub (nullable or not). Its Go is rt's `IsGo` / `IsGoV` / `AsGo` / `AsGoOrNil` (`IsGoOrNil` / `AsGoOrNilCast` for `I?`), which test the value
     * first (a Kotlin exception class may implement a Go interface) and then the Go error inside a GoError, so a caught `net.Error` is one and the smart cast
     * is that Go error. P-649 (Q1055): so may a value of a type parameter whose bounds a `GoError` satisfies (`T`, `T : Throwable`, nullable or not; its operand is
     * `rt.Erase(x)`). No assertion of the site ([candidate]) and no case of a type switch (WhenLowering makes such a `when` a chain). An operand typed
     * `GoError` is not one (reported by IrToGo with the `e.err` hint), nor a Kotlin interface or class target. IR only.
     */
    fun unwrapsGoError(e: IrTypeOperatorCall): Boolean {
        when (e.operator) {
            IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST, IrTypeOperator.IMPLICIT_CAST -> {}
            else -> return false
        }
        val operand = e.argument.type as? IrSimpleType ?: return false
        if (!mayHoldGoError(operand, HashSet())) return false
        val c = (e.typeOperand as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        return GoStub.isStubClass(c) && GoStub.isInterface(c) && c.typeParameters.isEmpty()
    }

    /** True when a value of the type [t] may be a `GoError`: one of [GO_ERROR_HOLDERS], or a type parameter all of whose bounds may hold one (or are `GoError` itself). */
    private fun mayHoldGoError(t: IrType, seen: MutableSet<IrTypeParameter>): Boolean {
        val p = (t as? IrSimpleType)?.classifier?.owner as? IrTypeParameter ?: return t.classFqName?.asString() in GO_ERROR_HOLDERS
        return !seen.add(p) || p.superTypes.all { it.classFqName?.asString() == "kotlin.GoError" || mayHoldGoError(it, seen) }
    }

    /** P-409: the classes whose values may be a `GoError` (a subclass of `Exception`), see [unwrapsGoError]. */
    private val GO_ERROR_HOLDERS = setOf("kotlin.Any", "kotlin.Throwable", "kotlin.Exception")

    /** A test (`is`, `!is`) among the [candidate]s: no effect, cannot throw. */
    fun isTest(e: IrTypeOperatorCall): Boolean = e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF

    /** The operand kinds whose Go value has the Go type of their Kotlin type (an implicit cast may stand for a value of another Go type). */
    private fun goInterfaceValue(x: IrExpression): Boolean = when (x) {
        is IrGetValue -> when (val v = x.symbol.owner) {
            is IrVariable -> !v.isLateinit
            is IrValueParameter -> v.kind == IrParameterKind.Regular
            else -> false
        }
        is IrCall, is IrGetField -> true
        else -> false
    }

    /** The class of [t] when it is a Go interface of the program or of a Go binding stub, without type arguments; null otherwise. */
    private fun ifaceClass(t: IrType): IrClass? {
        val s = t as? IrSimpleType ?: return null
        if (s.arguments.isNotEmpty()) return null
        val c = s.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        if (c.typeParameters.isNotEmpty() || c.isValue || c.isInner || c.isExpect) return null
        if (GoStub.isStubClass(c)) return c.takeIf { GoStub.isInterface(it) }
        if (c.isExternal) return null
        val fq = c.kotlinFqName.asString()
        if (fq.startsWith("kotlin.") || fq.startsWith("kotlinx.")) return null
        return c.takeIf { it.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(it) }
    }

    private fun isSubclass(c: IrClass, ancestor: IrClass): Boolean =
        c == ancestor || c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, ancestor) } == true }
}

/**
 * P-384: the Go method sets of the Go interfaces of classes of the program (an interface, an open / abstract / sealed class) and of binding stub interfaces, as far as
 * an assertion between two of them needs: [compatible] is false when both have a method of the same Go name whose Go signatures differ, which `go vet`
 * (ifaceassert) reports as an impossible type assertion, or may differ. The set of a class is what its Go interface declares and embeds (ClassCodegen
 * `declareInterface` and the interface of an open class): its marker method (`IsNode_()`, P-354), its own members by their Go names ([goName], after mangling
 * and D22, the twin `Write_` of a Go method, P-345), and the sets of its supertypes; a stub interface has the Go names of its stub methods. A member counts
 * whatever its visibility (a superset only makes the answer more cautious).
 *
 * Signatures: the same declaration of a non-generic class is the same Go method; two declarations of the program are compared by the Go types of their
 * signatures ([signature], what the interface declares); markers all have `()`. Anything else of the same name (a stub method next to another declaration, a
 * member of a generic interface, a generic member) counts as a conflict. A class whose set is not known (a Kotlin supertype other than `Any`, such as
 * `Iterable` or `Throwable` whose Go methods come from rt; a generic class, whose star-projected form has methods of its own; a class without a Go type; a
 * stub member that is no Go interface method) is compatible with nothing. The answer is a boolean of the sets; maps are only looked up, so the output does
 * not depend on their order.
 */
class GoMethodSets(
    /** Whether the class of the program has a Go type: the other arguments know its members. */
    private val named: (IrClass) -> Boolean,
    private val goName: (IrSimpleFunction) -> String?,
    private val marker: (IrClass) -> String,
    private val signature: (IrSimpleFunction) -> Signature,
) {
    /** A method of a Go interface: the marker of an interface, or the Go method of a declaration ([stub] for a binding stub, [generic] when its class or itself has type parameters). */
    private sealed interface Member
    private object Marker : Member
    private class Fn(val f: IrSimpleFunction, val stub: Boolean, val generic: Boolean) : Member

    private val sets = HashMap<IrClass, Map<String, List<Member>>?>() // lookups only
    private val signatures = HashMap<IrSimpleFunction, List<Any>>() // lookups only

    /** False when the Go interfaces of [a] and [b] have a method of the same Go name whose signatures differ (or may differ, or a set is unknown). */
    fun compatible(a: IrClass, b: IrClass): Boolean {
        val sa = set(a) ?: return false
        val sb = set(b) ?: return false
        for ((name, ma) in sa) {
            val mb = sb[name] ?: continue
            if (ma.any { x -> mb.any { y -> !same(x, y) } }) return false
        }
        return true
    }

    private fun same(x: Member, y: Member): Boolean = when {
        x is Marker && y is Marker -> true
        x !is Fn || y !is Fn -> false
        x.generic || y.generic -> false
        x.f === y.f -> true
        x.stub || y.stub -> false
        else -> signatureTypes(x.f) == signatureTypes(y.f)
    }

    /** The Go types of [f]'s signature, without the parameter names (Go's identity of signatures ignores them). */
    private fun signatureTypes(f: IrSimpleFunction): List<Any> = signatures.getOrPut(f) {
        val s = signature(f)
        listOf(s.params.map { it.type }, s.results.map { it.type }, s.variadic)
    }

    private fun set(c: IrClass): Map<String, List<Member>>? {
        if (c in sets) return sets[c]
        val out = LinkedHashMap<String, MutableList<Member>>()
        val known = collect(c, out, HashSet())
        return (if (known) out else null).also { sets[c] = it }
    }

    /** Adds the Go methods of the Go interface of [k] to [out]; false when they are not known. */
    private fun collect(k: IrClass, out: MutableMap<String, MutableList<Member>>, seen: MutableSet<IrClass>): Boolean {
        if (!seen.add(k)) return true
        fun add(name: String, m: Member) { out.getOrPut(name) { ArrayList() } += m }
        val fq = k.kotlinFqName.asString()
        if (fq == "kotlin.Any") return true
        if (GoStub.isStubClass(k)) {
            if (!GoStub.isInterface(k)) return false
            val generic = k.typeParameters.isNotEmpty()
            for (d in k.declarations) {
                val f = d as? IrSimpleFunction ?: continue
                if (f.isFakeOverride) continue
                val stub = GoStub.of(f) ?: return false
                if (stub.recv != "interface" || stub.name.isEmpty()) return false
                add(stub.name, Fn(f, stub = true, generic = generic || f.typeParameters.isNotEmpty()))
            }
        } else {
            if (k.isExternal || fq.startsWith("kotlin.") || fq.startsWith("kotlinx.") || !named(k)) return false
            if (k.kind != ClassKind.INTERFACE && !TypeMapper.isOpenClass(k)) return false
            // the interface of a generic open class has the methods of its star-projected form too (`GetAny`, Q113)
            if (k.kind != ClassKind.INTERFACE && k.typeParameters.isNotEmpty()) return false
            val generic = k.typeParameters.isNotEmpty()
            add(marker(k), Marker)
            // a member without a Go name is no Go method (ClassCodegen names every method it declares by [goName])
            fun member(f: IrSimpleFunction) {
                val name = goName(f) ?: return
                add(name, Fn(f, stub = false, generic = generic || f.typeParameters.isNotEmpty()))
            }
            for (d in k.declarations) when (d) {
                is IrSimpleFunction -> if (!d.isFakeOverride) member(d)
                    // P-345: the twin of a Go method that a Kotlin interface inherits is a method of its own
                    else if (k.kind == ClassKind.INTERFACE && GoImplements.declaresTwin(d)) member(d)
                is IrProperty -> if (!d.isFakeOverride) for (a in listOfNotNull(d.getter, d.setter)) member(a)
                else -> {}
            }
        }
        for (t in k.superTypes) {
            val s = t.classOrNull?.takeIf { it.isBound }?.owner ?: return false
            if (!collect(s, out, seen)) return false
        }
        return true
    }
}
