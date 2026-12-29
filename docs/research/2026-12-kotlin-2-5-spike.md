# Research: Kotlin 2.4.21 to 2.5.0, spike (P-514, 2026-12-28)

Input for the go or no-go of the owner; the baseline is commit 5ef57379 on 2.4.21. **The owner said yes on 2026-12-28.** The migration (P-514) changed these points of the spike:

- The 4 goldens with other Go have their old Go again (`SmartCastReceivers`). The 5 with Kotlin's own texts are updated.
- Found after the spike, all silent: the checks of `tailrec` were gone (`UserCheckers`), a typed `equals` of a value class no longer decides `==` (as on the JVM, now with a warning), and `for ((val value, val key) in map)` was a wrong error message (now supported). A `@JvmInline` class is read by name too: the annotation has no effect and gives a warning (ADR-0069).
- The guard of S0-09c is `ConstEvaluationTableTest`.

## Verdict

**Recommendation: go.** The compiler builds and runs on 2.5.0. No existing golden program prints anything else than before, and the generated Go of 8 showcase projects is byte-identical to their committed `gen/`. The ninth, `3d-transform`, does not compile until one line is changed (first point below).

Two changes of 2.5 are **silent** and need attention:

1. **Destructuring of a value class with several properties goes by name (owner decision).** `val (b, a) = Point(1, 2)` gave `b = 1` (`component1()`) on 2.4.21 and gives `b = 2` (the property `b`) on 2.5.0, without a warning. It is what Kotlin 2.5.0 does on the JVM with `-Xfull-value-classes`. With names that are no properties it is an error (`3d-transform`, `Teapot.kt:59`). Our `docs/dialect.md` recommends the pattern that changes (`operator fun component1()` in a value class).
2. **Constants of unsigned numbers.** With the new constant evaluation of 2.5, `const val M = 4294967295u + 1u` was 0, while the same `val` is 4294967296 (`UInt` has 64 bits here). The spike switches that feature off, so such a constant is refused as on 2.4.21.

## Numbers

| | 2.4.21 | 2.5.0 |
|---|---|---|
| `goldenTest`, the 1194 existing cases | 1194 passed | 1185 passed, 9 differ (texts and tidiness, below) |
| Unit tests (goast, frontend-bridge, backend, driver, cli) | see "What was run" | 694 run, 0 failed, 2 skipped |
| `checkStdlib`, `checkStdlibExt` | pass | pass |
| `goldenProdTest` | not run | 1176 passed, 5 differ (Kotlin's own texts), 15 skipped (cases that have no `--prod` form) |
| `leakTest`, heap after round 8 | 17 MB, passed | 18 MB, constant from round 2, passed |
| Gradle plugin tests | not run | 44 passed |
| `e2eTest` | not run | all 48 passed |
| `interopTest` | not run | 9 passed, 1 failed (`consumer_lib`: only the Kotlin version in a generated README) |
| goktmark (19,944 lines), cold build: wall / CPU / peak memory | 12.40 s / 96.0 s / 1151 MB | 12.49 s / 96.1 s / 1153 MB |
| `hello`, cold build: wall / CPU / peak memory | 4.50 s / 42.9 s / 744 MB | 4.51 s / 43.1 s / 743 MB |

Time and memory are medians of 6 runs per version, alternating, with nothing else of ours running (`build --no-cache`; peak memory is that of the largest process). The ranges overlap, so **there is no measurable difference**. The jars of the compiler grow from 70.8 to 71.5 MB.

## Golden cases that differ

First full run: 1182 passed, 12 failed. After the fixes: 1185 passed, 9 failed. `-PupdateGolden` was not used.

| Class | Count | Cause | State |
|---|---|---|---|
| Wrong output | 0 | | |
| Crash | 1 (`callable_reference_lambda`) | `call(::MAX)` of a `const val`: fir2ir inlines the constant inside the new kind of reference | fixed |
| Lost hint, extra error | 2 (`go_name_hints_unsupported`, `private_class_clash_unsupported`) | the third argument of `UNRESOLVED_REFERENCE` is a `ConeReceiverInfo` now; our `as? ConeKotlinType` gave null without a compile error | fixed |
| Other Go, same output | 4 (`bound_collection`, `compare_narrowed_type_parameter`, `for_loop_element_type`, `nullable_string_plus`) | fir2ir no longer inserts a cast at a smart-cast receiver | open: for example `rt.HashCode(b)` instead of `rt.HashCode(b.Value())`. All 4 programs print their `.out` |
| Kotlin's own text or column | 5 (`collection_changing_errors`, `linked_map_mismatch`, `ext_moved_names`, `go_iface_to_go_class_cast_unsupported`, `range_iterable_unsupported`) | messages of the Kotlin frontend, for example "on receiver of type 'Int'" or column 29 instead of 27 | open: new `.err` / `.warn` files after review |

The missing cast is the change with the widest reach, so it got its own test: 17 nullable types, each with extension calls, generic calls, `hashCode`, `==`, `let`, lambdas and `when`, plus generic functions and a generic class. The output equals the JVM, normal and `--prod`. Its Go is less tidy in places: `AnyOrNull_ext(rt.AnyOrNil(x))` instead of `AnyOrNull_ext(nil)` where `x` is known to be null.

Two new cases show the destructuring change: `value_class_destructuring_by_name` (output checked against JVM Kotlin 2.5.0) and `value_class_destructuring_by_name_unsupported`. Both pass. The first has no `.go` file yet, so only its output is checked.

## Changed internals

Of 332 compiler source files that we use, 77 changed.

| Internal | Change in 2.5.0 | Kind | Fix in the spike |
|---|---|---|---|
| Callable references | fir2ir always makes `IrRichFunctionReference` / `IrRichPropertyReference` (KT-86453) | meaning | new `PlainReferences.kt` (119 lines) rebuilds the 2.4 form right after fir2ir |
| `UNRESOLVED_REFERENCE`, parameter 3 | `ConeReceiverInfo?` instead of a type | **silent** | `ImportDiagnostics.kt`, `PrivateClassClash.kt`. A script compared all 30 `FirErrors` that we read: only this one changed |
| `IntrinsicConstEvaluation` | on by default; uses a table, not the annotation | **silent, wrong value** | off in `Session.kt` |
| Smart-cast receivers | no `IMPLICIT_CAST` any more | silent, tidiness | none yet |
| `NameBasedDestructuring` with `FullValueClasses` | `( )` reads properties | **silent, language** | none: owner decision |
| `IrConstImpl` constructor | internal; one factory per kind | compile error | new `lower/IrConsts.kt`, used in 15 lowerings |
| `IrExternalPackageFragmentImpl` | new `module` parameter | compile error | `TypeMapper.kt` |
| `buildFirViaLightTree` | new parameters | compile error | `Session.kt` |
| `KtSourceFile.extension` | new abstract member | compile error | `StdlibSources.kt` |
| `wasInlined`, `typeParameterSymbol` | moved; an extension now | compile error | imports |
| Return value checker | stable, so an unused result is a warning, an error under `-Werror` | build | `val _ =` in 4 modules. `cli` and `tests/runner` have about 20 such warnings left |

The tripwire of S0-09c watches `@IntrinsicConstEvaluation`. The evaluator of 2.5 does not read that annotation, so the tripwire no longer protects anything and must watch the table (`canEvalOp`).

## Reused IR lowerings

gokotlin reuses `FunctionInlining` and `InlineFunctionResolver`. Their sources, and those of the helpers they need (`InlineFunctionBodyPreprocessor`, `DeepCopyIrTreeWithSymbols`, `DeepCopySymbolRemapper`, `AbstractValueUsageTransformer`, `PreSerializationLoweringContext`, `PreSerializationSymbols`, `SharedVariablesManager`), are **unchanged**. In `ir/inline` four files differ, all about checks and phase names that we do not use. `ForLoopsLowering` is our own code and not Kotlin's.

## Language features of 2.5 that are on by default

Each was checked with a small program against JVM Kotlin 2.5.0.

| Feature | Result |
|---|---|
| `(val y, val x) = p` by name, `val [a, b] = p` by position | works |
| `val (b, a) = p` | data class, `Pair`, `Triple`, map entry, `withIndex`: by position as before. Value class with several properties: by name (see Verdict) |
| `val _ = f()` | works |
| `inline value class` | works |
| Contracts, NaN constants, `==` with smart casts, references | works |
| Constant evaluation (`"abc".uppercase()`, `trim`, `trimMargin`, unsigned arithmetic in a `const val`) | clear diagnostic (switched off); the JVM accepts them |
| Unused return values | no warning from gokt; the JVM compiler warns |
| Collection literals, companion blocks, explicit context arguments | off in 2.5.0 as well; clear diagnostic, which names an `-X` flag that gokt does not have |
| New stdlib functions (`ifOrNull`, `onTrue`, `onFalse`, `TAU`, `Uuid.generateV4` / `V7`, `Sequence.of`) | not in our stdlib: "Unresolved reference" |

## Value classes

Full value classes are **experimental** upstream: the feature has no language version, needs `-Xfull-value-classes` on the JVM and marks binaries as pre-release. gokotlin has it switched on since P-347. Destructuring by name and `inline value class` are stable in 2.5.

| Form | 2.4.21 | 2.5.0 with our compiler | Class | Effort |
|---|---|---|---|---|
| Several properties, `init`, nullable, set and map keys | works | works | works | |
| `val (b, a) = P(1, 2)` with `componentN` declared | by position | by name, as on the JVM | works as Kotlin, **meaning changed silently** | S: a warning of ours, docs |
| `val (a, b) = P(1, 2)`, names that are no properties | error: needs `component1()` | error: unresolved `a`, `b`, as on the JVM | clear diagnostic | |
| `(val y, val x) = P(1, 2)`, also with renaming | refused | works | works | |
| `val [a, b] = P(1, 2)` | refused | needs `componentN`, as on the JVM | clear diagnostic | |
| `@JvmInline value class`, plain `value class` with one property | works | works; nothing new is required, no warning | works | |
| `inline value class`, one or two properties | refused | works, as on the JVM | works | |
| Smart cast on the property of a value class | works | works | works | |
| `sealed` / `abstract value class` with subclasses, `init` in the base | clear diagnostic | the same | clear diagnostic | M |
| `val` parameter in a sealed base | Kotlin's own error | Kotlin's own error | clear diagnostic | |
| `value object` | refused by the frontend | "value class Empty without a property" | diagnostic, but the text is wrong for an object | S |

- `AllowSmartCastsOnValueClassUnderlyingProperties` is experimental and off in 2.5.0. In one module the smart casts work without it.
- `ExplicitInlineValueClassesSyntax` (KT-89772, stable) only allows `inline value` together. A plain `value class` with one property would be told to add `@JvmInline` on the JVM without full value classes; we have them on, so nothing is reported.

**A Go form for `sealed value class`.** The form exists already: a `sealed interface` with value classes gives a Go interface with a marker method, struct values for the subclasses, and functions for the final members of the base (`shape_twice(self Shape)`). I ran the same program written that way; it equals the JVM on both versions. Kotlin allows no stored property in the base, so only two things are new: the base `init` becomes a function that every subclass constructor calls first, with the base arguments, and the diagnostics for keys and equality must treat the closed set like a sealed interface. `abstract value class` is the same, but its set of subclasses is open, so it cannot be a map key without the hashed form.

Costs, from a small Go benchmark (run beside other load, so only the allocations are exact): a slice of 1000 two-word structs takes 1 allocation and 16 KB as `[]Rect`, and 1001 allocations and 32 KB as `[]Shape`. A pointer to a class costs the same 1001. So a sealed value class gives no memory gain over a class while it is used through its base. Go's `==` and map lookup work on the interface when all fields are comparable; a lookup took about 34 ns instead of 22 ns.

**`value object`** can be lowered as a plain `object`: there is one instance, so `==`, `is` and `hashCode` need nothing new.

## `kotlin.text.unicode`

The API is **experimental** upstream: every declaration has `@ExperimentalUnicodeApi`, a `RequiresOptIn` of level ERROR.

| Point | Result |
|---|---|
| Our `CodePoint.kt` on 2.5.0 | compiles; `checkStdlib` passes |
| Goldens (`code_point_view`, `string_order_utf16_explicit`, `unicode_names`, `unicode_names_rejected`) | unchanged, pass |
| Special treatment by the 2.5 frontend | none: no compiler source names the package |
| Type | a value class over `Int` there, `typealias CodePoint = Char` here (ADR-0061). The names we have exist there with the same meaning |
| Indexes | UTF-16 units there, bytes here |
| Grapheme clusters | not in the package of 2.5.0 |

Missing here: `size`, `isBasic`, `isSupplementary`, `titlecase*`, the iterators and `CodePointSequence`, `CodePointProgression`, `CodePointRange.EMPTY`, and the `CharSequence` / `CharArray` variants. Surrogates are left out on purpose. Effort: S for the properties and casing, M for iteration, because its indexes need a decision. Every use needs the opt-in `ExperimentalUnicodeApi`, as in Kotlin.

## What is left

The times are for an agent and rest on this spike, where the port to a compiling tree took about 6 minutes and a golden run 16 to 17 minutes.

| Package | Content | Size |
|---|---|---|
| 1. Destructuring | the decision, a warning, `Teapot.kt`, `dialect.md` | S, one golden run |
| 2. Goldens | 5 text files; insert the missing cast again (or accept 4 changed `.go` files); the `.go` of the new case | S to M, one or two golden runs |
| 3. Version places | below | S, plus `launcherSync`, `launcherCheck` and the plugin tests |
| 4. Guards | the S0-09c tripwire; the warnings in `cli` and `tests/runner`; unit tests for `PlainReferences` | S |
| 5. Documents | ADR-0001, `00-decisions.md`, the embedding notes, docs site | S |
| 6. Gate | full gate, `releaseDryRun`, sample projects | machine time |

I expect 2 to 3 hours in total, most of it test runs.

**Places that name 2.4.21:** `launcher/src/main/kotlin/Build.kt` and `Readiness.kt` (and the generated `gokt/Build.go`, `gokt/Readiness.go`), `intellij-plugin/build.gradle.kts`, `GoktWorkspaceModule.kt`, comments in `GokotlinPlugin.kt` and `NativeGokt.kt`, tests (`NativeCommandsTest`, `ToolchainTest`, `NativeGoktTest`, `GokotlinPluginTest`), `tests/interop/consumer/lib/README.md` (written by `gokt export`), `CLAUDE.md`, `docs/dev-setup.md`, `docs/ide.md`, `docs/spec/00-decisions.md`, ADR-0001 and ADR-0026. The Gradle plugin itself reads the version from the catalog.

**Other versions:** Gradle 9.5.0 works. Nothing else had to change; the build has no KSP, serialization or coroutines version of its own. `kotlin-script-runtime` is no longer a dependency of the compiler; nothing in our sources names it.

## Risks

- `PlainReferences` rebuilds IR classes that Kotlin itself is leaving. When they are removed, the lowerings must read rich references directly. A reference form that it does not know stays rich, and the code generation may then fail.
- The IDE model needs the same switches as `Session.kt`. Without `-XXLanguage:-IntrinsicConstEvaluation` the IDE accepts constants that gokt refuses. The IntelliJ plugin with a 2.5 facet was not tried.
- Full value classes are experimental and can change again, as they did here.

## Findings for tickets

1. Destructuring of value classes by name: decision and warning (part of the migration).
2. Constant evaluation of 2.5 with 64-bit unsigned numbers, then switch the feature on.
3. `context(l: Log) fun` ends in an internal error (`undefined: l`), although `dialect.md` says it is reported as unsupported. **Old bug, the same on 2.4.21.**
4. `value object`: a correct message, or support as an `object`.
5. `sealed value class` / `abstract value class`.
6. New stdlib functions of 2.5, and the missing part of `kotlin.text.unicode`.
7. Diagnostics that recommend `-X` flags which gokt does not have.

## What was run and what was not

Run on 2.5.0 with the final sources: everything in the table under Numbers, the feature programs, and builds of all 9 projects of the showcase (from copies). `3d-transform` was built a second time with `[r, h]` in `Teapot.kt`; its Go then equals the committed one.

- **Unit tests on 2.4.21:** `cli` ran again (163 passed). For the other modules Gradle took the results of an earlier run of the same sources as up to date.
- **`launcherCheck` fails** in step 1 of 5, because `KOTLIN_VERSION` in `gokt/Build.go` is still 2.4.21. That line is the only difference in the launcher's Go. Steps 2 to 5 did not run.
- **Not run:** `releaseDryRun`, the native `gokt` with a downloaded 2.5.0 toolchain, the IntelliJ plugin, the docs site, the tests of the showcase projects (they were only built), run time of generated programs. The 4 programs with changed Go could be slower by a boxed value; not measured.
- **Not done:** a systematic reading of all 77 changed files for silent changes. The silent ones above were found through programs and a comparison of the diagnostics.
