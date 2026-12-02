# P-20 · `@GoTag` without string escaping: key/name form and typed shortcuts

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; owner request 2026-12-02 |
| Depends on | R-01; queued before P-09 (owner, 2026-12-02) |
| Route | scout |
| Spec | docs/dialect.md "Go struct tags" (S5-09); `stdlib/src/gokotlin/GoTag.kt`; `ClassCodegen.kt` (`@GoTag` text, ~:266) |

## Goal
A Go struct tag is written without any escaping: `@GoTag("json", "id")` or `@GoTag.Json("id")` instead of `@GoTag("json:\"id\"")`.

## Problem
`@GoTag(value: String)` takes the whole Go tag text, so every tag needs escaped quotes (`@GoTag("json:\"title,omitempty\"")`), and several keys go into one string (`"json:\"id\" db:\"id\""`). It is noisy and error-prone (a missing `\"` is a silently broken tag that `go vet` only partly catches).

## Design (proposal; record in an ADR, next free number)

```kotlin
// generic key/name form: any tag key, options as separate strings
@GoTag("json", "id")                         // json:"id"
@GoTag("json", "title", "omitempty")         // json:"title,omitempty"
@GoTag("db", "title") @GoTag("binding", "required")   // repeatable: keys in source order -> db:"title" binding:"required"

// typed shortcuts for the common keys: named options instead of option strings
@GoTag.Json("id")                            // json:"id"
@GoTag.Json("title", omitEmpty = true)       // json:"title,omitempty"
@GoTag.Json                                  // json:"<Kotlin property name>"
@GoTag.Json(skip = true)                     // json:"-"
@GoTag.Xml("item", attr = true)              // xml:"item,attr"
@GoTag.Db("created_at")                      // db:"created_at" (sqlx and similar)
@GoTag.Binding("required")                   // binding:"required" (gin)
```

- `annotation class GoTag(val key: String, val name: String = "", vararg val options: String)`, `@Repeatable`. Nested annotation classes for the shortcuts, with key-specific options: `Json(name, omitEmpty, omitZero, string, skip)`, `Xml(name, attr, chardata, innerxml, omitEmpty, skip)`, `Yaml`, `Toml`, `Db`, `Form`, `Binding(rules)`, `Validate(rules)`.
- An empty `name` is the Kotlin property name as written (`title`, not Go's `Title`). That is the default most JSON APIs want; `skip` gives `"-"`.
- The compiler builds the tag text: `key:"value"` pairs separated by one space, in source order. Quotes and backslashes in a name are escaped by the compiler (Go `strconv.Quote` rules), so the user never escapes anything. A backquote anywhere keeps today's S5-09 behaviour: the whole tag is written as an interpreted Go string instead of a raw one.
- The same key twice on one property is an error (`json` from `@GoTag("json", ...)` and `@GoTag.Json`).
- The old whole-text form is kept only as an escape hatch for tags the shortcuts do not cover: `@GoTagRaw("json:\"id\"")`. A single-argument `@GoTag("json:\"id\"")` is an error with a hint to the new form (no users outside this repository, POC).

### Several keys with the same name (`json`, `yaml`, `toml`, ...)

Config and API types usually carry the same name under several keys. Two levels, both without escaping:

```kotlin
// property level: one name for several keys
@GoTags("json", "yaml", "toml") val title: String              // json:"title" yaml:"title" toml:"title"
@GoTags("json", "yaml", name = "id", omitEmpty = true) val id: Long   // json:"id,omitempty" yaml:"id,omitempty"

// class level: every exported property gets the keys, named by a policy; no per-property annotation needed
@GoTags("json", "yaml", "toml", naming = GoTagNaming.SnakeCase)
data class ServerConfig(
    val listenAddr: String,                 // json:"listen_addr" yaml:"listen_addr" toml:"listen_addr"
    @GoTag.Json("port") val portNumber: Int, // per-key override: json:"port" yaml:"port_number" toml:"port_number"
    @GoTag.Json(skip = true) val secret: String,  // json:"-", yaml/toml keep the class default
)

// project preset: a user annotation that carries @GoTags (meta-annotation), reused on many classes
@GoTags("json", "yaml", "toml", naming = GoTagNaming.SnakeCase)
annotation class ConfigTags

@ConfigTags data class DbConfig(val maxConns: Int)   // json:"max_conns" yaml:"max_conns" toml:"max_conns"
```

- `annotation class GoTags(vararg val keys: String, val name: String = "", val omitEmpty: Boolean = false, val naming: GoTagNaming = GoTagNaming.AsWritten)`; on a property or a class (and on an annotation class, as a preset).
- `GoTagNaming`: `AsWritten` (the Kotlin name, `listenAddr`), `SnakeCase` (`listen_addr`), `KebabCase` (`listen-addr`), `PascalCase` (`ListenAddr`), `LowerCase` (`listenaddr`). The conversion is documented with the acronym rule (`httpURL` -> `http_url`).
- Precedence, per key: a property's `@GoTag` / `@GoTag.<Key>` / `@GoTags` naming that key > the class `@GoTags` (directly or via a preset annotation). Key order in the tag: class keys in their order, then keys only on the property, in source order.
- `omitEmpty` on `@GoTags` is written as the `omitempty` option for every key; key-specific options stay with the typed shortcuts.
- Applies to the exported (public) properties only, as `@GoTag` today; a class-level `@GoTags` on a class without public properties is a warning.

## Scope
- in: stdlib annotations, tag building in the backend, the diagnostics above, migration of every `@GoTag` use in `tests/` (golden, e2e `json`, `gin_sqlite`), `docs/dialect.md`, ADR
- in: the IDE stubs keep working (the annotations live in `stdlib/src`, read by the `:ide-*` modules)
- in: `@GoTags` on properties, classes and preset annotation classes, `GoTagNaming` policies (owner request 2026-12-02)
- out: per-key naming policies on one class (`json` snake, `yaml` kebab); a follow-up if needed

## Acceptance criteria
- [x] golden `go_tags`: every form above, including several keys on one property, options, empty name (property name), `skip`, a name with `"` and `\` (escaped correctly, `reflect.StructTag.Get` round-trips in the `.out`)
- [x] golden `go_tags_multi`: property-level `@GoTags`, class-level `@GoTags` with each `GoTagNaming`, per-key override and `skip`, a preset annotation class, `omitEmpty`; the `.out` round-trips the tags with `reflect.StructTag.Get`
- [x] the e2e `gin_sqlite` model uses a class-level `@GoTags("json", ...)` where it removes per-property annotations
- [x] golden diagnostic case: duplicate key, the old single-string `@GoTag`
- [x] no `\"` left in any `@GoTag` in `tests/` (`grep -rn 'GoTag(".*\\\\"' tests --include=*.kt` empty); e2e `json` and `gin_sqlite` green with the new forms
- [x] the generated Go of the migrated cases is byte-identical to before (same tag text)
- [x] ADR + `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

## Notes
- `@Repeatable` was added to `stdlib/src/kotlin/AnnotationTarget.kt` in P-14 (`@GoBlankImport`); check how the frontend presents repeated annotations in IR (`p.annotations` holds each one).
- Nested annotation classes in `stdlib/src`: P-15's `NestedClassLowering` skips `kotlin.*` only; annotation classes are not emitted as Go types, so check they produce no Go output.
- vararg in an annotation constructor must be the last parameter; `name` has a default so `@GoTag("json")` alone means `json:"<property name>"`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `stdlib/src/gokotlin/GoTag.kt` rewritten (`GoTag(key, name, vararg options)` repeatable, nested `Json/Xml/Yaml/Toml/Db/Form/Binding/Validate`, `GoTags`, `GoTagNaming`, `GoTagRaw`); `compiler/backend/.../codegen/GoTags.kt` (pure `GoTagText`: naming, quoting, key order and precedence; `GoTagReader`: IR arguments, presets, diagnostics) used by `ClassCodegen.goTag`; unit test `GoTagsTest`; goldens `go_tags`, `go_tags_multi`, `go_tags_errors`; `gotag`, e2e `json`, `gin_sqlite` and `DriverTest` migrated; `docs/dialect.md`, spec 06, ADR-0016.
- Deviations from ticket/spec (+ ADR link): none in the API. `NestedClassLowering` now also skips the package `gokotlin`: the nested shortcut annotations stay nested (they are recognised by name, ADR-0016 point 6). The `NestedClasses` leak (outer IrClass as map value) is fixed: it holds name paths, Q190 resolved. Class-level `@GoTags` also supports presets on properties. [ADR-0016](../../docs/adr/0016-go-struct-tags.md)
- Findings / open questions added to docs/open-questions.md: Q190
- Verification: `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` (see scout report); `git status tests/golden` shows no existing `.go` modified.
