# P-09 · Class model gaps (phase 1: the features a program hits first)

| Field | Value |
|---|---|
| Stage / WP | S3 (plan), post-POC; refined 2026-12-02 |
| Depends on | R-01, P-16 (same files: ClassCodegen, GoNames) |
| Route | scout |
| Spec | docs/open-questions.md Q13 Q85 Q87 Q89 Q92 Q93 Q94 Q107 Q116; docs/adr/0002-inheritance-lowering.md; docs/dialect.md "Enums", "Classes", "Objects" |

## Goal
Enum entries with bodies, SAM conversion to `fun interface`, checked `lateinit`, lazily initialised companions, and a default `toString`/`hashCode` compile to correct Go instead of being reported unsupported.

## Scope
- in: Q13/Q89 enum entries with a body and abstract enum members (`ADD { override fun apply(...) }`), an enum `init { }` block / secondary constructor
- in: Q87 SAM conversion of a lambda to a Kotlin `fun interface` (`Check { it > 0 }`, and passing a lambda where the `fun interface` is expected)
- in: Q85 `lateinit var` read before the first write throws `UninitializedPropertyAccessException`; `::x.isInitialized`
- in: Q92 a companion `val` with a non-constant initialiser runs on first use of the companion (as Kotlin's class init), not at Go package init; Q93 an object initialiser that reads its own object: a `.kt:line:col` diagnostic instead of a deadlock
- in: Q107 default `toString()` (`ClassName@<hex>`) and `hashCode()` (identity) of a class without an override
- in: Q116 members of an exception subclass named `Kind`, `Message`, `Cause`, `Stack`, `Unwrap`, `Error`, `String` get a renamed Go name (reserved in `GoNaming`), no Go compile error
- in: Q94 check whether it is obsolete after P-16; if not, report the object at the use site
- out: generics representation (Q47 Q88 Q112 Q113 Q115 Q124 Q128) -> P-17

## Acceptance criteria
- [ ] golden cases: `enum_entry_bodies` (abstract member, overriding entries, `when`, `values()`), `enum_init`, `fun_interface_sam`, `lateinit_check` (throws, `isInitialized`, caught in `try`), `companion_lazy_init` (output order matches Kotlin/JVM), `default_tostring` (stable part of the output only; the hash is not in `.out` verbatim), `exception_member_names`
- [ ] `*_unsupported` goldens updated: rejections that are now supported are removed or replaced by what stays unsupported; Q93 has a diagnostic case
- [ ] existing golden `.go` byte-identical except where a now-supported construct changes output (named in the completion note)
- [ ] Q13 Q85 Q87 Q89 Q92 Q93 Q94 Q107 Q116 dispositioned; `docs/dialect.md` updated; Definition of Done (CLAUDE.md) satisfied

## Notes
- Each enum entry with a body becomes its own Go type implementing the enum's interface (ADR-0002 style); decide with an ADR if the enum representation changes (next free ADR number at the time).
- `fun interface`: a generated func type with the one method (`type checkFunc func(int) bool; func (f checkFunc) Check(x int) bool { return f(x) }`), as Q87 suggests.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
