# P-21 · Class model gaps, phase 2: what P-09 still reports

| Field | Value |
|---|---|
| Stage / WP | post-POC; from P-09 |
| Depends on | P-09 |
| Route | scout |
| Spec | docs/open-questions.md Q191 Q192 Q193 Q194; docs/adr/0017-class-model-gaps.md |

## Goal
The constructs that P-09 reports with a diagnostic (and two of its runtime shortcuts) compile to correct Go.

## Scope
- in: Q193 top-level and local `lateinit`; a `fun interface` with a default member or a superinterface as a SAM target; an enum entry body with its own property or `init` block; a companion implementing a supertype
- in: Q192 a companion `init { }` block, `ExceptionInInitializerError` for a panicking lazy initialiser, objects on `rt.ClassInit` (no deadlock on a self-reading initialiser, which is reported today, Q93)
- in: Q194 `ClassName@hash` with the Kotlin class name (open class, object, nested class)
- in: Q191 enum `init` code at the first use of the enum, if a program needs the order
- out: generics representation (P-17)

## Owner decisions (2026-12-03)
- Q191: enum `init` code **stays at program start** (Go `func init()`); enum entries remain Go `const`s. Document the difference from Kotlin (first use), no lazy enums.
- Q192 default accepted: a companion whose initialiser panics gives `ExceptionInInitializerError` on the first use and `NoClassDefFoundError` on later uses, as on the JVM (no re-run).

## Acceptance criteria
- [ ] one golden case per construct; the matching `*_unsupported` rejections removed or replaced by what stays unsupported
- [ ] Q191 Q192 Q193 Q194 dispositioned; `docs/dialect.md` updated; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
