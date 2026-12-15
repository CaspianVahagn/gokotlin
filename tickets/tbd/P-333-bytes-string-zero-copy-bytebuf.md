# P-333 · Bytes: read-only zero-copy `ByteArray` ↔ `String`, a growable byte buffer (MK-01, MK-02)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | scout (stdlib / intrinsics) + ADR amendment |
| Spec | ADR-0053 (byte ranges), docs/dialect.md (strings, bytes) |

## Goal
Parsers written in gokotlin can look up a `String` key from bytes and append to a byte buffer without the copies Go code avoids.

## Scope
- in: MK-01: an explicit, clearly named read-only conversion (e.g. `bytes.unsafeString()` → `unsafe.String`, and the reverse) with the hazard documented, or justify won't-fix (then CHANGELOG Won't fix). Map lookups by `decodeToString(a, b)` already avoid the copy (P-312); measure what remains in goktmark. MK-02: `ByteArray` append / a `ByteBuilder` over Go `append` (today goktmark has its own `util.ByteBuf`).
- out: general `[]byte` aliasing semantics.

## Acceptance criteria
- [ ] goldens for both; dialect.md / docs site; ADR-0053 amendment for the unsafe conversion decision.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-333, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
