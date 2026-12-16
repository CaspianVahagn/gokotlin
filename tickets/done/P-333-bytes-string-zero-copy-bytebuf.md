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
- [x] goldens for both; dialect.md / docs site; ADR-0053 amendment for the unsafe conversion decision.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-333, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note
- Date: 2026-12-16
- Summary: MK-01 done (not won't-fix): `ByteArray.unsafeString()` / `unsafeString(from, to)` and `String.unsafeBytes()` (`rt.UnsafeString` / `rt.UnsafeBytes`, stdlib Array.kt / text/Strings.kt). Micro-benchmark: copy 21 ns / 1 alloc (16 B), 80 ns (256 B); unsafe 0.7-0.8 ns / 0 allocs; goktmark has ~25 call sites on per-node paths (Value.str, writeString, render). MK-02 done: `ByteBuilder` as Go `*rt.ByteBuilder` (rt/bytebuilder.go, TypeMapper `kotlin.text.ByteBuilder`, stdlib text/ByteBuilder.kt). ADR-0053 amendment, dialect.md paragraph, CHANGELOG.
- Deviations: ByteBuilder is a Go type in rt (like StringBuilder) rather than a Kotlin class, since stdlib classes with bodies have no Go mapping; the generated Go is `b.AppendByte(c)` with `append` inside the rt method. goktmark workarounds not removed (brief: do not edit goktmark).
- Findings: none.
- Verification: goldenTest -Pcase=bytes_unsafe_string, byte_builder, bytearray_view pass; :stdlib:checkStdlib pass; rt gofmt/vet/test pass.
