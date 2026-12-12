# P-243 · Fewer temporaries around nullable values: no `else` after a jump, no copy of a plain local, no `= nil`, `*v` after a nil check, temporaries renumbered

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | P-242 (same lowering; run after it) |
| Route | major |
| Spec | `ExpressionToStatementLowering`, the elvis / safe-call lowering, `IrToGo` statement printing |

## Goal
The Go for `?.`, `?:`, `?: return`, `!!` reads like hand-written Go.

## Scope
- in: (1) `if c { ...; return } else { B }` → `if c { ...; return }; B` whenever the `if` branch cannot complete (return/panic/break/continue) — genki 188, goldens 16; (2) no `_tN := local` copy when the operand is a `val`, a parameter, or a `var` that cannot change during the expression — genki 180, goldens 224; (3) drop `_tN = nil` where `_tN` was just declared with its zero value — genki 222, goldens 240; (4) `rt.Deref(v)` directly after `if v != nil` (or in its non-nil branch) → `*v` — genki 91; (5) renumber `_tN` per function after lowering so they are dense (`_t1, _t2, ...`).
- out: map lookups (P-244), try/catch (P-246).

## Acceptance criteria
- [ ] each of the five counts reported before/after; (1), (3), (5) to zero, (2) and (4) to near zero
- [ ] `.out` of every golden unchanged; the `!!` NPE message and the safe-call single evaluation are kept (a golden with a side-effecting receiver)
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Seen in the docs pilot (DOC-05): `ShippingLabel`, `CustomerCity`, `ParsePort`.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

## Completion note
- Date: 2026-12-12
- Summary:
  - (1) No `else` after a jump. This is done in P-242's branch walk (`ExpressionToStatementLowering.branches`/`chainOf`): a chain whose branches all jump is split into `if a { return }; ...`. An `else` block is only flattened when the names it declares are unique in the function (`DeclaredNames`).
  - (2) No copy of a plain local: `ExpressionToStatementLowering.inlineCopies`, before the lowering. A compiler temporary `val tmp = x` is replaced by `x` when `x` is a parameter or `val` of the same Go type, or a `var` that nothing after the copy assigns. A `var` that a lambda assigns is replaced only when no call follows, and a temporary read inside a lambda is kept. Two more forms count as copies: a smart cast `x as T` of a nilable `T?` (class, interface, collection, function: the same Go value; not a box or a type parameter), and an identity view `xs.asList()` (`@GoIntrinsic("$0")`).
  - (3) No `= nil` right after `var x T`. `codegen/GoTidy.kt` is a new pass on the Go AST of each file (`IrToGo.generateFile`). It drops `x = nil` while `x` is still provably zero: the branches of the next `if`/`switch`, past statements that do not name `x`, past loops whose only writes are followed by a jump out (`_t5 = rt.Ptr(it); break loop3`), and into a loop that runs once (`for { ...; break }` with no `continue` to it). In a function with a `goto` only the first rule applies. An emptied `then` becomes the negated test.
  - (4) `*v` after a nil test. In `IrToGo`, `assuming`/`nonNullFacts`/`knownNonNull` collect what an `if` test, an `&&`, an `||` or an `else` proves: a `val`, an unassigned parameter, or a final field of one (fir2ir's data class `hashCode`). `x!!` is then `*x` (box) or `x` (reference), and the `hashCode` of a nullable field is `rt.HashString(*t.Tag)`.
  - (5) Dense numbering. `GoTidy.Renumbering` renames the `_t<n>` of every function (literals included), one to one, in order of appearance. It is skipped when the file has a package-level `_t<n>`, which cannot happen because GoNames escapes user `_t1` to `_t1_`.
- Deviations from ticket/spec (+ ADR link): none. (1) landed in P-242's code.
- Findings / open questions added to docs/open-questions.md: none.
- Verification:
  - `./gradlew goldenTest -PupdateGolden`: 471 passed; no `.out` changed.
  - New golden `nullable_temps`:
    - a side-effecting safe-call receiver is evaluated once (`fetch` printed once per call);
    - `!!` keeps its NullPointerException (`mustName`, caught);
    - a `var` copy is kept when the code after it assigns the source (`bump`), and when a lambda assigns it before the read (`viaLambda`: "a! z");
    - `!!` after a test (`sumPresent`, `lengths`, `pick`) and the data class `hashCode`.
  - `GoTidyTest` (8 cases, incl. negative ones: a test naming the variable, a write not followed by an exit, a `continue` to the loop, a `goto`, `&x`, a package-level `_t`). `:compiler:backend:test`: green. `launcherSync` + `launcherCheck`: OK.
  - Counts over the same 399 golden files as the baseline (new cases excluded), measured with the owner's script:

    | Measure | Baseline | After P-242 | After P-243 |
    |---|---|---|---|
    | (1) else after a jump | 16 | 0 | 0 |
    | (2) `_tN := ident` | 224 | 224 | 61 |
    | (3) `_tN = nil` | 240 | 198 | 1 |
    | (4) `rt.Deref(` | 27 | 27 | 18 |
    | (5) functions with non-dense `_tN` | 92 | — | 0 |
    | lines | 73768 | 72882 | 71895 |
    | non-`//line` lines | 51333 | 50799 | 50202 |

  - Of the 61 copies left: 22 copy a package-level property (a getter call that may change, not a local), 8 are the old value of a postfix `i++` (needed), 10 copy another temporary, and the rest are views over a vararg of an interface or type parameter, whose Go type TypeMapper does not know. The one `= nil` left is in a `catch` (the `try` may have set the variable before the panic). The 18 `rt.Deref` left are `!!` without a test.
