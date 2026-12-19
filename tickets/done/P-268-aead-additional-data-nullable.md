# P-268 · `null` for a `[]byte` parameter of a Go interface method (`cipher.AEAD.Seal(nil, nonce, pt, nil)`) (GK-075 rest)

| Field | Value |
|---|---|
| Stage / WP | genki findings (2026-12-11, partly fixed in P-236) |
| Depends on | — |
| Route | scout |
| Spec | ADR-0009 amendment P-236 (`[]byte` parameters), ADR-0048; `tickets/done/P-236-binder-nullability-defaults.md` (deviation: interface methods keep non-null parameters); genki `docs/gokotlin-findings.md` GK-075 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; corner case, see Notes.

## Goal
A call of a Go interface method may pass `null` to a `[]byte` parameter (Go's common `Seal(nil, nonce, pt, nil)`), while a Kotlin class implementing that Go interface can still override with `ByteArray`.

## Scope
- in: P-236 kept interface-method `[]byte` parameters non-null so that `override fun write(p: ByteArray)` keeps compiling. Options to decide and implement: (a) `ByteArray?` in the interface stub and accept a non-null override (does Kotlin allow narrowing a parameter? no: find a frontend-side rule or an overload); (b) a second stub overload / extension for callers with nullable `[]byte` parameters (`seal(dst: ByteArray?, nonce, pt, additionalData: ByteArray?)` as an extension that maps to the same Go call); (c) built-in list of known interface methods (`cipher.AEAD.Seal/Open`, `hash.Hash.Sum`) whose callers get nullable parameters. Pick with a short ADR-0009 amendment.
- out: other parameter kinds.

## Acceptance criteria
- [x] golden: `gcm.seal(null, nonce, pt, null)` and `open(null, nonce, ct, null)` compile and run; a Kotlin class implementing a Go interface with a `[]byte` parameter still compiles (existing goldens unchanged)
- [x] ADR-0009 amendment, docs/dialect.md
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified 2026-12-13 on v0.7.0-alpha, but a corner case: one known API family (`cipher.AEAD`, maybe `hash.Hash.Sum`) and a trivial workaround; lowest priority of the genki batch, a candidate for won't fix (then into `CHANGELOG.md`).
Today the stub has `additionalData: ByteArray`, giving `Null cannot be a value of a non-null type 'ByteArray'.` Workaround in genki: always pass an AAD / `ByteArray(0)` (`vault/Vault.kt`, `vault/Keys.kt`).

## Completion note (2026-12-19)
- Summary: already delivered by P-297 (option c, curated `NIL_PARAM_DEFAULTS`: `crypto/cipher.AEAD.Seal/Open.additionalData`; `dst` was nullable since P-236 through the append-style rule). Golden `aead_nil_additional_data` runs `gcm.seal(null, nonce, pt, null)` and `gcm.open(null, nonce, ct, null)`; ADR-0009 P-297 amendment and `docs/dialect.md` already describe it. Other options rejected: (a) Kotlin cannot narrow an override parameter, (b) an extension overload is shadowed by the member and adds stub bloat. A general rule for all interface `[]byte` parameters would break `override fun write(p: ByteArray)`; further entries are Q741.
- Deviations: no code change in this ticket.
- Verification: `./gradlew goldenTest -Pcase=aead_nil_additional_data` PASS.
