# P-641 · The IDE reports errors in the stdlib and in binding files

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.20.0-alpha |
| Depends on | P-499, P-540 |
| Route | sentinel |
| Spec | docs/ide.md, ADR-0066 |

## Goal
A project without errors has none in IntelliJ.

## Evidence (`./gradlew -p gradle-plugin check` on 63fb4996, 2026-12-26: 8 of 41 tests fail)
- `stdlib/kotlin/collections/ArrayDeque.kt:10:36 conflicting overloads`: the private constructor `()` of the class and the function `ArrayDeque()` (since P-499).
- `bindings/go/net/url.kt:24:16 'error' hides member of supertype 'Error' and needs an 'override' modifier`, the same in `database/sql/driver`, `encoding/json/jsontext`, `log/slog`: since P-540 a Go type has the interfaces it implements as supertypes, and its members keep their own text on purpose (parameter names, nullability).

`gokt` itself does not run these checks, so builds were not affected and no golden showed it.

## Completion note
- Date: 2026-12-26
- Summary: the stub files also suppress `VIRTUAL_MEMBER_HIDDEN` (`STUB_FILE_SUPPRESS`); the private constructor of `ArrayDeque` has a parameter, so it no longer conflicts with the function `ArrayDeque()`.
- Verification: the 8 failing plugin tests pass, 0 IDE errors in their results; `StubGeneratorTest` passes.
- Finding: the plugin tests are not part of `check`, so the errors stood in master since P-499 and P-540 without a failing gate.
