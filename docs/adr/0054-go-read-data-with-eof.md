# 0054 · A Go read that returns data together with `io.EOF`: the data now, the EOF on the next call

## Status

Accepted (P-341; the ticket left the design open, chosen by the implementation, for the owner's review)

## Date

2026-12-16

## Context

P-341, Q798 (found in P-329). A Go method with the results `(T, error)` is a Kotlin function that returns `T` and throws the `error` (S5-07, ADR-0009): `rt.Must(f())`, "value or error". Some Go methods do not have that contract. They may return data **and** an error from the same call:

- `io.Reader.Read`: "When Read encounters an error or end-of-file condition after successfully reading n > 0 bytes, it returns the number of bytes read. It may return the (non-nil) error from the same call or return the error (and n == 0) from a subsequent call. [...] a Reader returning a non-zero number of bytes at the end of the input stream may return either err == EOF && n > 0 or err == nil && n > 0. The next Read should return 0, EOF. Callers should always process the n > 0 bytes returned before considering the error err." `compress/gzip.Reader` returns `(11, io.EOF)` from the first `Read` of a small member, `testing/iotest.DataErrReader` hands the final error over with the final data, and so may any `os.File`, `net.Conn` or `bufio.Reader` read.
- `io.ReaderAt.ReadAt`: `n < len(p)` comes with an error, `io.EOF` at the end of the input; `n == len(p)` at the end may come with `io.EOF` or `nil`.
- `bufio.Reader.ReadString` / `ReadBytes` / `ReadSlice`, `bytes.Buffer.ReadString` / `ReadBytes`: "If ReadString encounters an error before finding a delimiter, it returns the data read before the error and the error itself (often io.EOF)." The last line of a text without a final newline is such a result.

`rt.Must` threw the `io.EOF` and the data of that call was lost: a Kotlin read loop over a `gzip.Reader` read nothing, a line loop over `bufio.Reader` lost the last line. Silently wrong, since the program ends the loop at the `GoError` of `io.EOF` as it should.

Survey of `io`, `bufio`, `bytes`, `strings`, `os`, `net`, `compress/*` (doc comments, Go 1.26):

| Method | Data with an error? | Rule |
|---|---|---|
| `Read(p []byte) (int, error)` (any receiver) | yes, `io.EOF` or another error | EOF later |
| `ReadAt(p []byte, off int64) (int, error)` (any receiver) | yes, `io.EOF` at the end | EOF later |
| `ReadString(delim byte) (string, error)`, `ReadBytes` / `ReadSlice(delim byte) ([]byte, error)` | yes, often `io.EOF`; `ReadSlice` also `bufio.ErrBufferFull` | EOF later |
| `Write` / `WriteString` (`io.Writer`) | `n < len(p)` with an error: the error says the write failed | unchanged (thrown) |
| `bufio.Reader.Peek(n)` | fewer than n bytes with an error explaining why | unchanged: the error is the answer to "are n bytes there" |
| `io.ReadFull`, `io.ReadAtLeast`, `io.CopyN` (package functions) | a short result with `io.ErrUnexpectedEOF` / `io.EOF`; "written == n if and only if err == nil" | unchanged: the error reports the short result |
| `ReadLine`, `ReadRune`, `ReadByte`, `os.File.ReadDir(n > 0)` | never data and `io.EOF` together | unchanged (nothing to keep) |
| `io.ReadAll`, `io.Copy` | never return `io.EOF` | unchanged |

## Decision

1. **The calls of `Read`, `ReadAt`, `ReadString`, `ReadBytes` and `ReadSlice` keep data that comes with `io.EOF`.** When the call returned data (`n > 0`, a non-empty string or slice) and the error is `io.EOF` itself, Kotlin gets the data and the error is dropped; the next call returns nothing but `io.EOF` and throws it, as the io.Reader contract says ("The next Read should return 0, EOF"; `bufio.Reader` and `bytes.Buffer` give `("", io.EOF)` again once the input is used up). So the ordinary Kotlin loop, read until the `GoError` of `io.EOF` ends it, sees every byte, as the Go loop that processes `n` before looking at `err` does.
2. **The methods are known by their Go name and their Kotlin signature, on any receiver** (a Go interface, a struct, a promoted method): `Read(ByteArray): Int`, `ReadAt(ByteArray, Long): Int`, `ReadString(UByte): String`, `ReadBytes(UByte): ByteArray`, `ReadSlice(UByte): ByteArray`, each with an `error`. A `ByteArray` of the shape may be nullable (`read(p: ByteArray?)`, what a stub declares where the binder knows nothing better, P-746); a nullable `Int`, `Long`, `UByte` or `String` is a Go pointer and another method. These names and shapes are Go's conventions (io.Reader, io.ReaderAt, bufio); a package function of the same name (`crypto/rand.Read`) is not included. The list is in the code generator (`GoCalls.EOF_LATER`), not in the bind data: no stub changes, and it applies to stubs generated before.
3. **Every form of the call follows the rule**: the throwing form `rt.Must(rt.EOFLater(r.Read(buf)))`, the `fResult` twin of a struct `rt.ResultOf(rt.EOFLater(...))` (`readResult(buf)` is a success with the count, the next one the failure), the twin of a Go interface (an inline extension over the throwing form), a `try` compiled as an error check (P-246) `n, err := rt.EOFLater(r.Read(buf))`, a call whose value nobody reads. Where both results are dropped (`_, _ = r.Read(buf)`, P-291) the call stays alone.
4. **`rt.EOFLater` is one generic helper** (`int | string | []byte`), a filter over the two results: `rt.Must`, `rt.ResultOf` and the error check stay what they were. An error other than `io.EOF` passes unchanged and is thrown, even with data: the data of that call is in the buffer, its count is not seen (see Consequences).
5. **`rt.Must` keeps "value or error"** for every other function (ticket scope "out").

## Consequences

- A Kotlin read loop over `gzip.NewReader(...)`, `iotest.DataErrReader(...)`, `bufio.Reader.readString('\n')` (last line without a newline) and `ReadAt` at the end of a file gets all data. Golden `go_read_n_with_error`; negatives in the same golden (`Write`, `Peek`, `io.ReadFull`, an error other than `io.EOF`) and `go_package_qualifier` (`crypto/rand.Read` stays `rt.Must`).
- A Kotlin class that implements `io.Reader` by calling a Go reader (`override fun read(p: ByteArray): Int = r.read(p)`) now returns `(n, nil)` and then `(0, io.EOF)` where the Go reader returned `(n, io.EOF)`: both are what the io.Reader contract allows.
- A reader that breaks the contract (returns data with `io.EOF` and then more data instead of `io.EOF`) is read on by a Kotlin loop, where a Go loop that stops at the first `io.EOF` would stop. Such a reader is broken for `io.Copy` and `io.ReadAll` in the same way.
- A line protocol read with `readString('\n')` now sees a last line without its newline before the `io.EOF`, as Go does; code that treated "no newline" as "connection lost" checks `endsWith('\n')`, as the native `gokt` launcher now does for its daemon frames (`Serve.kt` `daemonLine`, `CompileServer.kt`: a frame without its newline is the end of the connection).
- An error other than `io.EOF` that comes with data is thrown and the count of that call is lost (`gzip.ErrChecksum` after the last bytes, a network error in the middle of a line): the failure is reported, the data of the failing call is not. Q800 (P-341) keeps that open. `io.ReadAll` / `io.Copy` called from Kotlin read to `io.EOF` inside Go and were never affected.
- The stub KDoc still says "a non-nil error is thrown as GoError" for these methods; the rule is in `docs/dialect.md` (*Calling Go*).

## Rejected

- **Return the count and throw the error on the next call** for any error: Kotlin would have to keep the pending error per reader (state in `rt` keyed by the receiver: not every Go value is comparable, entries of abandoned readers leak, concurrent readers share it). The io.Reader contract gives this for `io.EOF` without state, so only `io.EOF` is deferred.
- **Drop any error that comes with data** (rely on the reader to return it again): `bufio.Reader` clears its error once returned (`readErr`), so a non-sticky error below it would be lost silently.
- **A result type (`ReadResult(n, err)`) or a stdlib helper (`forEachChunk { buf, n -> }`, `readFully`)**: the plain `r.read(buf)` loop would stay silently wrong, and every Kotlin reader of a Go reader would have to know about the new form.
- **Per-method data in the bind JSON / stub annotation**: the methods are a fixed Go convention, not something `gokt-bind` can read from a signature; an annotation would change every stub for no gain. A stub KDoc note is a possible follow-up.
- **`errors.Is(err, io.EOF)`** instead of `err == io.EOF`: Read "must return EOF itself, not an error wrapping EOF", and a wrapped `io.EOF` is some other failure that should be thrown.
