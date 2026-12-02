# 0016 · Go struct tags without escaping: `@GoTag(key, name, options)`, typed shortcuts, `@GoTags`

## Status

Accepted (P-20).

## Date

2026-12-02

## Context

`@GoTag(value: String)` (S5-09) took the whole tag text: `@GoTag("json:\"title,omitempty\"")`. Every tag needed escaped quotes and several keys went into one string; a missing `\"` was a silently broken tag. Config and API types usually carry one name under several keys (`json`, `yaml`, `toml`).

## Decision

1. **Annotations** (`stdlib/src/gokotlin/GoTag.kt`, all `@Target(PROPERTY)` unless noted):
   - `@Repeatable annotation class GoTag(val key: String, val name: String = "", vararg val options: String)`; an empty name is the Kotlin property name as written.
   - Typed shortcuts as nested annotation classes of `GoTag`: `Json(name, omitEmpty, omitZero, string, skip)`, `Xml(name, attr, chardata, innerxml, omitEmpty, skip)`, `Yaml(name, omitEmpty, flow, inline, skip)`, `Toml(name, omitEmpty, skip)`, `Db(name, skip)`, `Form(name, skip)`, `Binding(vararg rules)`, `Validate(vararg rules)`. Not repeatable: the same key twice is an error anyway. `skip` is the value `-`.
   - `GoTags(vararg keys, name, omitEmpty, naming: GoTagNaming)` on PROPERTY, CLASS and ANNOTATION_CLASS (a preset); `enum class GoTagNaming { AsWritten, SnakeCase, KebabCase, PascalCase, LowerCase }`.
   - `GoTagRaw(value)`: the whole text as written, the escape hatch.
2. **The compiler builds the text** (`GoTagText` in `compiler/backend/.../codegen/GoTags.kt`, pure, unit-tested; `GoTagReader` reads the IR): `key:"value"` pairs joined by one space, the value quoted by the Go AST's `BasicLit.quote` (Go `strconv.Quote` result after unquoting; non-ASCII is written as `\\u` escapes, which `reflect.StructTag` decodes). A backquote in the text still makes the printer write the whole tag as an interpreted string (S5-09, unchanged), so existing output is byte-identical.
3. **Precedence and order.** Per key, a property's own tag (`@GoTag`, `@GoTag.<Key>`, `@GoTags`, or a preset on the property) beats the class `@GoTags` (direct or via a preset annotation). Order: the class keys in their order (a property's spec replaces the class spec in place), then the keys only on the property in source order; `@GoTagRaw` text is placed among the property-only entries in source order.
4. **Naming** (`GoTagNaming`): words split at a lower-case letter or digit followed by an upper-case letter, at the end of an acronym (`HTTPServer` is `HTTP`, `Server`) and at `_` / `-` / space. Snake and kebab lower-case the words, Pascal capitalises each lower-cased word (`httpURL` is `HttpUrl`), LowerCase joins the lower-cased words. The policy applies to the property name only when no name is given.
5. **Diagnostics** (errors unless noted): a duplicate key on a property or on a class; a key that is not a tag key (the old single-string form `@GoTag("json:\"id\"")` has `:` and `"`) with a hint to the new forms; non-literal arguments. Warnings: a tag annotation on a non-public property (as before; the tag is not written), a class-level `@GoTags` on a class with no tagged public field.
6. **Nested shortcut classes stay nested.** `NestedClassLowering` (P-15) skips the package `gokotlin` like `kotlin.*`: the shortcuts are recognised by their Kotlin name `gokotlin.GoTag.Json`. Annotation classes produce no Go output (as before). Separately, `NestedClasses` held the outer `IrClass` as the weak map value, which reached the key through the file and leaked every compilation (Q190); it now holds the name path (strings).

## Alternatives considered

- Keep `@GoTag(value)` and add overloads: rejected, an annotation class has one constructor and the whole-text form is the problem. The old form is removed (no users outside this repository).
- Per-key naming policies on one class (`json` snake, `yaml` kebab): out of scope, a follow-up (write the key on the property).
- Option strings only (no shortcuts): kept as `@GoTag("json", "id", "omitempty")`; the shortcuts exist because option names are typo-prone.

## Consequences

Goldens `go_tags`, `go_tags_multi` (tags round-trip through `reflect.StructTag.Get` in the `.out`), `go_tags_errors`, `gotag` (migrated, `gotag.go` unchanged); e2e `json` and `gin_sqlite` use the new forms. Q190.
