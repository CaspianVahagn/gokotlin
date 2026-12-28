# P-799 · A named Go slice type with methods (`net.Buffers`) cannot be filled

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | ADR-0009, P-316 |

## Goal
A `net.Buffers` can be made from a list of byte arrays and written with one system call.

## Scope
- in: `val b: Buffers = chunks` and `Buffers(chunks)` of a `List<ByteArray>` are refused, and there is no `add`: the only `Buffers` a program can make is empty
- in: look at the other named slice types with methods of the Go library and decide on one rule for them
- out: named maps (`http.Header` keeps its Go methods, Q788)

## Deliverables
- `bind/`, `compiler/backend` – the constructor and `add`
- golden and interop test, `docs/dialect.md`, docs site

## Acceptance criteria
- [ ] `Buffers(listOf("hello\n".encodeToByteArray())).writeTo(stdout)` prints `hello`
- [ ] The bytes are not copied
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Finding NG-021 of nats-gokt (2026-12-24), never taken over; reproduced with 0.21.0-alpha: `Initializer type mismatch: expected 'Buffers', actual 'List<ByteArray>'` and `Too many arguments for 'constructor(): Buffers'`.
- No program needs it now.

## Completion note
