# 0046 · Go struct embedding from Kotlin: `@GoEmbedded`

## Status

Accepted

## Date

2026-12-10

## Context

P-153 (genki finding GK-016): a JSON envelope `{v, type, ts}` must be flattened into each message. Go does this with an embedded struct (`type Msg struct { *Envelope; Payload string }`), which `encoding/json` (and yaml, toml) flatten. A Kotlin class had no way to say "anonymous field", so programs spliced JSON strings. Program classes are pointers (`*Envelope`, D11), a bound Go struct is a pointer too (`*protocol.Envelope`), an open class is two Go types (interface plus `EnvelopeBase` struct, ADR-0002), and a struct tag on an embedded field makes `encoding/json` treat it as a named field. `@GoEmbed` (ADR-0041) already means embedded files and stays distinct.

## Decision

1. **Annotation** `gokotlin.GoEmbedded` (`stdlib/src/gokotlin/GoEmbedded.kt`), target property, no parameters. The property is a public class member (constructor or body) with a backing field and the default accessors.
2. **Pointer embedding.** The Go field is the anonymous field of the property's Go type: `*Envelope` for a program class, `*protocol.Envelope` for a bound Go struct (a Kotlin class value is already that pointer). `encoding/json` flattens an embedded pointer, skips a nil one when marshalling and allocates it when unmarshalling. A value embedding (`Envelope`) is not offered: Kotlin holds the pointer and sharing semantics must not change (`c.env === back.env` stays true).
3. **Names.** The Go field name of an embedded field is its type name, so `names.field(property)` returns `Envelope` for `@GoEmbedded var env: Envelope`. Every access (get, set, constructor, `copy`, `equals`, `hashCode`, `toString`, map key struct) goes through that name: Kotlin `m.env.v` is `m.Envelope.V`. Kotlin sees no promoted members (`m.v` does not compile); Go code does.
4. **Nullable** types are allowed: `Envelope?` is the same `*Envelope` with `nil` as `null`; absent means nil on marshal, allocated on unmarshal.
5. **Allowed types:** a final class of the program (data classes included) and a Go struct of a binding. Errors (GoktDiagnostic, `.kt:line:col`): any other type (primitive, collection, enum, object, value class, interface, Go interface or named non-struct), an open, abstract or sealed class (two Go types: the interface would not flatten), a non-public property, a custom accessor, `by`, `lateinit`, a property that overrides an interface member (the Go field has no property-name to carry the accessor).
6. **Clashes.** Go: the shallower name wins and the same depth is ambiguous, so `encoding/json` hides or drops fields silently. Errors: two `@GoEmbedded` properties of the same type; two embedded types that promote the same exported field name; an exported field the embedded type promotes (also through its own embedded fields) that the outer class declares itself; the type name equal to another field or method of the outer class (`Envelope` property next to `@GoEmbedded e: Envelope`). Promoted methods that an outer method shadows are legal Go and invisible to Kotlin (a data class's `Copy` is on both): not reported. Field names of a bound Go struct are not checked (no member list in the model).
7. **Tags.** A `@GoTag`/`@GoTags`/`@GoTagRaw` on the embedded property is an error: a tag makes the field a named field to `encoding/json` and stops the flattening. The class-level `@GoTags` does not apply to the embedded field (it is written without a tag), so it counts for no tagged field. The embedded class carries its own `@GoTags`.
8. **Data classes.** `equals`, `hashCode`, `toString`, `copy` and `componentN` use the property as before (the field read is `Envelope`); `copy` shares the embedded object, as it shares any property object.
9. **Out of scope:** embedding interfaces, using promoted methods to implement Kotlin interfaces, value embedding.

## Consequences

- JSON envelopes and similar shapes need no string splicing. The annotation is picked up by the `(import gokotlin.X)` hint of P-148 automatically.
- Kotlin keeps its model (no promoted members); Go consumers see promoted fields.
- Documented in `docs/dialect.md` (classes and struct tags), the docs site interop page `interop/struct-tags` and `reference/agents`.
- Goldens `go_struct_embedding`, `go_struct_embedding_errors`.

## Alternatives rejected

- Value embedding (`Envelope`): copies on construction and breaks reference identity of Kotlin objects.
- Allowing a tag on the embedded property with the meaning "named field": possible with `@GoTag.Json("env")` as a plain named property, so the annotation would be pointless; an error is clearer.
- Embedding open classes: the interface type does not flatten; the base struct (`EnvelopeBase`) is an internal piece.
- Rejecting nullable types: an optional envelope is a real use and costs nothing.
