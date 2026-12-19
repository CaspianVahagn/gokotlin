# P-419 · ByteArray in a JSON-tagged class is base64 as in Go (Q588 guard)

| Field | Value |
|---|---|
| Stage / WP | open-questions decisions (owner 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | D3, P-166, P-235; docs/dialect.md (Bytes, `@GoTags`); ADR on ByteArray = `[]int8` |

## Goal
ByteArray stays Go `[]int8` (Q588 closed by design), but the one place users hit the difference is guarded: a `ByteArray` property of a class with `@GoTags("json")` (or any struct tag Go reads by reflection) is encoded by `encoding/json` as base64 like a Go `[]byte`, not as a number array `[120]`.

## Scope
- in: decide between (a) the struct field is `[]byte` (the property's getter / setter convert, `rt.Bytes` / `rt.Int8s` are views of the same memory, no copy) and (b) a compile warning at such a property naming the workaround. Recommended (a) if the field is not part of the exported API shape (check `gokt export` / the exported field types policy: stable Go for beta = exported API) else (b). Also `ByteArray?` and the decode direction (`json.Unmarshal` into the class).
- out: ByteArray in a `List<ByteArray>` / `Any` given to reflection (stays documented, Q588); `[]byte` as the general representation (rejected).

## Acceptance criteria
- [ ] golden `bytearray_json_field`: `@GoTags("json") class Msg(val body: ByteArray)` marshals to `{"body":"eA=="}` and unmarshals back (option a), or the warning `.warn` (option b)
- [ ] the decision and its reason in the completion note and dialect.md (Bytes); docs site
- [ ] Definition of Done (CLAUDE.md) satisfied
