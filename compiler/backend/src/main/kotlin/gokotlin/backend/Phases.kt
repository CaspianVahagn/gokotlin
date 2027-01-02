package gokotlin.backend

import gokotlin.backend.lower.ContextParameterLowering
import gokotlin.backend.lower.CheckedEmitLowering
import gokotlin.backend.lower.ClassLowering
import gokotlin.backend.lower.CompanionStarts
import gokotlin.backend.lower.CompanionReceivers
import gokotlin.backend.lower.ConstructorStarts
import gokotlin.backend.lower.CompanionValueLowering
import gokotlin.backend.lower.AddressedValues
import gokotlin.backend.lower.CollectionBounds
import gokotlin.backend.lower.CollectionChainFusion
import gokotlin.backend.lower.DataClassLowering
import gokotlin.backend.lower.DestructuringLowering
import gokotlin.backend.lower.DelegationLowering
import gokotlin.backend.lower.DefaultArgsLowering
import gokotlin.backend.lower.DelegatedMemberLowering
import gokotlin.backend.lower.ExpressionToStatementLowering
import gokotlin.backend.lower.EntryStarts
import gokotlin.backend.lower.LateStarts
import gokotlin.backend.lower.BoundArguments
import gokotlin.backend.lower.CovariantIteratorLowering
import gokotlin.backend.lower.NothingOverrideLowering
import gokotlin.backend.lower.ForLoopsLowering
import gokotlin.backend.lower.MixedRangeLowering
import gokotlin.backend.lower.FormatLowering
import gokotlin.backend.lower.FreshCollectionTypes
import gokotlin.backend.lower.GoMultiResultLowering
import gokotlin.backend.lower.GoOverloadsLowering
import gokotlin.backend.lower.GoPackageQualifierLowering
import gokotlin.backend.lower.GoPointerReceiverLowering
import gokotlin.backend.lower.GoSliceFieldLowering
import gokotlin.backend.lower.IntrinsicLowering
import gokotlin.backend.lower.LogicalStatements
import gokotlin.backend.lower.UnreadTemporaries
import gokotlin.backend.lower.DroppedReceiveLowering
import gokotlin.backend.lower.InlineAccessLowering
import gokotlin.backend.lower.HashOnceLowering
import gokotlin.backend.lower.InlinePhase
import gokotlin.backend.lower.LiveMapEntries
import gokotlin.backend.lower.LiveSequenceEntries
import gokotlin.backend.lower.InlinedObjectLowering
import gokotlin.backend.lower.InlinedConstantConditions
import gokotlin.backend.lower.WiderElementLowering
import gokotlin.backend.lower.LocalClassLowering
import gokotlin.backend.lower.LocalObjectLowering
import gokotlin.backend.lower.MapViewLowering
import gokotlin.backend.lower.NumberReceiverLowering
import gokotlin.backend.lower.NarrowEqualityLowering
import gokotlin.backend.lower.NestedClassLowering
import gokotlin.backend.lower.NarrowedThrowableLowering
import gokotlin.backend.lower.NothingElements
import gokotlin.backend.lower.NewElementLowering
import gokotlin.backend.lower.NotNullTypes
import gokotlin.backend.lower.ReturnableBlocks
import gokotlin.backend.lower.PropertyReferenceLowering
import gokotlin.backend.lower.RangeBoundTemps
import gokotlin.backend.lower.ArrayVariables
import gokotlin.backend.lower.CharSequenceTemporaries
import gokotlin.backend.lower.BoundReferenceLowering
import gokotlin.backend.lower.ClosedRangeLowering
import gokotlin.backend.lower.RandomDefaultLowering
import gokotlin.backend.lower.RangeContainsLowering
import gokotlin.backend.lower.EqualsOrderLowering
import gokotlin.backend.lower.NullEqualsLowering
import gokotlin.backend.lower.NullablePlusLowering
import gokotlin.backend.lower.ResultTypeArguments
import gokotlin.backend.lower.NullableRangeLowering
import gokotlin.backend.lower.RangeCastLowering
import gokotlin.backend.lower.RangeValueLowering
import gokotlin.backend.lower.RegexLowering
import gokotlin.backend.lower.SingleUseTemporaries
import gokotlin.backend.lower.SmartCastReads
import gokotlin.backend.lower.SpreadLiterals
import gokotlin.backend.lower.SelectValueLowering
import gokotlin.backend.lower.CollectionOperandLowering
import gokotlin.backend.lower.SequenceScopeLowering
import gokotlin.backend.lower.TailCallMarks
import gokotlin.backend.lower.TestLowering
import gokotlin.backend.lower.UnitElvisLowering
import gokotlin.backend.lower.UnitLocalsLowering
import gokotlin.backend.lower.ValueClassTemporaries
import gokotlin.backend.lower.WhenLowering
import gokotlin.backend.lower.InterfaceUses
import gokotlin.backend.lower.WiderClassArguments
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment

/** Everything a lowering may need besides the module itself. */
class GoktContext(
    val irBuiltIns: IrBuiltIns,
    val diagnostics: GoktDiagnostics,
    /** P-198d: set for a library-mode compile; [gokotlin.backend.lower.DefaultArgsLowering] resolves its demand and makes the demanded P-230 helpers. */
    val library: LibraryMode? = null,
) {
    /** P-483: what the other selections of a program with `@file:GoBuild` files need from the files of this one. */
    var variantDemand: VariantDemand? = null

    /**
     * The constants that a pass put in inlined bodies: [gokotlin.backend.lower.RangeValueLowering] for `isEmpty()` (P-497), the first [InlinedConstantConditions] for type tests
     * (P-663). The second [InlinedConstantConditions] drops the branches they decide. Lookups only.
     */
    val decidedInInlinedBody: MutableSet<org.jetbrains.kotlin.ir.expressions.IrExpression> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** P-716: the classes of the program that write their own `equals`, and their supertypes ([gokotlin.backend.lower.NullEqualsLowering]). Lookups only. */
    val ownEquals: MutableSet<org.jetbrains.kotlin.ir.declarations.IrClass> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** P-704: the classes of the program whose `equals` may do something, or be true, for a null argument, and their supertypes ([gokotlin.backend.lower.NullEqualsLowering]). Lookups only. */
    val nullEquals: MutableSet<org.jetbrains.kotlin.ir.declarations.IrClass> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** P-712: those classes themselves, in the order of the files, for the header of a library and the other selections of the program. */
    val nullEqualsClasses: MutableList<org.jetbrains.kotlin.ir.declarations.IrClass> = ArrayList()

    /** P-775: by a declaration, its type parameters that are cast to their collection bound ([gokotlin.backend.lower.CollectionBounds]), for the header of a library. Lookups only. */
    val boundCasts: MutableMap<org.jetbrains.kotlin.ir.declarations.IrDeclaration, MutableList<String>> = java.util.IdentityHashMap()

    /** P-710: by a file, its functions that catch an exception of an `emit` that they run ([gokotlin.backend.lower.CheckedEmitLowering]). Lookups only. */
    val catchingFunctions: MutableMap<org.jetbrains.kotlin.ir.declarations.IrFile, List<String>> = HashMap()

    /** P-693: what the `toString`, `equals`, `hashCode` and `compareTo` of the program and of its library headers do besides giving their result; set by [ExpressionToStatementLowering]. */
    var memberEffects: gokotlin.backend.lower.MemberEffects = gokotlin.backend.lower.MemberEffects.NONE
        internal set

    /** P-784: the files whose interfaces [gokotlin.backend.lower.InterfaceUses] decides about: those of a program with a `main` that is no export, without its libraries. Empty: every interface is used. */
    var programFiles: Set<String> = emptySet()

    /** P-784: the generic interfaces of the program that are never used as a type. Lookups only. */
    val unusedInterfaces: MutableSet<org.jetbrains.kotlin.ir.declarations.IrClass> = HashSet()

    /** P-784: the names of the interfaces that are, for the other selections of the program. */
    val usedInterfaces: MutableSet<String> = java.util.TreeSet()

    /** P-784: the place of the first use of a class as a type, `Main.kt:7`, for a message. Lookups only. */
    val interfaceUses: MutableMap<org.jetbrains.kotlin.ir.declarations.IrClass, String> = HashMap()

    /** P-453: there is an external test package and `internal` is not exported ([ExternalTests.apply]). */
    var internalUnexported = false

    /**
     * P-198b: the helper function of a default argument (P-230, [gokotlin.backend.lower.DefaultArgHelpers]) by the parameter whose default it evaluates, for the Go names of a
     * library header. Lookups only; it lives as long as the compile.
     */
    val defaultHelpers: MutableMap<org.jetbrains.kotlin.ir.declarations.IrValueParameter, org.jetbrains.kotlin.ir.declarations.IrSimpleFunction> = HashMap()

    /** P-826: the private functions that got an accessor in this compile ([VariantDemand.inlineAccess]). */
    val inlineAccess: MutableSet<String> = java.util.TreeSet()
}

/** One IR -> IR transformation of the gokotlin pipeline (spec 01-pipeline.md#lowering-order). */
fun interface GoktLowering {
    fun lower(module: IrModuleFragment, ctx: GoktContext)
}

/**
 * The ordered lowering list. Holds the passes implemented so far; later tickets insert in the order of the spec's
 * "Lowering order" diagram (inline S2-01, default args S1-06, local functions S1-07,
 * templates S1-05, classes S3, try/catch S4). Naming (S1-10) is no lowering: `codegen.GoNaming` computes every Go name from the lowered IR just before code generation. Reordering is allowed and must be recorded here.
 *
 * Context parameters (P-810, ADR-0070): [ContextParameterLowering] is the very first pass: no pass after it, and nothing in the code generation, knows a parameter of the kind `Context`.
 * Interfaces that are never used as a type (P-784): [InterfaceUses] next, it changes nothing and reads the program as it is written.
 * Tail calls (P-807): [TailCallMarks] after it marks the calls that Kotlin counts as tail calls of their `tailrec` function, before any pass changes what is around a call and before the inliners
 * bring in calls that are none in the source; the calls stay calls for all passes, `codegen.TailLoop` writes the loop.
 * Constructor calls whose class starts after the arguments (P-884): [LateStarts] marks them, before the inliners too, for [ConstructorStarts].
 * Named arguments in another order on a companion (P-887): [CompanionReceivers] then takes the companion out of the temporary that fir2ir keeps the receiver in, before [EntryStarts] looks for what starts a class.
 * Entries that start the companion of their enum class (P-886): [EntryStarts] after it, before everything that moves or copies an expression: the inliners write an entry where the parameter is read.
 * Go package qualifiers (P-295, ADR-0051): [GoPackageQualifierLowering] runs before what looks at calls; `sha256.new()` on the stub's `package` object is the call of the top-level `new` from then on.
 * Delegated members (P-584): [DelegatedMemberLowering] next, before anything asks for the Go name of a member.
 * Callable references (P-422, P-644, P-661): [PropertyReferenceLowering] and [BoundReferenceLowering], before every inliner: a reference that is no Go function or method value is the lambda it stands for.
 * `+` of a `String?` (P-725): [NullablePlusLowering] after them turns the call into a string template, before any inliner.
 * Covariant `Result` (P-733): [ResultTypeArguments] after it gives a `Result.success` the type argument of the place it goes to.
 * Arrays under a wider type (P-784): [ArrayVariables] gives a local `val a: Array<out Shape> = squares` the type of the array it is another name of, before [WiderClassArguments] asks what goes where, and
 * once more after [ReturnableBlocks] for the parameters of the inlined functions and the lists that their bodies make of the array. Not after the first [InlinePhase] already: a stdlib call that is still to be inlined would lose the type of its result. Both runs give the arrays of functions with the result `Unit` their Go type ([gokotlin.backend.codegen.UnitMembers]): the first so that an `arrayOf({ .. })` for them is made as one.
 * Covariant classes of the program (P-781) and arrays (P-784): [WiderClassArguments] after it makes a `Box(Sq(2))` that goes where a `Box<Shape>` is expected a `Box<Shape>(Sq(2))`, an `arrayOf(Sq(2))` for an `Array<out Shape>` an `arrayOf<Shape>(Sq(2))`.
 * Local classes (P-317): [LocalClassLowering] lifts a class declared in a function that captures nothing to its file, before any inliner, so a class in a lambda of an inline function stays one class (no copy per inlined body) and the types that name it stay valid.
 * [InlinedObjectLowering] (P-580) after it: an anonymous object in a lambda of an inline call whose type is inferred into the types around the lambda is one class of the file too.
 * Smart casts (P-778): [SmartCastReads] runs before every inliner, on what the program wrote: a `var q: Pair<String, Int?>` that Kotlin reads as the `Pair<String, Int>` it was given is
 * read as the variable it is, `q.second` as `*q.Second`.
 *
 * [UnitElvisLowering] (P-545), before every inliner: a discarded `x?.let { f() } ?: g()` of a `Unit` call is an `if`.
 * [WiderElementLowering] (P-513), before every inliner: a lookup with a wider or nullable element becomes a test of the element and the member.
 * [LiveMapEntries] (P-630), before [ReturnableBlocks] makes the parts of an entry variables: the value of an entry read after a write in the lambda of a map function reads the map, also in an object of the lambda, which gives back the copy of the entry that [InlinedObjectLowering] passed to it (P-845).
 * [LiveSequenceEntries] (P-847), before [InlinedObjectLowering] and every inliner: the same for `m.asSequence().map { }` and the other chains, while each function of a `Sequence` is still a call with a lambda (a Go call or an inline function later), and before an object gets the entry as an argument.
 * [NothingElements] (P-832) after it, before every inliner too: the empty list of `xs.mapNotNull { null }` as the argument of a call is a list of the type of the parameter.
 * [MapViewLowering] (P-543) after it: `m.values.size` is `m.size`, `m.entries.first()` walks the map. A local `val w = xs.withIndex()` that is only walked is the view at each walk (P-815), before the inliners see it.
 * [NumberReceiverLowering] (P-542) after it: `30.m` of a `val Number.m get() = Meters(toDouble())` is `Meters(30.0)`.
 * `Regex` (P-515, ADR-0062): [RegexLowering] before the range pass checks constant patterns and writes `m.range` as `first..last`.
 * Ranges that may be null (P-673): [NullableRangeLowering] before it moves the null test of `xs?.indices` to the receiver at the uses it knows, so that the next passes see `xs.indices` (and `m.range`).
 * Ranges of two integer types (P-714): [MixedRangeLowering] before [RangeValueLowering] makes `1..n` with `n: Long` a range of `Long`.
 * A range as the operand of a cast (P-779): [RangeCastLowering] leaves out a cast to a supertype first.
 * Range values (P-440): [RangeValueLowering] follows, before any inliner: `r.first` / `r.last` / `r.step` / `r.isEmpty()` / `r.count()` of a local `val r = a..b` (or of a range written at the call) become the bound arithmetic and `for (i in r)` the range expression over the same bounds, while `count()` is still the call the user wrote and a `val` in an inline function is rewritten once, in the function itself; [RangeBoundTemps] right after [InlinedConstantConditions] turns the bound temporaries that no read needs (any more) into statements.
 * Collections as bounds (P-775): [CollectionBounds] right after the full inliner casts a value of a `T : List<X>` to its bound where a collection is expected.
 * [SequenceScopeLowering] (P-505), right after the inliner: `sequence { yield(x) }` and the suspend functions on `SequenceScope` become ordinary functions that stop when `yield` returns false.
 * [CheckedEmitLowering] (P-710) after it: the bodies of flows that may emit after a caught exception of `emit`, seen with the inlined functions in place and `return`s still returns.
 * [SelectValueLowering] (P-541) after it: the case lambdas of a `select` with a value store or return it.
 * Collection chains (P-142, ADR-0044): [CollectionChainFusion] runs first, before the inliner, while `xs.filter { }.map { }` is still the nested calls of the stdlib's
 * transforms; a chain whose lambdas pass its effect gate becomes one loop (fir2ir's `for` shape, the lambdas applied through `fusedApply`, which the inliner then splices in).
 * P-143 (ADR-0044 amendment): `InlinePhase(userOnly = true)` runs before it and inlines the program's own inline functions only, so the gate judges their bodies with the
 * arguments in place and a chain inside one is fused per call site with the caller's lambdas; the full [InlinePhase] after the fusion inlines the stdlib.
 * `sequence + collection` (P-857), `anys - ints`, `anys.removeAll(ints)` (P-873): [CollectionOperandLowering] between the two inliners: the `T` of an inlined function is the type of the call, and `asSequence()` is still to be inlined.
 * `distinct()` (P-869): [NewElementLowering] right after the full inliner, where the block of an inlined function still names it: an element with a `hashCode` of the program is asked once.
 * `getOrPut`, `groupBy`, `toSet`, `toMap` (P-876): [HashOnceLowering] beside it, for the same reason, for maps and sets that are an `rt.HashMap` / `rt.HashSet`.
 * `setOf(*xs)`, `mapOf(*pairs)` (P-871): [SpreadLiterals] between the two inliners for the same reason: it calls `toMutableSet` and `toMap`, which are still to be inlined.
 * Ranges (P-440, P-497): [RangeValueLowering] runs before the inliners on what the program wrote and again after [ReturnableBlocks] on what the stdlib's inlined functions read of a range (`(a..b).last()`).
 * Equality of `Short?` / `Byte?` (P-490): [NarrowEqualityLowering] takes the `toInt()` calls that fir2ir puts around the operands away, while the safe calls are still the blocks of fir2ir.
 * Exception members (P-706): [NarrowedThrowableLowering] after it gives a narrower override of `message` / `cause` the type of `Throwable`'s property and casts its calls.
 * Fresh collections (P-777): [FreshCollectionTypes] after [ReturnableBlocks], where the value of an inlined call is the last read of a local of its block, and before [SingleUseTemporaries], which asks for equal types: that local has the element types of the place that takes it.
 * `x!!` types (P-478): [NotNullTypes] right after the full inliner makes the type of `CHECK_NOT_NULL` non-null, before any pass asks whether a value needs a box.
 * `format` (P-504, ADR-0063): [FormatLowering] after [AddressedValues] (it asks which reads may move) turns the call into a string template or an `fmt.Sprintf` of basic values.
 * Addressed locals (P-476): [AddressedValues] right after the full inliner marks the locals and parameters whose address the program takes (`ptr(x)`, a pointer-receiver method of a Go value); every later pass that asks whether a read may move reads the mark.
 * Data classes (S3-02): [DataClassLowering] follows [ClassLowering]; its `componentN` calls become field reads. Nested classes (P-15): [NestedClassLowering] lifts them to the file level right after the inliner. Anonymous objects (S3-17): [LocalObjectLowering] right after the inliner (every inlined copy of an object is lifted), so the class lowerings see them as file-level classes. Delegation (S3-16): [DelegationLowering] reads a `by lazy` value through the Lazy (no property reference reaches the backend). Current order (S2-01 .. S1-06): the chain fusion ([CollectionChainFusion], P-142), the IR inliner ([InlinePhase], first after it: every later pass sees the inlined bodies, so a lambda
 * passed to `repeat` is already a counting loop for [ForLoopsLowering]), then [DestructuringLowering] (S3-27: `val (a, b) = 1 to "x"` reads the arguments, no pair is made; P-331: neither for a pair an inline function builds at its exits),
 * the variants of `@GoOverloads` functions ([GoOverloadsLowering], P-38: calls that omit the trailing defaults, which [DefaultArgsLowering] fills in), the start of a class in front of the arguments of its constructor and of the members of its companion ([ConstructorStarts], P-884, P-887: behind the inliners, whose temporaries come first, and before the defaults, which come after it), call-site default arguments ([DefaultArgsLowering], early so the later passes see complete
 * calls), then [InlineAccessLowering] (P-826: what an inlined body uses of the `private` declarations of another package; every call has all its arguments now, and the passes that move reads come later), then [ReturnableBlocks] (inlined-function blocks and their `return`s become plain blocks, a result temporary and, only where a return is not the last statement, a labeled loop;
 * P-390: after the default arguments, because the inliner also inlines the calls inside a default (`n: Int = xs.count { it > 0 }`, a private `inline fun`): a copy of the
 * default, and the body of a P-230 helper, still holds the inlined blocks, which are lowered there with the names of the function they landed in), a value-class temporary that is only read for its property is that property ([ValueClassTemporaries], P-327: the receiver of an inlined `Html.() -> Unit` DSL is the writer itself), the initializer of a compiler temporary that is read once goes where it is read when its value is the same there ([SingleUseTemporaries], P-473: before the passes that make temporaries for Go's order of evaluation, which see the expression as if the program had written it there), the receiver of a pointer-receiver method of a named non-struct Go type in a temporary ([GoPointerReceiverLowering], Q163), `@GoIntrinsic` arguments evaluated exactly once ([IntrinsicLowering], S2-06), `x in a..b` -> comparisons ([RangeContainsLowering]), subject-`when` strategy ([WhenLowering], needs
 * the comparisons to tell range branches from constant branches), counting `for` loops ([ForLoopsLowering]), then
 * the element conversions of Go slice fields ([GoSliceFieldLowering], P-443, before the intrinsics order their arguments),
 * which companions start at the first use of their class ([CompanionStarts], P-875: once, before the intrinsics ask and while a loop is still one over its range),
 * `kotlin.test` entry functions ([TestLowering], P-45: `@Test` functions get their `func TestX(t *testing.T)`), then
 * the triggers of companions used as values ([CompanionValueLowering], P-675),
 * `&&` / `||` whose value nobody reads as `if`s ([LogicalStatements], P-695),
 * expression-to-statement (S1-02), which must stay last (but for the next two) because it flattens the blocks the earlier passes leave behind, then [UnitLocalsLowering] (P-294: a local of type `Unit`, also a
 * result temporary of the previous pass, is no Go variable: its initializer is a statement, a read is `Unit`), then [GoMultiResultLowering] (S5-07: `val (a, b) = f()` of a Go function with several results is `a, b := f()`).
 * `try` / `catch` / `finally` and `throw` (S4-02) have no pass of their own either: [ExpressionToStatementLowering] gives a `try` expression its result temporary, and IrToGo makes the func literal with `defer` / `recover` and the flags of `return` / `break` / `continue` that leave it (ADR-0008); `FinallyBlocksLowering` of backend.common is not used (Q132).
 * Lambdas and local functions (S1-07/S1-08) need no pass of their own: the IR already has them in place (`IrFunctionExpression`,
 * local `IrSimpleFunction`, `return` with its target), `LocalDeclarationsLowering` / `SharedVariablesLowering` are deliberately not
 * run (Go closures capture by reference). **Constants (S0-09c):** no pass here may fold `Int` with 32-bit semantics, so neither `ConstEvaluationLowering` nor
 * `runConstOptimizations` runs, and Kotlin's feature `IntrinsicConstEvaluation` is off (P-514; the tripwire is `ConstEvaluationTableTest`: the functions that a `const val` may call); `const val`
 * values are made 64-bit in the bridge (`IntConstRewriter`, S0-09a) before fir2ir, and `IrToGo` prints an `Int`-typed `Long`-kind `IrConst` as a plain number. **P-150:** [InlinedConstantConditions] right after the inliner decides comparisons, `!`, `&&`, `||` whose constants came in through an inlined parameter (`xs.drop(1)`: no `if 1 < 0`) and drops the decided `when` branches; it compares as `Long` (never 32 bit), folds no arithmetic and leaves the user's own constant conditions alone. The expression pass lowers each literal as a function of its own; IrToGo prints the literals.
 */
object Phases {
    val lowerings: List<GoktLowering> = listOf(
        ContextParameterLowering(), InterfaceUses(), TailCallMarks(), LateStarts(), CompanionReceivers(), EntryStarts(), NothingOverrideLowering(), CovariantIteratorLowering(), NullEqualsLowering(), RandomDefaultLowering(), GoPackageQualifierLowering(), DelegatedMemberLowering(), PropertyReferenceLowering(), BoundReferenceLowering(), NullablePlusLowering(), ResultTypeArguments(), ArrayVariables(), WiderClassArguments(), LocalClassLowering(), LiveSequenceEntries(), InlinedObjectLowering(), SmartCastReads(), UnitElvisLowering(), WiderElementLowering(), NothingElements(), MapViewLowering(), NumberReceiverLowering(), RangeCastLowering(), NullableRangeLowering(), RegexLowering(), MixedRangeLowering(), RangeValueLowering(), InlinePhase(userOnly = true), SpreadLiterals(), CollectionOperandLowering(), CollectionChainFusion(), DroppedReceiveLowering(), InlinePhase(), NewElementLowering(), HashOnceLowering(), CollectionBounds(), EqualsOrderLowering(), SequenceScopeLowering(), CheckedEmitLowering(), SelectValueLowering(), NotNullTypes(), NarrowedThrowableLowering(), NarrowEqualityLowering(), AddressedValues(), FormatLowering(), InlinedConstantConditions(), RangeBoundTemps(), NestedClassLowering(), LocalObjectLowering(), ClassLowering(), DataClassLowering(), DelegationLowering(), DestructuringLowering(), GoOverloadsLowering(), ConstructorStarts(), DefaultArgsLowering(), InlineAccessLowering(), LiveMapEntries(), ReturnableBlocks(), ArrayVariables(inlined = true), CharSequenceTemporaries(), ClosedRangeLowering(), RangeValueLowering(inlined = true), InlinedConstantConditions(nulls = true), RangeBoundTemps(), UnreadTemporaries(), ValueClassTemporaries(), FreshCollectionTypes(), SingleUseTemporaries(), GoSliceFieldLowering(), GoPointerReceiverLowering(), CompanionStarts(), IntrinsicLowering(), RangeContainsLowering(), WhenLowering(), ForLoopsLowering(), TestLowering(), CompanionValueLowering(), LogicalStatements(), ExpressionToStatementLowering(), UnitLocalsLowering(), GoMultiResultLowering(), BoundArguments(),
    )

    /** Runs the first [count] passes (all by default; fewer is a debugging aid: `irDump -Pphases=N`). */
    fun run(module: IrModuleFragment, ctx: GoktContext, count: Int = lowerings.size) {
        for (l in lowerings.take(count)) {
            l.lower(module, ctx)
            if (ctx.diagnostics.hasErrors) return
        }
    }
}
