# 0063 · `format` is translated at compile time

## Status

Accepted (owner decision 2026-12-25). Not implemented yet: P-504. Facts: `docs/research/2026-12-stdlib-audit/adr-strings.md` A5.

## Date

2026-12-25

## Context

`"%.2f".format(x)` is common Kotlin. Java's format and Go's `fmt` look alike and differ: `%b` is a binary number in Go, `%n` does not exist, `%.2f` of `1.005` is `1.01` on the JVM and `1.00` in Go.

## Decision

1. **The format must be a constant** (literal or `const val`), in Java's syntax. Anything else is a diagnostic that names `go.fmt.sprintf`, whose syntax is Go's.
2. **It is translated at compile time.** Only plain `%s`, `%d`, `%c`, `%n`, `%%`: a concatenation, as a string template. With widths or flags: `fmt.Sprintf` with arguments of basic types only (`fmt` uses no reflection for them). `%f` and `%e` go through a helper of `rt` that rounds as Kotlin does (ADR-0059).
3. **Numbers are written as with `Locale.ROOT`**: a decimal point, never a comma. There is no `Locale` parameter.
4. A missing argument or one of the wrong type is a diagnostic. `%g`, `%h`, `%a`, `%t`, `%(d` are diagnostics.
5. Width and precision count code points (ADR-0061).

## Consequences

- Mistakes in a format are found by the compiler.
- A format from a settings file does not work. An interpreter in `rt` can be added later without changing the rest.

## Alternatives rejected

- **Passing the format to `fmt.Sprintf` unchanged:** silently wrong for `%b`, `%n` and rounding.
- **An interpreter of Java's format in `rt` now:** errors show at run time, `any` arguments; only when a program needs it.
