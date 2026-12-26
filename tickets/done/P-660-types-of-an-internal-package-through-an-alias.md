# P-660 · A type of an internal package that an alias exports has no members and no values

| Field | Value |
|---|---|
| Stage / WP | S5 (interop), 0.21.0-alpha |
| Depends on | P-643 |
| Route | major |
| Spec | docs/dialect.md, "Go binding stubs" |

## Goal
A Go type of an `internal` package that the bound package exports with an alias (`type ImageBuf = image.ImageBuf` of gg) is a bound type: its exported fields, methods and constants work in Kotlin.

## Evidence
Found by P-643 with gg 0.52.14. `drawImage(img, x, y)` works, but:
- `newImageBuf(8, 8, FormatRGBA8).width()` is `Unresolved reference 'width' on receiver of type 'ImageBuf'`;
- `FormatRGBA8`, `BlendMultiply` (constants of a named number of the internal package) are a diagnostic, so `newImageBuf` and `setBlendMode` cannot be called and the fields `BlendMode` and `Interpolation` of `DrawImageOptions` are omitted;
- that message advises `bind.extra` or `import go.<path>`: neither can work for an internal package, Go refuses the import.

## Scope
- in: the binder describes the methods, fields and kind of a type of an internal or unexported origin that an exported alias of a bound package names; the generated Go spells it with the alias (as P-643 does); the message no longer advises what cannot work
- out: internal types without an exported alias (stay opaque)

## Acceptance criteria
- [x] Interop case: a struct with methods and a named number with constants, both of an internal package, used through aliases
- [x] `newImageBuf(8, 8, FormatRGBA8).width()` and `setBlendMode(BlendMultiply)` of gg compile and run (in a throwaway project)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-26.

- Binder: `Package.hidden` (additive, schema v1) describes the types that the package exports an alias of and that Go code outside cannot name: of an internal package, or not exported.
- Stub generator: these types go into the stub file of their own package, with the `@GoName` of the alias, so the generated Go names only the alias. Extensions (`use`, `Result` twins, `n * T`) are in the package of the alias. A type that several packages export is declared once; a type that a bound package declares stays that one.
- Messages: a type of an internal package or an unexported one without an alias says so and no longer advises `bind.extra`.
- `encoding/json.Options` (an alias into `encoding/json/internal/jsonopts`) is an interface now, `Options?`, where a use was a diagnostic. In the stubs of 180 packages of the standard library nothing else changed but messages.

Not covered: an alias of a generic type (`type Ints = list.List[int]`) keeps a type without members.

E2e case `go_type_aliases` (`lib/canvas` with `lib/internal/raster`): a struct with methods and fields, a named number with constants, an interface, a function type. Unit tests: `TestHiddenTypes`, `TestNoHiddenTypes` (bind), two in `StubGeneratorTest`. With gg 0.52.14 in a throwaway project `newImageBuf(8, 8, FormatRGBA8).width()`, `setBlendMode(BlendMultiply)` and the fields of `DrawImageOptions` compile and run, normal and `--prod`.

Verification: `go vet` and `go test` of `bind`; unit tests of the driver; `launcherSync`; the `go_*` goldens; the e2e projects `go_type_aliases` (normal and `--prod`), `go_structural_interfaces` and `go_binder_gaps` by hand. Copies of the gg programs 3d-transform and ray-trace build; they were not started. Not run: `launcherCheck`, the whole `e2eTest`, Go 1.26.
