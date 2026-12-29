# P-514: changes of meaning between Kotlin 2.4.21 and 2.5.0 that give no compile error in gokotlin

Read only: every statement comes from the two source trees and our tree. No program was run for this file; the probes of 1 and 2 were run afterwards and confirm them (P-514).
Paths are relative to `org/jetbrains/kotlin/`; "ours" is `/home/caspian/development/kotlin/gokotlin-laneB`.
"certain" = follows from both sources. "suspected" = the change is there, the effect on a program is not proven.
The table "Changed internals" of the spike is left out.

Count: 3 certain, 3 suspected. One certain change is a defect on our side (1). The other two (2 and 3) change what a program
prints or whether it compiles, and follow the sources of Kotlin 2.5.
No change was proven to give silently wrong Go.

## Certain

### 1. The `tailrec` diagnostics are gone, one of them an error (lost diagnostic, needs a fix)

- 2.4.21: `fir/analysis/checkers/CommonDeclarationCheckers.kt:73` registers `FirTailrecFunctionChecker`. It reports
  `TAILREC_ON_VIRTUAL_MEMBER_ERROR` (`checkers/declaration/FirTailrecFunctionChecker.kt:51`), `NON_TAIL_RECURSIVE_CALL`,
  `TAIL_RECURSION_IN_TRY_IS_NOT_SUPPORTED` (:111-114) and `NO_TAIL_CALLS_FOUND` (:119).
- 2.5.0: the checker is only in the IDE set, `fir/analysis/checkers/CommonIdeOnlyDeclarationCheckers.kt:23`. The command-line
  compilers report from a backend lowering, `backend/common/TailrecCheckerLowering.kt:39,52,58,64`
  (`JvmLoweringPhases.kt:70`, `WasmLoweringPhases.kt:82`). gokotlin does not run those phases.
- Ours: `compiler/frontend-bridge/src/main/kotlin/gokotlin/frontend/Session.kt:157` and `:173` (`runCheckers`). Nothing else in
  our tree checks `tailrec`. The two goldens with `tailrec` contain only valid tail calls.
- Goes wrong: an `open tailrec fun` compiles, JVM Kotlin 2.5 refuses it; the three warnings disappear.

```kotlin
open class A { open tailrec fun f(n: Int): Int = if (n == 0) 0 else f(n - 1) }  // error on the JVM
tailrec fun g(n: Int): Int = if (n == 0) 0 else 1 + g(n - 1)                     // two warnings on the JVM
fun main() { println(A().f(3) + g(3)) }
```

- Way out: the checker object still exists in 2.5.0 (`checkers/declaration/FirTailrecFunctionChecker.kt:35`). Run it on the user's
  files next to `runCheckers`, or port the backend check. Add a golden with the error and the three warnings.

### 2. `equals(other: Id)` of a full value class no longer decides `==`

- 2.4.21 `ir/util/DataClassMembersGenerator.kt:126-128`: the generated `equals(Any?)` calls a typed `equals` when `irClass.isValue`.
- 2.5.0 `:128-132`: only when `isInlineClass(treatCompatibleFullValueClassesAsInline = false)`. With `FullValueClasses` on
  (`Session.kt:137`) and no `@JvmInline` class id in our Wasm-style session, every value class of ours is a full one
  (`fir/declarations/ValueClassesUtils.kt`, `computeValueClassRepresentation`), so the generated `equals` compares the properties.
- Ours: `compiler/backend/src/main/kotlin/gokotlin/backend/TypeMapper.kt:750` (`declaresEquals`) matches any function named `equals`,
  so `==` calls the generated `Equals`, whose body changed.
- Effect: the program below printed `true` with 2.4.21 and prints `false` with 2.5.0, without a message. That is the
  Kotlin 2.5 rule, so no fix; no golden has such a value class, and `docs/dialect.md` ("A value class may have its own `equals`")
  should say `equals(other: Any?)`.

```kotlin
value class Id(val s: String) { fun equals(other: Id): Boolean = s.length == other.s.length }
fun main() { println(Id("ab") == Id("xy")) }
```

### 3. `super.f()` that leaves out a default argument is now refused

- `FirSuperCallWithDefaultsChecker`: 2.4.21 registered for JVM and Native only; 2.5.0 also in
  `fir/analysis/wasm/checkers/WasmExpressionCheckers.kt:27`, the platform set that we run (`Session.kt:173`). It reports the error
  `SUPER_CALL_WITH_DEFAULT_PARAMETERS`, a `FirErrors` factory, so `isPlatformNoise` (`Session.kt:231`) does not drop it.
- Effect: loud, and equal to JVM Kotlin, which always refused it. Needs a line in the release notes, no fix.

```kotlin
open class A { open fun f(x: Int = 1) = x }
class B : A() { override fun f(x: Int) = super.f() + x }
fun main() { println(B().f(2)) }
```

## Suspected

**Probed in the migration (P-514, 2026-12-29).** 4: the same diagnostic on both versions, nothing silent. 5: equal to the JVM. 6: still no program that triggers it; such a diagnostic is shown with the file of its
context now (`DiagnosticWithoutSourceTest`). Type inference was not read, but a program with inferred generic types (builders, nested lambdas, `when` / `if` / elvis as arguments, nullable and star types; 55 lines of output) prints
the same on 2.4.21, 2.5.0 and the JVM.

### 4. Conversion of a nullable function value: new IR shape

- 2.4.21 `fir/backend/generators/AdapterGenerator.kt:686-727`: always a block with origin `FUNCTION_TYPE_EXPRESSION_CONVERSION` and a
  bound reference, so a null function became a non-null adapter. 2.5.0 `:690-754`: for a nullable value a block WITHOUT origin, with a
  temporary and a null test (`:745-751`). So `take(null value)` sees null now, as it should.
- Ours: `compiler/frontend-bridge/src/main/kotlin/gokotlin/frontend/PlainReferences.kt` rebuilds the reference inside. By reading,
  `IrToGo.kt:1939-1953` refuses such references with a diagnostic in both versions, so nothing silent is known. Worth one probe:

```kotlin
fun take(f: (suspend () -> Unit)?) = f == null
fun main() { val f: (() -> Unit)? = null; println(take(f)) }
```

### 5. Bound reference on a smart-cast receiver

- Consequence of the known row "Smart-cast receivers": without the cast, the receiver of `x::dbl` has the IR type `Int?`.
  `BoundReferenceLowering.kt` captures it with that type. The 17-type matrix of the spike has no bound reference. Worth one probe:

```kotlin
fun Int.dbl() = this * 2
fun main() { val x: Int? = listOf(1, null)[0]; if (x != null) { val f = x::dbl; println(f()) } }
```

### 6. A diagnostic without a source has no file

- 2.4.21 `diagnostics/impl/DiagnosticsCollectorImpl.kt` files every diagnostic under the file of the context. 2.5.0 `:31-40` files one
  without a source (or with `KtMissingSourceElement`) under `null`.
- Ours: `Session.kt:249-261` (`collect`) shows it without a file and without a useful line and column. The error itself is not
  lost. No program is known that triggers it.

## No effect now, a trap later

- `NoWhenBranchMatchedExceptionWithMessage` is on. fir2ir 2.5.0 (`fir/backend/Fir2IrVisitor.kt:91-94, 1456-1464`) calls
  `kotlin.internal.throwNoWhenBranchMatchedException(subject)` as soon as the stdlib declares it. Ours does not. If it is added,
  `WhenLowering.kt:119,138`, `IrToGo.kt:6010`, `FusionGate.kt:261` and `VarargWrites.kt:488` still match the old name.

## Checked, nothing found

- New `IMPLICIT_CAST` to `Nothing?` (`Fir2IrImplicitCastInserter.kt:131,151`): handled by `InlinedConstantConditions.kt:246`.
- `i++` as a statement keeps its block; `incrementOf` in `ExpressionToStatementLowering.kt` matches it.
- Raw FIR builders, SAM conversion of adapted references, order of arguments, enum special members, fake overrides of static
  members, const inliner, integer literal types, data class members except (2).
- Constant evaluation with `IntrinsicConstEvaluation` off: same results; NaN is normalised, and division by a Long multiple of 2^32
  is no longer reported as division by zero.
- Error factories, by script: none that we match was renamed or lost its reporter; no checker other than (1) left the common set for
  us; no checker changed between the common and the platform pass; none of our `FirErrors` moved into the Wasm list that we drop.
  `ASSIGNMENT_TYPE_MISMATCH` changed its column. The initializer of a desugared `for` is `TYPE_MISMATCH` instead of
  `INITIALIZER_TYPE_MISMATCH`; `PrivateClassClash.kt` lists both.
- `COMPANION_OBJECT_IN_EXTERNAL_INTERFACE` is new, but 2.4.21 reported `NESTED_CLASS_IN_EXTERNAL_INTERFACE` at the same place.
- `@NumericClass` conversions of property initializers and arguments need an annotation that our stdlib does not have.
- Member extensions named `toString` / `hashCode` / `equals` are now delegated by `by` (`FirDelegatedMemberScope.kt:70`). A call
  `x.toString()` picks the member of `x`, so I see no program that shows it.
- `DIVISION_BY_ZERO` (a warning): no longer for floating point (`1.0 / 0.0`), new for `%`, `mod` and `floorDiv`; in a `const val`
  the const checker reports it (`FirDivisionByZeroChecker.kt:25-36`, `FirConstPropertyChecker.kt:80`). As in kotlinc 2.5.
- `UNINITIALIZED_ENUM_ENTRY` in the body of an entry moved from `FirEnumEntryInitializationChecker` to `FirMemberPropertiesChecker.kt:43`,
  which is in the common set too.
- Smart casts from `==` on a `T` are stricter (`ProhibitIllegalNotNullSmartCastsInEqualities`): loud, as on the JVM.

## Read and not read

Read in both versions, as diffs: fir/backend with its generators (of `Fir2IrDeclarationStorage` the whole diff), fir/pipeline,
session factories of Wasm and the common ones, raw and light-tree builders, `FirExpressionEvaluator`, `FirDataFlowAnalyzer` (but for a gap
of a few lines in the middle), the checker registration lists and the most changed checkers, all error lists (by script), diagnostic
collectors and renderers, delegated and intersection scopes, fake-override generator, resolution stages, ir/overrides, the main files
of ir/util, `IrTypeSystemContext`, `BackendSymbols`, `LanguageVersionSettings` (compared as a table), standard ids, IR origins.

Read in part: `FirExpressionsResolveTransformer` (most of it), `FirDeclarationsResolveTransformer` (first 260 lines of the diff),
`FirHelpers.kt`, `TypeUtils.kt`, `VariableReadinessCalculator` (its start).

NOT read: the rest of the constraint system and call completion (`ConstraintIncorporator`, `ConstraintInjector`,
`ConstraintSystemCompleter`, `TypeCheckerStateForConstraintSystem`). Features that are on by default change inference there
(`EliminateSecondKindIncorporation`, `CallCompletionRefinementsFor25`, `FixesForIntersectionTypesIn25`), so an inferred type can differ
from 2.4.21, as on the JVM. Also not read: ir/inline (the spike compared the inliner), backend.common lowerings that we do not
call, our `ImportDiagnostics.kt` in full.
