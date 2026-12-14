# 0053 · `ByteArray.view(from, to)`: a byte range over the same memory, and `decodeToString(from, to)`

## Status

Accepted (owner 2026-12-14: "fix that", on the gokt-1brc findings)

## Date

2026-12-14

## Context

P-312. Porting benhoyt/go-1brc to gokotlin (`../gokotlin/gokt-1brc`) showed that gokotlin cannot name a range of a `ByteArray` without copying it. The Go solutions are written around `b[i:j]`:

- the station of a row is looked up as `m[string(b[:semi])]`, which the Go compiler does without an allocation;
- a block is read behind the bytes kept from the last one with `f.Read(buf[readStart:])`;
- a key is compared with `bytes.Equal(key, chunk[:i])`, a word read with `binary.NativeEndian.Uint64(chunk[i:])`.

The only Kotlin forms were `copyOfRange(a, b)` (`append([]int8{}, b[a:c]...)`, a copy) and `decodeToString()` of the whole array. So the key cost two allocations per row (`String(b.copyOfRange(0, semi))`), and the readers needed a second buffer plus a copy, or a hand-written byte loop instead of `bytes.Equal`. With 100M rows, r3..r6 ran 3.5x to 4.3x slower than the Go original, and r7..r10 1.3x to 1.5x slower. Half of r6's profile was `mallocgc`, `growslice` and `slicebytetostring`.

Kotlin has no shared-memory byte range (`asList()` is the only view of an array). Kotlin does have `ByteArray.decodeToString(startIndex, endIndex, throwOnInvalidSequence)` in its common stdlib.

## Decision

1. **`ByteArray.decodeToString(startIndex, endIndex)` and `decodeToString(startIndex)`** are Kotlin's API: `string(rt.Bytes(b[from:to]))`. The conversion is written in place, so a map read `m[b.decodeToString(a, c)]` is Go's allocation-free `m[string(...)]` when the map read is a plain index (a map of class values). `throwOnInvalidSequence` is not offered, so passing it does not compile: malformed UTF-8 is kept byte for byte, as in `decodeToString()`.
2. **`ByteArray.view(fromIndex, toIndex)` and `view(fromIndex)`** are new in the dialect (not Kotlin): a `ByteArray` over the same memory, Go's `b[from:to:to]` (`view(from)` is `b[from:len(b):len(b)]`). A write through the view is seen in the array and the other way round, like `asList()`. Go functions that take a `[]byte` read and fill it in place.
3. **The capacity ends at `toIndex`** (the three-index slice). A Go `append` to a view (`strconv.AppendInt(buf.view(0, 2), ...)`) then allocates instead of overwriting the bytes of the array behind the view. A Kotlin program never sees a capacity, so this is the only observable difference, and it keeps the view from writing outside its range.
4. **Bounds:** a range outside the array is Go's slice-bounds panic, which the runtime turns into `IndexOutOfBoundsException` (as for `copyOfRange`). `toIndex` above the size panics as well (Go's `b[a:c:c]` checks against the capacity, and `c <= len(b)` holds for every array Kotlin makes. A Go slice with spare capacity would allow `toIndex` up to its capacity: not checked, see Q773).
5. Only `ByteArray`: the `[]byte` of Go interop is where views are needed. The other primitive arrays and `Array<T>` get no `view` until a use asks for it.

## Consequences

- gokt-1brc r3..r10 use `decodeToString(a, b)`, `bytes.equal(key, buf.view(a, b))` and `r.read(buf.view(keep))`. The generated Go has the shape of the Go original (`stationStats[string(rt.Bytes(buf[pos:semi]))]`).
- A view aliases: code that keeps a view and changes the array later sees the change. This is the meaning of the function, and its KDoc says so; `copyOfRange` stays the copy.
- `binary.NativeEndian.Uint64(b.view(i))` is still not available: the stub binds `NativeEndian` / `LittleEndian` (an exported variable of an unexported type) as an opaque class without methods (Q774).

## Rejected

- **An index operator with a range (`buf[a until b]`)**: it reads like Kotlin's `slice(range)`, which copies and returns a `List<Byte>`. The same syntax for a shared view would invite aliasing bugs.
- **`subList`-style name (`subArray`)**: Kotlin's `subList` is a view, but `subArray` reads as a copy in most languages. `view` says what it is.
- **Optimise `String(b.copyOfRange(a, c))` / `copyOfRange(...).decodeToString()` into `string(b[a:c])`**: an invisible rewrite of a pattern. The read-behind and `bytes.Equal` cases would still need a view.
- **A two-index slice `b[a:c]`**: a Go `append` to the view would write over the bytes after `c` in the array.
