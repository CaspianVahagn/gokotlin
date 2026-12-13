# P-297 · `[]byte` parameters that Go allows as nil: `AEAD.Seal/Open` `additionalData` is still non-null (GK-075 rest)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/06-go-interop.md (nullability of Go parameters); P-236 |

## Goal
`gcm.seal(null, nonce, pt, null)` compiles (Go's common `Seal(nil, nonce, pt, nil)`).

## Scope
- in: find why P-236 ("`[]byte` parameters accept null") did not cover `additionalData` of `cipher.AEAD.Seal` / `Open` (interface methods? a rule limited to `dst`?); fix the rule so every `[]byte` parameter accepts `null` (nil is a valid empty slice), or list the exceptions with the reason
- out: other slice types

## Acceptance criteria
- [x] launcher/driver stub test: `seal(dst: ByteArray?, nonce: ByteArray, plaintext: ByteArray, additionalData: ByteArray?)` (or all `[]byte` params nullable, per the rule chosen)
- [x] golden: `aead.seal(null, n, p, null)` and `open(null, n, c, null)` round-trip, Go passes `nil`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-075 (minor), partly fixed by P-236; genki always passes an AAD, so no workaround site.

## Completion note (2026-12-13)
- Summary: root cause as P-236 noted: interface method parameters stay `ByteArray` so Kotlin overrides of `io.Writer` and the like keep compiling; `Seal`/`Open` `additionalData` was never nullable. Fix: curated `NIL_PARAM_DEFAULTS` (launcher `StubGen.kt`, `resolveNilParams`, `BindMethod.nilParams`) with `crypto/cipher.AEAD.Seal.additionalData` and `Open.additionalData`; the stub of the interface method, its `...Result` twin and overriding struct methods take `ByteArray?`. The JVM stub generator no longer exists (P-260), so the launcher is the single place (IDE and `gokt build`).
- Deviations: list instead of "every `[]byte` parameter" (would break `io.Writer`); ADR-0009 amendment P-297; `docs/dialect.md` updated. The docs site (`../gokotlinDocs`) is not touched in this tree copy.
- Findings: Q741, Q742 (5-column rows, the table has 5 columns).
- Verification: `goldenTest -Pcase=aead_nil_additional_data` and `go_nonnull_stdlib` pass; launcher `BindingTest` ("P-297 ...") passes; `launcherSync`, `launcherCheck`.
