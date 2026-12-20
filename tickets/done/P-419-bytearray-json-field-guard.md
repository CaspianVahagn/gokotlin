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
- [x] golden `bytearray_json_field`: `@GoTags("json") class Msg(val body: ByteArray)` marshals to `{"body":"eA=="}` and unmarshals back (option a), or the warning `.warn` (option b)
- [x] the decision and its reason in the completion note and dialect.md (Bytes); docs site
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: proposed text handed to the sentinel, not edited here)

## Completion note (2026-12-20)

- Decision: option (a). The struct field of a public `ByteArray` / `ByteArray?` property of a class with struct tags is Go `[]byte`; Kotlin reads it through the `[]int8` view `rt.Int8s(m.Body)` and stores the `[]byte` view of the value (`rt.Bytes(b)`, `b` itself for `rt.Int8s(b)`, `[]byte(s)` for `s.toByteArray()`), no copy, nil = null both ways. Reason: (b) would leave the base64 gap the owner wanted closed, and (a) breaks no hard constraint: we are pre-beta (stable Go = exported API only after beta), the change is confined to the field (constructor parameters, methods, functions keep `[]int8`), and the decision reads only declarations (class annotations, the property), so every file of a program and a program compiled against a library header (P-198, which keeps non-private declarations and their annotations) give the field the same Go type.
- Rule ([TaggedBytes](../../compiler/backend/src/main/kotlin/gokotlin/backend/codegen/TaggedBytes.kt)): the class is a final `class` of the program (data and generic classes included; not a value class, enum, object, companion, stub), it has struct tags (`hasStructTags`: `@GoTags` / a preset on it, or a tag annotation on a non-private property; shared with P-340's `GoNilReads`), the property is public with default accessors and an exported field (`GoNameRules.hasAccessorMethods` false: no override, custom accessor, `lateinit`, open class). Every other ByteArray field is unchanged (byte-identical Go).
- Sites: field type (`declType`), every store (`exprInto`: constructor literal, `IrSetField`; the default setter call in `callStatement`), every read (`IrGetField`, the default getter read in `ClassCodegen.call`, the erased-interface member `DataAny()` of a star-projected generic class), `ptr(m.body)` (`rt.Int8sPtr(&m.Body)`, new rt function with a table-driven test; given to Go's `any` it is `&m.Body` again).
- Exported API: an exported tagged class has `Body []byte` while `NewMsg(body []int8)` keeps the parameter (golden `bytearray_json_field_export`, dialect.md Export section bullet).
- Goldens: new `bytearray_json_field` (marshal `{"body":"eA=="}` and unmarshal back, `var` in the constructor and body, nullable, private property stays `[]int8`, element writes through the view, `+=`, JSON null into `ByteArray` / `ByteArray?`, `ptr(field)` to `json.Unmarshal`, the field to a Go `[]byte` parameter and to `any`, a class tagged by one property, a generic class read through `Box<*>`, an untagged class still `[120]`), `bytearray_json_field_export`; updated on purpose: `go_nil_slice_callbacks`, `nil_slice_copies` (their tagged `Doc` has a `ByteArray` property; output unchanged).
- Deviations: no data class in the golden: a data class with an array property does not compile at all (pre-existing, tagged or not), Q1070. dialect.md updated (Bytes, Struct tags, Go reflection hazard, Export types); docs site text handed to the sentinel.
- Findings: Q1070.
- Verification: `goldenTest -Pcase=` bytearray_json_field, bytearray_json_field_export, go_nil_slice_callbacks, nil_slice_copies (updated), docs_interop_examples, go_bytes_bytearray, go_struct_embedding, go_struct_embedding_errors, json_dsl, json_null_warning, null_collection_elements, go_tags, go_tags_multi, go_tags_errors, bytearray_any_boundary, bytearray_view, value_class_multi_field_uses, http_client, byte_builder_nullable, fixed_size_array_table, nullable_arrays, export_types: pass; `goldenProdTest -Pcase=bytearray_json_field` pass (`bytearray_json_field_export` SKIP by design: export cases are never prod); `:compiler:backend:test` pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` pass.
