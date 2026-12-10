# P-166 · Bind Go `[]byte` as `ByteArray` (GK-036)

| Field | Value |
|---|---|
| Stage / WP | binder stubs, genki findings 2026-12-10 |
| Depends on | P-154, P-160 (same `TypeMapper` code) |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-036"; `docs/dialect.md` "Bytes" (P-151, S5-07); ADR-0009; owner decision 2026-12-10 |

## Goal
A Go `[]byte` parameter / result / field is `ByteArray` in the stub (same Go type `[]int8` either way, no conversion added), so `unmarshal(line.toByteArray(), env)`, `w.write(s.toByteArray())` and `String(marshal(x))` / `marshal(x).decodeToString()` work with plain Kotlin.

## Scope
- in: `TypeMapper.slice` (and arrays `[N]byte`, func values with `[]byte`, `[][]byte`, `Result` twins); field position (`MutableList<Byte>` today) -> `ByteArray`.
- in: keep the `List<Byte>` helpers (`bytes()`, `List<Byte>.decodeToString()`, `asList()`, `toByteArray()`) working; add whatever `ByteArray` equivalents are missing so the documented idioms compile.
- in: ADR-0009 amendment (or new ADR), `docs/dialect.md` (lines ~88, 1629, 1668, 1699-1705), docs site `interop/` + `reference/agents.md`; migration note for users (code that typed bindings as `List<Byte>` breaks).
- in: regenerate binding goldens; fix e2e projects, launcher, tests.

## Acceptance criteria
- [ ] StubGeneratorTest / binding golden pins `[]byte` -> `ByteArray` in parameter, result, field and func-value positions
- [ ] golden/e2e: `json.unmarshal(s.toByteArray(), v)`, `String(json.marshal(x))`, `w.write(s.toByteArray())` build and run
- [ ] `./gradlew goldenTest e2eTest launcherCheck` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
