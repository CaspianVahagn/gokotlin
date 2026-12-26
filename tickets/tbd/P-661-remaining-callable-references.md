# P-661 · Callable references that are still a diagnostic

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | P-644 |
| Route | major |
| Spec | docs/dialect.md, table of function values |

## Goal
The references of Kotlin that have no Go method value are the func literal that a hand-written lambda is.

## Evidence
Found by P-644, golden `callable_reference_unsupported`. Reported today, each with its position:
- an extension with a bound receiver, `v::scaled`;
- a member of a companion object, `V::of`, `V.Companion::of`;
- a constructor, `::V`;
- a function of the standard library that is not one Go function: `xs.forEach(::println)`, `::sqrt` of `Float`, `String::uppercase`;
- a top-level property, `::limit` (the message is only `unsupported: PropertyReference`);
- a member with type parameters, `v::tag`.

## Scope
- in: these forms as a lambda in the IR (`BoundReferenceLowering` does it for a bound property and for an adapted reference: the receiver once, the rest per call); a function that is one Go function stays that function
- out: `get`, `set` and `name` of a property reference; references to suspend functions (P-27)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`; `callable_reference_unsupported` keeps only what stays reported
- [ ] A comparison with such a reference is still reported (P-461)
- [ ] Definition of Done (CLAUDE.md) satisfied
