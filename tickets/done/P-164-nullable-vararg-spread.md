# P-164 · Nullable vararg spread into a Go variadic (GK-026)

| Field | Value |
|---|---|
| Stage / WP | binder stubs / diagnostics, genki findings 2026-12-10 |
| Depends on | P-154 (decides the nullability of `vararg cmds: Cmd`) |
| Route | drone |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-026" |

## Goal
`fun batch(vararg cmds: Cmd?): Cmd? = tea.batch(*cmds)` compiles to `tea.Batch(cmds...)`: a Go variadic of func / interface / pointer element type accepts nil elements.

## Scope
- in: verify after P-154; if the stub is still `vararg cmds: Cmd`, make variadic elements of func / interface / pointer types nullable in the stub (all positions Kotlin passes), consistently with P-154's decision.
- in: if a case stays rejected, the error says the element nullability, not `CapturedType(...)`.

## Acceptance criteria
- [ ] golden or e2e with the probe above against bubbletea (or a test package with `func Batch(cmds ...Cmd) Cmd`) green
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `compiler/driver/.../stubgen/PackageStub.kt` `variadicElement`: the element of a Go variadic of func / interface / pointer type is nullable in a parameter Kotlin passes (`vararg cmds: Cmd?`), a literal func element is `(…)?`; `List<Cmd>` elements unchanged. StubGeneratorTest (P-154 case updated, new P-164 case); golden `go_nullable_vararg` (`io.MultiWriter(ws...)` from `vararg ws: Writer?`); e2e `bubbletea_showcase` builds with `vararg cmds: Cmd?`. `docs/dialect.md` rule 1, docs site `interop/bindings.mdx`.
- Deviations from ticket/spec (+ ADR link): reverses P-154's decision that variadic elements stay non-null (bubbletea's `Batch` drops nil commands; Go variadics of these kinds accept nil). Golden uses `io.MultiWriter` instead of bubbletea.
- Findings / open questions added to docs/open-questions.md: none
- Verification (2026-12-10, stable tree): `goldenTest` 387/388 before the last `.err` was written, then the case PASS; `:cli:test` (CliTest 36/36, InitTest 5/5) PASS; `launcherSync` + `launcherCheck` PASS; `e2eTest` 23/23 PASS; `./gradlew build` PASS.
