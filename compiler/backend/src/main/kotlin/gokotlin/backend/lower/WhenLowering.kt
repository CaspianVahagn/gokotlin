package gokotlin.backend.lower

import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoClassCast
import gokotlin.backend.codegen.InterfaceSites
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * S1-03: picks the Go shape of every `when` that has a subject (spec 03-core-language.md#when-s1-03). IR from fir2ir is
 * `{ val subject = e; when { subject == 1 -> ..; subject == 2 || subject == 3 -> ..; else -> .. } }`.
 *
 * - Subject temporary (Q41): a compiler temporary that only copies a variable or parameter is removed, the conditions read the
 *   variable itself; this needs all conditions to be pure (a call in a condition could change a `var` subject).
 * - Strategy, decided on the conditions:
 *   - every branch is `subject == constant` (or an `||` of those) and the subject is an integer type, `Char`, `String` or
 *     `Boolean` -> origin [GoktOrigins.SWITCH], printed as `switch subject { case a, b: ... default: ... }`. Duplicate constants are
 *     removed (Kotlin: the first match wins, Go: duplicate cases do not compile), a branch left without constants disappears.
 *     `Float`/`Double` subjects keep the `if` chain (NaN, `-0.0`).
 *   - every branch is `subject is T` -> [GoktOrigins.TYPE_SWITCH] (skeleton, classes arrive with S3-08); not when one tests a Go interface on a subject that may
 *     hold a GoError ([InterfaceSites.unwrapsGoError], P-409).
 *   - anything else (ranges, mixed conditions, no subject) stays an `if`/`else if` chain. A subject that is not a plain read stays
 *     a temporary `_t<n>` that the expression lowering emits before the chain.
 * - An enum subject whose branches are all `subject == ENTRY` is a `switch` too (S3-04); see [exhaustiveEnum] for the synthetic `else` of an exhaustive one.
 * Runs before the expression lowering, which keeps the origin when it rebuilds the `when`.
 */
class WhenLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val kit = IrKit(ctx)
        for (file in module.files) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitBlock(expression: IrBlock): IrExpression {
                expression.transformChildrenVoid(this)
                return if (expression.origin == IrStatementOrigin.WHEN) subjectWhen(expression, kit) ?: expression else expression
            }
        })
    }

    private fun subjectWhen(block: IrBlock, kit: IrKit): IrExpression? {
        val st = block.statements
        val subject = st.getOrNull(0) as? IrVariable ?: return null
        val w = st.getOrNull(1) as? IrWhen ?: return null
        if (st.size != 2) return null
        narrow(subject, w)

        val strategy = strategy(w, subject)
        if (strategy == Strategy.SWITCH) dedupe(w, kit)
        if (strategy == Strategy.SWITCH && (TypeMapper.isEnumClass(subject.type) || TypeMapper.fqName(subject.type) == "kotlin.Boolean")) exhaustiveEnum(w, subject)
        if (strategy == Strategy.TYPE_SWITCH) exhaustiveSealed(w, subject)
        if (strategy != Strategy.CHAIN) w.origin = if (strategy == Strategy.SWITCH) GoktOrigins.SWITCH else GoktOrigins.TYPE_SWITCH

        val init = subject.initializer
        val removable = subject.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && init is IrGetValue && (isPlainRead(init) || readsFirst(w, subject.symbol)) &&
            w.branches.all { kit.isPure(it.condition) }
        if (!removable) return null
        replaceReads(w, subject.symbol, init)
        return w
    }

    /**
     * P-448: `when (n)` of an inlined parameter `n: Int?` that was given an `Int`: the subject is that `Int`, not a box (`switch n { case 1: }`, not `rt.EqVal(n, 1)` of an
     * `int`). The initializer of the subject is a read of the argument by then ([ReturnableBlocks]), its type is the subject's.
     */
    private fun narrow(subject: IrVariable, w: IrWhen) {
        val given = (subject.initializer as? IrGetValue)?.type ?: return
        if (subject.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || subject.isVar || given.isMarkedNullable() || !subject.type.isMarkedNullable()) return
        if (given.classOrNull == null || given.classOrNull != subject.type.classOrNull) return
        subject.type = given
        w.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == subject.symbol) expression.type = given }
        }, null)
    }

    private enum class Strategy { SWITCH, TYPE_SWITCH, CHAIN }

    private fun strategy(w: IrWhen, subject: IrVariable): Strategy {
        val conds = w.branches.filter { !isElse(it) }.map { it.condition }
        if (conds.isEmpty()) return Strategy.CHAIN
        val subjectFq = TypeMapper.fqName(subject.type)
        if ((subjectFq in SWITCHABLE || TypeMapper.isEnumClass(subject.type)) && conds.all { equalities(it, subject) != null }) {
            // constants must have the subject's type (a Byte subject compared with an Int constant is not a plain Go case)
            if (conds.all { c -> equalities(c, subject)!!.all { TypeMapper.fqName(it.type) == subjectFq } }) return Strategy.SWITCH
        }
        if (conds.all { typeTests(it, subject) }) return Strategy.TYPE_SWITCH
        return Strategy.CHAIN
    }

    /**
     * `when (color) { RED -> ..; GREEN -> ..; BLUE -> .. }` that covers every entry comes with a synthetic `else -> noWhenBranchMatchedException()`
     * (Q43). It is dead: it goes away (a `switch` needs no default); when the `when` is a value, the last branch becomes the `else`, so that
     * Go sees a switch that always returns or assigns (a `switch` without `default` is not a terminating statement). A `Boolean` subject with a `true`
     * and a `false` branch is the same (P-261). A `when` that is exhaustive only through an entry an earlier `return` ruled out (GK-104) keeps the
     * synthetic `else`: IrToGo makes it `default: panic(rt.NewNoWhenBranchMatchedException(nil, nil))`.
     */
    private fun exhaustiveEnum(w: IrWhen, subject: IrVariable) {
        val last = w.branches.lastOrNull() ?: return
        val result = last.result as? IrCall ?: return
        if (!isElse(last) || result.symbol.owner.name.asString() != "noWhenBranchMatchedException") return
        val entries: List<Any> = if (TypeMapper.fqName(subject.type) == "kotlin.Boolean") listOf(true, false)
            else (subject.type as? IrSimpleType)?.classOrNull?.owner?.declarations?.filterIsInstance<IrEnumEntry>()?.map { it.symbol } ?: return
        val covered = w.branches.filter { !isElse(it) }.flatMap { equalities(it.condition, subject).orEmpty() }.map { constKey(it) }.toSet()
        if (!covered.containsAll(entries)) return
        w.branches.removeAt(w.branches.size - 1)
        val tail = w.branches.lastOrNull() ?: return
        val cond = tail.condition
        if (!TypeMapper.isUnit(w.type)) tail.condition = IrConstImpl(cond.startOffset, cond.endOffset, cond.type, IrConstKind.Boolean, true)
    }

    /**
     * A `when` over a sealed type whose branches name every subtype comes with the synthetic `else -> noWhenBranchMatchedException()` too (S3-07):
     * it is dead, and a type switch needs no default. A default that Go needs at the end of a function is added by IrToGo, not here. One that is
     * exhaustive only through a subtype an earlier `return` ruled out (`if (s is Dot) return`, GK-104) keeps it, see [exhaustiveEnum].
     */
    private fun exhaustiveSealed(w: IrWhen, subject: IrVariable) {
        val last = w.branches.lastOrNull() ?: return
        val result = last.result as? IrCall ?: return
        if (!isElse(last) || result.symbol.owner.name.asString() != "noWhenBranchMatchedException") return
        val sealed = (subject.type as? IrSimpleType)?.classOrNull?.owner ?: return
        if (sealed.modality != Modality.SEALED) return
        val covered = HashSet<IrClass>()
        for (b in w.branches) if (!isElse(b)) testedClasses(b.condition, covered)
        if (covers(sealed, covered)) w.branches.removeAt(w.branches.size - 1)
    }

    /** True when every direct subtype of the sealed [c] is covered, a sealed subtype by its own subtypes (S3-07). */
    private fun covers(c: IrClass, covered: Set<IrClass>): Boolean =
        c in covered || (c.modality == Modality.SEALED && c.sealedSubclasses.isNotEmpty() && c.sealedSubclasses.all { covers(it.owner, covered) })

    /** The classes that the type tests (and object tests, [typeTests]) of the condition [c] name. */
    private fun testedClasses(c: IrExpression, out: MutableSet<IrClass>) {
        if (c is IrWhen && c.origin == IrStatementOrigin.OROR && c.branches.size == 2) {
            testedClasses(c.branches[0].condition, out)
            testedClasses(c.branches[1].result, out)
            return
        }
        val cls = when (c) {
            is IrTypeOperatorCall -> c.typeOperand.classOrNull?.owner
            is IrCall -> (c.arguments.getOrNull(1) as? IrGetObjectValue)?.symbol?.owner
            else -> null
        }
        cls?.let { out += it }
    }

    private fun isElse(b: IrBranch) = b is IrElseBranch || (b.condition as? IrConst)?.value == true

    /** The constants of `subject == c1 || subject == c2 ...`, or null when [c] has any other shape. */
    private fun equalities(c: IrExpression, subject: IrVariable): List<IrExpression>? {
        if (c is IrWhen && c.origin == IrStatementOrigin.OROR && c.branches.size == 2) {
            val l = equalities(c.branches[0].condition, subject) ?: return null
            val r = equalities(c.branches[1].result, subject) ?: return null
            return l + r
        }
        if (c !is IrCall || c.origin != IrStatementOrigin.EQEQ || c.arguments.size != 2) return null
        val s = c.arguments[0] as? IrGetValue ?: return null
        val k = c.arguments[1]
        val constant = (k is IrConst && k.value != null) || k is IrGetEnumValue
        return if (s.symbol == subject.symbol && constant) listOf(k) else null
    }

    /**
     * `subject is T`, or `subject == Obj` of an object subtype (S3-07: the object is one instance, so the test is the type; an object that declares
     * its own equals keeps the comparison).
     */
    private fun typeTests(c: IrExpression, subject: IrVariable): Boolean {
        if (c is IrWhen && c.origin == IrStatementOrigin.OROR && c.branches.size == 2) return typeTests(c.branches[0].condition, subject) && typeTests(c.branches[1].result, subject)
        if (c is IrCall && c.origin == IrStatementOrigin.EQEQ && c.arguments.size == 2) {
            val obj = (c.arguments[1] as? IrGetObjectValue)?.takeIf { !TypeMapper.isUnit(it.type) }?.symbol?.owner ?: return false // `Unit` is no pointer in Go (P-662)
            return (c.arguments[0] as? IrGetValue)?.symbol == subject.symbol && obj.declarations.none { it is IrSimpleFunction && !it.isFakeOverride && it.origin != IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER && it.name.asString() == "equals" }
        }
        // P-409: a Go interface test of a subject that may hold a GoError also tests the Go error inside it (`rt.IsGoV`), which no case of a type switch does: a chain
        // P-680: `is Any` of a list, an array or another subject that is no Go interface has no case of a type switch either
        return c is IrTypeOperatorCall && c.operator == IrTypeOperator.INSTANCEOF && (c.argument as? IrGetValue)?.symbol == subject.symbol && !InterfaceSites.unwrapsGoError(c) &&
            (!TypeMapper.isAny(c.typeOperand.makeNotNull()) || TypeMapper.isGoAny(subject.type) || TypeMapper.isInterface(subject.type) || FuncTypes.isFunctionType(subject.type)) &&
            GoClassCast.of(c) == null // P-540: a Go class is no interface value, the test is a constant or a nil check
    }

    /** First match wins: later repetitions of a constant are dropped; a branch without constants left is unreachable and removed. */
    private fun dedupe(w: IrWhen, kit: IrKit) {
        val seen = HashSet<Any?>()
        val kept = ArrayList<IrBranch>()
        for (b in w.branches) {
            if (isElse(b)) { kept += b; continue }
            val subject = subjectOf(b.condition)!!
            val fresh = equalities(b.condition, subject)!!.filter { seen.add(constKey(it)) }
            if (fresh.isEmpty()) continue
            kept += if (fresh.size == equalities(b.condition, subject)!!.size) b
            else IrBranchImpl(b.startOffset, b.endOffset, orOf(fresh, subject, kit), b.result)
        }
        if (kept.size != w.branches.size || kept.zip(w.branches).any { it.first !== it.second }) {
            w.branches.clear()
            w.branches += kept
        }
    }

    private fun subjectOf(c: IrExpression): IrVariable? = when {
        c is IrWhen -> subjectOf(c.branches[0].condition)
        c is IrCall -> ((c.arguments[0] as? IrGetValue)?.symbol?.owner as? IrVariable)
        else -> null
    }

    /** What makes two case constants the same: the value of a literal, the entry of an enum constant. */
    private fun constKey(e: IrExpression): Any? = if (e is IrConst) e.value else (e as IrGetEnumValue).symbol

    private fun orOf(consts: List<IrExpression>, subject: IrVariable, kit: IrKit): IrExpression {
        fun eq(k: IrExpression): IrExpression {
            val call = IrCallImpl(k.startOffset, k.endOffset, kit.booleanType, kit.eqeq, 0, IrStatementOrigin.EQEQ, null)
            call.arguments[0] = kit.read(subject, k)
            call.arguments[1] = k
            return call
        }
        return consts.drop(1).fold(eq(consts[0])) { acc, k -> kit.or(acc, eq(k), k) }
    }

    /** True when the first condition of [w] reads [subject], so that a `lateinit` local in its place is read (and throws) as the subject is (P-666). */
    private fun readsFirst(w: IrWhen, subject: IrValueSymbol): Boolean {
        var read = false
        w.branches.first().condition.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!read) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == subject) read = true }
        }, null)
        return read
    }

    private fun replaceReads(root: IrElement, from: IrValueSymbol, to: IrGetValue) {
        root.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol == from) expression.symbol = to.symbol
            }
        }, null)
    }

    private companion object {
        val SWITCHABLE = setOf("kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.Char", "kotlin.String", "kotlin.Boolean")
    }
}
