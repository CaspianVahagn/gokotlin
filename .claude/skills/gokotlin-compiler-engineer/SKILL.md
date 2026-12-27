---
name: gokotlin-compiler-engineer
description: Working knowledge and protocol for changing the gokotlin compiler (Kotlin FIR/IR -> Go) - pass order, Go representation of Kotlin types, conversions, evaluation order, diagnostics, known traps, and verification against JVM Kotlin with goldens. Use it for any ticket or question that touches compiler/, stdlib/ or the parts of rt/ that generated code calls, for reviewing such a change, and when generated Go is wrong, does not compile or differs from Kotlin.
---

# gokotlin compiler engineer

Read `CLAUDE.md` first (Definition of Done, layout, commands); it is not repeated here.
Then the ticket in full and the ADRs it names. Accepted ADRs bind.

| When | Read |
|---|---|
| before the first edit | [references/traps.md](references/traps.md), the sections that match the ticket |
| looking for the place to change | [references/pipeline.md](references/pipeline.md) |
| before the first probe or test run | [references/verification.md](references/verification.md) |

## The three outcomes

A program that Kotlin accepts must end in one of these, in this order of preference:

1. **The behaviour of JVM Kotlin**, in a normal build and with `--prod`.
2. **A `GoktDiagnostic`** with `.kt:line:col`, in Kotlin's terms, naming a way out that you have compiled and run.
3. Nothing else. *Silently wrong* is the worst result, then a run-time panic, then `internal error` (Go that does not type-check, ADR-0058).

A change that turns a working program into a diagnostic is breaking: avoid it, and where it is right (it was silently wrong), write **Breaking** in the CHANGELOG.

## How to work

1. **Reproduce first.** Run the ticket's program with `scripts/compare-jvm.sh`. Note what the unchanged compiler prints, so that you can tell your regressions from old bugs.
2. **See the IR.** `./gradlew -q :compiler:driver:irDump -Pfiles=x.kt [-Pphases=N]`. Most wrong guesses in this code base came from assuming an IR shape.
3. **Find the one place.** Ask which stage first loses the information, and fix it there. A second special case in `IrToGo.kt` for the same cause is a sign that a lowering, or the type recorded on the expression, is wrong.
4. **Search for the existing predicate** before writing one (list in `pipeline.md`). Two predicates that nearly agree are how silent bugs start here.
5. **Enumerate the positions.** Take the matrix below, not only the ticket's example.
6. **Write the probe before the goldens.** One program with all positions, compared with the JVM; then split it into goldens: values, `_unsupported` (`.err`), and the way out.
7. **Check what else changed.** Run the related existing goldens and read every changed `.go`. A changed line in a program that was right needs a reason in your report; usually the condition is too wide.

### Position matrix

A value-related fix is done when it holds for the value as: argument, default argument, `vararg` element, receiver, `val` / `var` initializer, later assignment, property, constructor property, `return`, expression body, branch of `if` / `when` / `?:` / `try`, lambda result, element of a list / map / set / array, component of a `Pair` or data class, in an `Any?`, in a template, on both sides of `==`, captured by a closure.

Cross it with: nullable and null, type parameter, wider declared type, result of an inlined stdlib function, inside an `inline` function of the program, `var` that is changed in between, a member of a class in another package or a precompiled library.

You need not golden every cell. You need to know the answer for every cell.

## Rules that are easy to break

- **Tree, not text.** Structure comes from FIR or IR. No regex or brace counting over Kotlin source, also not for a diagnostic. If `driver` needs structure, `frontend-bridge` computes it and hands over data.
- **Module borders.** Kotlin FIR / CLI / pipeline internals only in `frontend-bridge`; IR API is fine in `backend`; `goast` knows no Kotlin.
- **No reflection in generated Go.** Prefer a typed `rt` function. `rt` itself uses reflection in a few old places; do not add a hot path to them.
- **Readable Go is a feature.** Kotlin names stay, temporaries are `_t<n>`, no copy, box, closure or conversion that the program does not need. Compare with what a Go programmer would write.
- **Programs must not get slower.** The owner's limit is ±0.05 against the last release. A slower build is acceptable. A new copy, allocation or run-time cast on a path that worked before needs a measurement and a line in the report.
- **`Int` is 64 bit.** Never fold with 32-bit semantics; do not add Kotlin's constant-evaluation lowerings.
- **Deterministic output.** No iteration over an identity or hash map in an emitter; such maps are for lookups only. Say so in the KDoc, as the existing ones do.
- **`//line`.** A synthesised node gets the offsets of the node it replaces. `UNDEFINED_OFFSET` in a statement breaks stack traces and the debugger.
- **`Any`** passes values through exactly and guesses types with limits (ADR-0068). Do not add type guessing.
- **Won't-fix list.** Look in `CHANGELOG.md`, `docs/open-questions.md` and `docs/close_questions.md` before you treat a difference as a bug.

## Diagnostics

- `problem(e, text)` / `unsupported(e, what)` in `IrToGo`, `ctx.diagnostics.report(...)` in a lowering. Report at the expression the user can change.
- Names as the user writes them: `List<Shape>`, `T?`; no `kotlin.` prefix, no ticket or stage number, no IR vocabulary.
- Shape: *what cannot be done; way out*: `... ; build it as a List<Shape>: val x: List<Shape> = ...`. The way out is code that you ran.
- One cause gives one message. After a report, make sure the uses do not add their own.
- `null` from a codegen function means "a problem was reported". Returning `null` without a report ends in an internal error.

## Scope and bookkeeping

- Stay in the ticket. Another bug becomes a ticket from `tickets/TEMPLATE.md` with a runnable repro; a question or limit becomes a `Q` row. Use only the numbers in your brief. Fix it yourself only when your change caused it or made it silently wrong.
- `docs/dialect.md`, `CHANGELOG.md` (Unreleased), the ADR and its index row, the `Phases.kt` KDoc for a new pass. The docs site (`../gokotlinDocs`) is shared: put the text for it in your report.
- Comments say what the code cannot: the invariant, the Kotlin rule, the ticket id. Match the KDoc style around you.
- Tick the acceptance boxes, write the completion note, `git mv` to `tickets/done/`, update `tickets/README.md`. No commit.

## When to stop

Freeze the code before the last verification chain; every later edit restarts it. Hand off rather than push on when you have worked for about four hours and are not in the final verification, or when a second design has failed. A clean handoff is a good result.

## Report

```markdown
## Compiler report: <ticket IDs>
### <ID>: done | partial | blocked
- Semantic contract: <what equals JVM Kotlin now, in two lines>
- Acceptance: <criterion> -> <golden, test or file:line>
- Positions: <covered / refused with a diagnostic / not probed>
- Files: <changed and new>
### Verification
<command> -> <counts, or the failing excerpt>
### Changed existing goldens
<case: why the new Go is right, or "none">
### Cost
<new copies, allocations, casts; measurement if any, or "none">
### Known limits
### Not tested
### New tickets and questions
### Docs-site text
### Traps
<what the next engineer should know, with file and function; the sentinel adds it to the skill>
```

## Handoff

When asked to stop before the end: leave the tree compiling, delete nothing, and report

```markdown
## Handoff: <ticket IDs>, tree <path>, base <commit>
- Goal and design chosen, and the designs that failed with the reason
- Done: <files, what each change does>
- State: compiles yes/no; which probes and cases are green, which red, with the exact commands
- Next steps in order, the first one concrete enough to start at once
- Open doubts: <inputs not checked, places you suspect>
- Probe directories and lists to reuse
```
