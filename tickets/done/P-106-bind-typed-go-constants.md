# P-106 · Bind numeric and named-type Go constants (`lipgloss.Left`, `time.Millisecond`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q450); layout helpers of P-109 |
| Depends on | S5-04 (stubs) |
| Route | scout |
| Spec | ADR-0009 |

## Goal
Typed Go constants are visible in the stubs: `lipgloss.Left`, `Center`, `Right` (`Position`), `time.Millisecond` (`Duration`), `tea.ModCtrl`, so `joinVertical(Center, ...)` can be written.

## Scope
- in: `gokt-bind` emits constants of named numeric types (and untyped numeric ones) with their type; the stub declares `public external val left: Position` (a read of a Go constant, no copy), `const val` where the Kotlin type is a primitive; `Position` becomes constructible from the constant only (it stays opaque otherwise); a golden with `time.Millisecond * 5` and an e2e use of `lipgloss.JoinVertical(lipgloss.Center, ...)`
- out: iota groups as enums (a separate decision)

## Acceptance criteria
- [ ] golden: a typed constant of a local Go module is read from Kotlin and passed to a function of that type
- [ ] `joinVertical(center, a, b)` compiles in the P-102 spike project
- [ ] existing stub snapshots change only by the new constants; Definition of Done (CLAUDE.md) satisfied

## Re-evaluation on the huh path (P-102 rework, ADR-0040)
huh needs only `lipgloss.Position` for button alignment, which the DSL does not use. Standalone; layout helpers of P-109 need it.

## Completion note
- Date: 2026-12-07
- Summary: the binder and the stubs already reported and declared every constant (`external val Center: Position` for a named type, `const val` for a basic one, Go spelling, read as `lipgloss.Center`); Q450's "not bound" was the state of the first spike. What did not work, and is fixed: (1) `Left == Right`, `Center > Left`, arithmetic and conversion on a named Go **float** type: `floatConversions` in `PackageStub` gives `Position(0.25)`, `toDouble()`, `+ - * /`, `compareTo` (the codegen of the named integers P-64/P-74/P-78 serves them unchanged); (2) `2 * time.Second` / `n * time.Second`: an inline extension `Int.times(Duration)` / `Long.times(Duration)` in the stub (`integerExtensions`; generated Go `_t1 := time.Second; twice := _t1 * 2` and `time.Duration(n)` for a variable). No change of the bind data, so `DATA_REVISION` stays 7. Tests: golden `go_typed_consts` (time constants, `MaxInt32`, `StatusOK`, `O_RDONLY`, arithmetic, comparison), e2e `go_package_names` (a local module with `Position` constants and iota `Mod` flags: `align(Center, ...)`, `Left == Right`, `Center + Position(0.25)`, `ModShift or ModCtrl`). Real-world: scratch project from the Bubble Tea spike with `joinVertical(Center, "a", "bbb")`, `newStyle().align(Center, Top)`, `joinHorizontal(Top, ...)` builds, vets and prints the aligned text.
- Deviations from ticket/spec (+ ADR link): nothing to bind in `gokt-bind`, so no data revision; ADR-0009 amendment records the operations. iota groups stay plain constants of their type (out of scope: enums). The temporary `_t1 := time.Second` of the inline extension is the one readability cost.
- Findings / open questions added to docs/open-questions.md: Q450 resolved.
- Verification: `./gradlew :cli:installDist`; `./gradlew check` (321 golden/debug cases, `launcherCheck` unchanged); `./gradlew e2eTest` (14 passed); docs republished. `bind/` and `rt/` untouched.
