# P-819 · Wrong classes inside a function body are accepted

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.1 |
| Depends on | P-810 |
| Route | major |
| Spec | docs/spec/03-frontend.md, comment of P-155 in `Session.kt` |

## Goal
Kotlin's checks of the kind `Platform` also cover declarations inside function bodies.

## Scope
- in: these compile and run, the JVM refuses them (also in 0.21.0-alpha, checked on 2026-12-29 with the released `gokt`):
  - `val o = object : A { }` in a function, where an abstract member of `A` is missing
  - an anonymous object in a function that overrides a `final` member; a call through the supertype then runs the new member
  - a local class in a function that hides a member of its supertype without `override`
- in: which other checkers of the kind `Platform` are missing for bodies; a list with a decision for each
- out: running all of them before fir2ir without a check: P-155 says that this changes how fir2ir links calls to members of Go stubs

## Acceptance criteria
- [x] The three programs are refused with the message and place of kotlinc (goldens)
- [x] No new message in the nine showcase projects and in `goldenTest`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Cause: fir2ir drops the function bodies, and these checkers run after it.
- Options: more of them in `UserCheckers` (P-810 did it for the two of context parameters), or a second pass over the FIR before fir2ir.

## Completion note
2026-12-29. Kotlin's checkers of the kind `Platform` run before fir2ir now, on the user's files, so they see the bodies (`Session.kt`).

- **Cause of P-155's order.** Not the pass itself: `Fir2IrPipeline` returns before it links the calls of inherited members when the collector has an error, and the Wasm set reports errors that are no rules of the dialect (`NON_EXTERNAL_TYPE_EXTENDS_EXTERNAL_TYPE` for every class that implements a Go interface). `DialectCollector` (was `ExternalInterfaceChecks`) drops them when they are reported, not from the output. `PlatformCheckersTest` counts the unlinked calls: 0, and 4 when the filter is taken out.
- **A second pass, not more of `UserCheckers`.** All 38 registered checkers of the kind run; the list with a decision for each is in ADR-0001 ("Amended in P-819"). The two of P-810 are gone from `UserCheckers`. A checker that Kotlin moves into the kind is there without a change of ours.
- New errors in bodies: missing members, `final` overrides, hidden members, result types, access, conflicting members, supertypes, two defaults, a private type in an `internal inline` function, an annotation without the target `EXPRESSION`. New warnings: shadowed extensions, final bounds, members hidden by `by`, `(x) = 1`, DSL markers.
- An enum entry that misses an abstract member is an error too (Q503). It was dropped because the check gave false alarms after fir2ir; before it, it is right. The call ran the member of another entry.
- **Found by the goldens:** `@Suppress` on a statement would have been refused, because our `Suppress` had not the target `EXPRESSION` (Q838). `Suppress` and `OptIn` have it now, with `@Retention(SOURCE)`, which Kotlin asks for; `Retention` and `AnnotationRetention` are new in the stdlib.
- Goldens: `local_class_checks` (the three programs of the ticket and more), `_positions`, `_more`, `enum_entry_missing_member`, `inline_less_visible_type`, `suppress_on_expression`. Errors and positions compared with kotlinc 2.5.0: equal. kotlinc prints no warnings when there are errors.
- No existing golden changed.
- Known limit, as before: after an error of the common checkers the platform checkers wait for the next run; kotlinc shows both.
- Showcase (0.22.0 sources, nine projects): the same messages and byte-identical Go as with 0.22.0-alpha, for `build` and for the test sources; the launcher too.
- Compile time of `goktmark`, six runs each, alternating, on a loaded machine: 18.4 s before, 18.1 s after; CPU 113.7 s and 112.5 s. No difference that can be measured.
- Verification: `goldenTest` 1247 passed, 0 failed, 0 skipped; `goldenProdTest` 1232 passed, 0 failed, 15 skipped (library and export cases, which have no prod form); `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `:stdlib:checkStdlibExt` green. e2e, launcher check, Gradle plugin and interop tests are left to the batch gate. Docs site: text handed to the coordinator.
