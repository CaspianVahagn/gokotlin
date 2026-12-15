# P-341 · **Silently wrong.** A Kotlin call of a Go `(n, error)` method drops the `n` that comes with the error (`Read` returning `(11, EOF)`) (Q798)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-329, goktmark index P-324) |
| Depends on | P-329 |
| Route | major (interop: Go multiple results → Kotlin) |
| Spec | docs/dialect.md#calling-go-s5-07, ADR-0009, ADR-0038 |

## Goal
A Kotlin read loop over a Go `io.Reader` gets every byte: `gzip.Reader`'s first `Read` returns `(11, io.EOF)`, which `rt.Must(r.Read(buf))` turns into a thrown `GoError` and the 11 bytes are lost.

## Scope
- in: Go methods whose contract allows a value together with a non-nil error (`io.Reader.Read`, `io.ReaderAt.ReadAt`, `io.Writer.Write` short writes, `bufio.Reader.ReadString` / `ReadBytes` / `ReadLine`, `Scanner`-style APIs): decide how Kotlin sees both — e.g. a binding that returns the count and throws on the *next* call, a result type `ReadResult(n, err)`, or a stdlib `inline fun Reader.readFully` / `forEachChunk { buf, n -> }` that handles `(n, EOF)` the Go way. Survey which stdlib methods have this contract (doc comments of `io`, `bufio`, `os`, `net`) and pick per method; document the rule.
- out: changing `rt.Must` for functions whose contract is "value or error".

## Acceptance criteria
- [ ] golden `go_read_n_with_error` (new): `gzip.NewReader` over compressed text and `iotest.DataErrReader(strings.NewReader("hello"))` read in a Kotlin loop return the whole text.
- [ ] dialect.md rule for `(n, error)` methods; Definition of Done satisfied.
