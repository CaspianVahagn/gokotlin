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
- [ ] Interop case: a struct with methods and a named number with constants, both of an internal package, used through aliases
- [ ] `newImageBuf(8, 8, FormatRGBA8).width()` and `setBlendMode(BlendMultiply)` of gg compile and run (in a throwaway project)
- [ ] Definition of Done (CLAUDE.md) satisfied
