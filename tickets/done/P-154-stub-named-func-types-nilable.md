# P-154 · Stubs: a named Go func type (`tea.Cmd`) is nullable where Go can hold `nil`

| Field | Value |
|---|---|
| Stage / WP | binder stubs, found in genki (`genki/src/main/kotlin/genki/tui/TuiModel.kt:24,26`) 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `docs/dialect.md` "Nullability of a Go result (P-124, Q481)" rule 1, "Defined Go func types in an implemented interface (P-104, Q445, Q448)"; `docs/open-questions.md` Q448; ADR-0009 |

## Goal
A defined Go func type is typed like an anonymous func value: `Cmd?` in results, fields and parameters, so `override fun init(): Cmd?` / `update(...): Pair<Model?, Cmd?>` of `tea.Model` is a valid Kotlin override and the IDE shows no error.

## Problem
`stubgen/TypeMapper.named()` adds `?` only when `isNilable(decl)`, which is true for interfaces and aliases of interfaces. `type Cmd func() Msg` is not covered, so the bubbletea stub says:
```kotlin
public fun init(): Cmd
public fun update(p0: Msg): Pair<Model?, Cmd>
public external fun batch(vararg cmds: Cmd): Cmd      // returns nil for no commands
```
Rule 1 of the documented stub rules says "a function value is `(…)?`" in a result; the named form breaks it. User code (repo showcase `tests/e2e/bubbletea_showcase/.../Dsl.kt:61-68`, genki) overrides with `Cmd?`, which plain Kotlin and the IDE reject ("Return type of 'fun update(...)' is not a subtype of the return type of the overridden member"). `gokt build` accepts it only because of P-155.

## Scope
- in: `isNilable` (or `named()`) treats a declaration whose underlying type is a Go `func` (a defined func type, or an alias of one) as nilable, for the same positions as interfaces (results, fields, parameters Kotlin passes; not `RECEIVED`, not `ELEMENT`). Check map / slice / chan defined types against rule 1 too (a slice or map result is "never null": keep that) and say in the completion note what was decided.
- in: regenerate affected binding goldens; e2e `bubbletea_showcase`, `go_package_names`, `go_callback_structs` and any project using a defined func type still build; adjust their sources only where the new type requires it (e.g. `val c: Cmd = batch(a, b)` now needs `?`).
- in: `docs/dialect.md` rule 1 states named func types explicitly; P-104 paragraph example stays `override fun init(): Cmd?` (now valid Kotlin); Q448 note updated; docs site `interop/` page and `reference/agents.md` if they show `Cmd`.
- out: the compiler override check (P-155).

## Acceptance criteria
- [ ] the bubbletea stub has `init(): Cmd?`, `update(p0: Msg): Pair<Model?, Cmd?>`, `batch(vararg cmds: Cmd?): Cmd?` (or the documented decision for vararg elements)
- [ ] a binding golden pins the stub text of a defined func type in result, field, parameter and interface-method positions
- [ ] the IDE (or the plain K2 check of `ideStubs` sources, see docs/ide.md) reports no override error for the showcase `Dsl.kt`
- [ ] `./gradlew goldenTest e2eTest launcherCheck` green (the launcher uses bubbletea: `launcherSync` if its Go changes)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Code: `compiler/driver/src/main/kotlin/gokotlin/driver/stubgen/TypeMapper.kt` (`named()` ~line 129, `isNilable` ~line 153, `Pos` enum line 7).
- Existing overrides written `override fun init(): Cmd` (non-null, the genki workaround with `?: batch()`) stay valid: a non-null result is a subtype of `Cmd?`.

## Completion note (2026-12-10)

**Summary.** `TypeMapper.named()` now adds `?` to a defined Go func type, or an alias of one (an alias of a defined func type, or of an anonymous func type), in the positions where an interface is nilable, except `RECEIVED` and `ELEMENT` (new predicate `isFuncType`, the interface predicate `isNilable` is unchanged). The bubbletea stub is now `init(): Cmd?`, `update(p0: Msg): Pair<Model?, Cmd?>`, `batch(vararg cmds: Cmd): Cmd?`, `sequence(vararg cmds: Cmd): Cmd?`, `tick(...): Cmd?`, and a `Cmd` field is `Cmd?`.

**Decisions.**
- Vararg elements (`vararg cmds: Cmd`) and `List<Cmd>` elements stay non-null (`ELEMENT`, as a pointer element `[]*T`). A nil command cannot be passed to `tea.Batch`; a `Cmd?` is filtered out first. Recorded in `docs/dialect.md` (P-104 paragraph).
- Slice and map defined types: non-null in results, unchanged (rule 1).
- Defined chan types: unchanged, non-null, while an anonymous chan is `Chan<T>?`. Left as is, recorded as `Q501`.
- Interfaces in `ELEMENT` keep their existing `?` (`isNilable` is unchanged, so `vararg x: SomeInterface` still takes `SomeInterface?`). This differs from the func rule. Not changed here, out of scope.
- No new ADR: rule 1 of the nullability section in `docs/dialect.md` is the written decision. ADR-0009 is not amended; say if the owner wants an amendment line.
- Parameters that Kotlin passes are nilable (`fun handle(h: HandlerFunc?)`), as for interfaces. The existing `a named function type without methods` test expected the old form and is updated.

**Source fallout (only where the new type requires it).** Each `!!` is at the call that now gets `Cmd?` / `ProgramOption?` / `(…)?`:
- `tests/golden/go_err_discarded/go_err_discarded.kt`: `cancel!!()` (the `CancelFunc` of `withCancel`). Line numbers unchanged, `.err` unchanged.
- `tests/e2e/go_binder_gaps/src/main/kotlin/Main.kt`: `cancel!!()`.
- `tests/e2e/go_callback_structs/src/main/kotlin/Main.kt`: `cmd!!()` (`tick` returns `Cmd`).
- `tests/e2e/bubbletea_showcase`: `Headless.kt` (`withInput`, `withOutput`, `withWindowSize` are `ProgramOption?`), `tui/Views.kt` (`withSpinner`, `withStyle`, `withColors`, `withWidth`; `setPercent` is `= m.setPercent(percent)!!`), `tui/Palette.kt` (`lightDark(dark)!!`), `tui/Dsl.kt` (`after` is `= tick(d) { … }!!`). The `!!` is inside `after` and `setPercent`, so their callers (`cmds(…)`, `Board.kt`) are unchanged.
- `launcher/src/main/kotlin/tui/Theme.kt`, `Tui.kt`: `lightDark(…)!!` (4 bindings), `withWidth(30)!!`, `withColors(…)!!`. `launcher/gokt/tui/Theme.go` and `Tui.go` regenerated with `./gradlew launcherSync` (diff: `rt.NotNil(lipgloss.LightDark(…))`, `rt.NotNil(progress.WithWidth(30))`).
- `tests/e2e/go_package_names` needed no change (already `Cmd?` overrides).

**IDE criterion (not run in an IDE).** `docs/ide.md` has a K2 probe only for the `ide-e2e-io_writer` module, and the showcase is not one of the analysis modules, so there was no plain-K2 check of `Dsl.kt`. Verification instead: the generated stub `build/gokt/bindings/go/charm.land/bubbletea/v2.kt` has `public fun init(): Cmd?` (line 872) and `public fun update(p0: Msg): Pair<Model?, Cmd?>` (line 879), the exact signatures of the `override`s in `tests/e2e/bubbletea_showcase/src/main/kotlin/showcase/tui/Dsl.kt:66-68`. Before this change they were `Cmd`, which is the mismatch of the ticket. The showcase compiles under `gokt` (e2e), but `gokt` does not run the Kotlin override check (P-155), so this is a signature match, not an override check.

**Findings (added to `docs/open-questions.md`).** Q448 resolution note extended. Q501: a defined chan type is not nilable, an anonymous chan is.

**Concurrency.** The other agent's P-146 files (`IrToGo.kt`, `rt/arrays*`, `stdlib/src/kotlin/Array.kt`, `tests/golden/array_slice_ops`, `tests/golden/array_slice_range_unsupported/`) were not touched. One `goldenTest` run died with `ClassNotFoundException: gokotlin.backend.lower.Fusion$splittable$1` during the other agent's concurrent build. A rerun was green.

**Docs.** `docs/dialect.md` rule 1 (nullability) and the P-104 paragraph; `docs/open-questions.md` Q448 and Q501; docs site `../gokotlinDocs/src/content/docs/interop/bindings.mdx` (defined func type paragraph). `reference/agents.md` does not mention `Cmd`, so it is unchanged. `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` finished with 64 pages built and `documentation-static/` updated.

**Tests.** `StubGeneratorTest`: two new cases (`P-154 a defined func type is nullable in a result, a field, a parameter and an interface method, not in an element or a variadic element`, `P-154 an alias of a defined func type is nullable like its target`) pin the stub text; the existing `a named function type without methods` case is updated to `handle(h: HandlerFunc?)`. There is no file-based binding golden for `tea.Cmd`, so the unit test is the binding golden.

**Verification.**
- `mise exec -- ./gradlew :compiler:driver:test --tests '*StubGenerator*'` → pass (BUILD SUCCESSFUL)
- `mise exec -- ./gradlew build` → pass (BUILD SUCCESSFUL)
- `mise exec -- ./gradlew goldenTest` → 381 passed, 0 failed (after `go_err_discarded` fix)
- `mise exec -- ./gradlew e2eTest` → 23 passed, 0 failed
- `mise exec -- ./gradlew launcherCheck` → BUILD SUCCESSFUL (after `launcherSync`)
- `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` → exit 0
