# P-193 · P-187's cascade filter on the FIR tree instead of a text scan

| Field | Value |
|---|---|
| Stage / WP | hardening of P-187 (owner review 2026-12-11) |
| Depends on | P-187 |
| Route | major |
| Spec | P-187 completion note; Q539, Q540; ADR-0001 (compiler internals only in `frontend-bridge`) |

## Goal
The follow-up errors of a destructuring whose initializer is an unresolved call are dropped based on the FIR tree (declarations, symbols, source ranges), not on the source text.

## Background
P-187 drops the `componentN()` errors and the `Unresolved reference '<variable>'` errors of the destructured variables in `compiler/driver/.../Driver.kt` (`destructuringOfUnresolved`, `destructuredVariables`, `DestructuredScope`). The driver gets only finished diagnostics and may not use compiler internals, so it reads the variable names from the `val (a, b) =` text and finds the end of the scope by counting braces (`Driver.kt` ~114-165). A `'{'` char literal or an unbalanced brace in a string moves the scope (Q540), and for-loop destructuring is not handled (Q539).

The owner's point: this is a tree problem solved with text. `frontend-bridge` has the raw FIR, which exists after failed resolution. A destructuring is a `<destruct>` temp property (initializer: the failed call) plus one property per component; each use of a component is an access resolving to its symbol, with an exact source range.

## Scope
- in: move the decision to `frontend-bridge`. Walk the FIR of each user file, find destructurings (local `val (..) =` and `for ((a, b) in ..)`) whose initializer or iterable is an unresolved/error call, collect the component symbols and the source ranges of their accesses and of the `componentN` calls, then drop exactly the diagnostics on those ranges. Keep the root `Unresolved reference` error with its import hint (P-162 `LibraryNames`, P-187 `extensionPackagesOf`).
- in: delete the text scan from `Driver.kt` (`destructuredVariables`, `DestructuredScope`, brace counting). The driver may still apply the rule, but only from structured data the bridge passes along (e.g. a set of suppressed source ranges per file), never from source text.
- in: Q539 (for-loop destructuring), Q540 (brace scan) resolved by this.
- out: the receiver-less hint `withCancel(background())` naming the wrong import (Q538): separate.

## Acceptance criteria
- [x] golden `destructuring_unresolved_extension` unchanged (exactly one error)
- [x] new diagnostic golden(s) with hand-written `.err`: a `'{'` char literal and a string with an unbalanced `{` between the declaration and a use; a shadowing variable of the same name in a nested block that is NOT an error source; a lambda using the variable; a for-loop destructuring over an unresolved call. Each gives exactly the root error(s), no cascade, and no real error is swallowed
- [x] negative test: a real, unrelated `Unresolved reference` of the same name outside the destructuring's scope is still reported
- [x] no source-text parsing left for this rule (`grep` for the old helpers is empty)
- [x] FIR API uses listed in ADR-0001 if new ones are added; Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-11
- Summary: `frontend/DestructuringCascade.kt` (bridge) decides on the resolved FIR of each user file, which `Pipeline` now keeps for `collect`: a destructured variable is a local property with a `DESTRUCTURING_DECLARATION_ENTRY` source whose initializer is a failed `FirComponentCall` on the `<destruct>` property; the destructured expression is `<destruct>`'s initializer, or for a loop (`<destruct> = <iterator>.next()`) the receiver of the `<iterator>` property's `iterator()` call. It *failed* when its type is an error type or its own callee is unresolved (not when only an argument failed). The walk keeps the tree's local scopes (blocks in statement order, function/lambda parameters, local functions and classes, class/object members, `catch` parameters, `when` subjects, a `do`/`while` condition with its body's locals); a use is an unresolved call/access without receiver whose name's innermost declaration is a failed destructured variable. Dropped: `COMPONENT_FUNCTION_MISSING` at the checker's position (the initializer; for a loop the `next()` call, whose LightTree source is the `in` expression) and `UNRESOLVED_REFERENCE` at the source range of such a use, both matched by factory and source range, and only when an error inside the destructured expression is reported that this destructuring does not drop itself. `Driver.destructuringOfUnresolved`, `destructuredVariables`, `DestructuredScope` and the brace counting are deleted (the import hint `unresolvedLibraryName` / `LibraryNames.extensionPackagesOf` stays); their unit tests are replaced by `DestructuringCascadeTest` (bridge, real analysis).
- Found while testing: the frontend reports a call of a non-function local (`val s = 1; s()`, an `Int` lambda or `catch` parameter) as `UNRESOLVED_REFERENCE` too, so shadowing must be exact; the tests cover shadowing by a nested `val`, a lambda parameter, a `catch` parameter, an object member, an error-typed `val` of another cause, and the `do`/`while` condition.
- Deviations from ticket/spec (+ ADR link): none. The diagnostics are dropped in the bridge (`Pipeline.collect`) rather than passed to the driver as ranges. ADR-0001: new table row and an "Amended in P-193" section.
- Findings / open questions added to docs/open-questions.md: Q539, Q540 resolved; Q544 (a destructured lambda parameter `{ (a, b) -> }` over a failed call, and `val (x, y) = ctx` of a dropped variable, keep their follow-up errors).
- Verification: `./gradlew goldenTest -Pcase=destructuring_unresolved_extension` PASS (unchanged, one error); new `destructuring_unresolved_scopes` (`'{'` literal, `"{"` string, non-error shadowing block, lambda, real `cancel` / `ctx` outside the scope reported) and `destructuring_unresolved_for` (hand-written `.err`) PASS; `unresolved_gokotlin_annotation`, `go_package_import_qualifier`, `chan_named_import`, `go_import_unbound`, `concurrent_named_imports`, `destructuring` PASS; `./gradlew :compiler:driver:test --tests '*UnresolvedLibraryName*'` 10/10 PASS (the two P-187 text-scan tests removed); `./gradlew :compiler:frontend-bridge:test` PASS (incl. 7 `DestructuringCascadeTest`). `grep` for the old helpers in code: empty. Docs: `docs/dialect.md` (the sentence on the dropped follow-up errors: scope, `for` loops); the docs-site pages (`guide/concurrency.mdx`, `reference/agents.md`) describe the declaration case only and stay correct, not republished.

