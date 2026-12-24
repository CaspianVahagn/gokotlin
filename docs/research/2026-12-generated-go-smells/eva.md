# Smells in the generated Go of eva-ui-task-manager (gokotlin 0.18.0-alpha)

Paths: `gen/`, `src/` are under ~/development/gokotlin/eva-ui-task-manager; compiler paths under ~/development/kotlin/gokotlin.
Counts are over non-test `gen/**/*.go` (791 functions), by go/ast and line regexes (scripts in ~/.cache/sentinel/smells/eva/). Line numbers are of the generated files as of today.
Benchmarks: Ryzen 7 3700X, `-cpu 1 -count=6 -benchmem`, on copies in the scratch directory. No wrong result found that is not already documented.

| # | smell | count (sites / functions) | kind | gain | known |
|---|---|---|---|---|---|
| 1 | `compareBy`/`thenBy` compare through `any` (`rt.CompareValues`) with a chain of comparator objects | 18 `CompareValues`, 19 `ComparatorFunc` (all comparator objects, 1 of them a hand lambda) | allocations, speed | measured 105 us -> 18.6 us, 4363 -> 1 allocs (200 items) | new |
| 2 | lazy `ClassInit` for a companion that only calls a trivial constructor | 1 class (`Area`), in the constructor: 105 `NewArea` call sites | speed, size | measured 42.8 -> 38.0 ns (Inset+Snapped loop), 18.8 -> ~17 ns per New | new (extends the rule of P-21/P-09) |
| 3 | `map.keys.filter {}` copies the key set first | 3 sites / 2 functions | allocations, speed | measured (500 keys) 31 us -> 9.2 us, 18.7 KB -> 248 B | new |
| 4 | `try` around one Go call stays `func(){defer/recover}` when the result needs a conversion | 8 of 25 recover blocks | readability, size (speed not measured) | readability | gap of P-246/P-248; Q791 is about user inline fns |
| 5 | receiver becomes `a_` in the whole type because one method has a parameter `a` | 61 methods / 4 types | readability | readability | P-410 (Q705) rule; better fallback is new |
| 6 | `val x = y ?: return` is `_t1 := y; if _t1 == nil {return}; x := _t1` | 26 sites | readability, size | readability | new (Q831 is the `var` + value case) |
| 7 | safe call + elvis boxes a value in `*T` only to test it for nil | 12-13 sites, mostly `ui_scanRow`, ScanView | readability, size | readability | family of Q604/Q680, not this shape |
| 8 | property `++` through a temporary | 14 sites / ~13 functions | readability | readability only | new |
| 9 | `coerceIn` as `_t` + `var` + if/else-if/else + copy | 13 min/max/clamp shaped `var _t; if` / 10 functions | readability, size | readability | Q779 names `minOf` only |
| 10 | data class: `rt.Is[*T]` then `.(*T)`; `copy(x = v)` passes every field | 19 `rt.Is`+assert; 15 `Copy` calls in Main.go alone | readability, size | readability | new; Q101/Q881 are about smart casts |
| 11 | Go slices/maps converted to a copy that is only ranged over | 3 `range rt.PtrValues/PtrAll/..` (of 8 conversion calls) | allocations | not measured; 1 + n allocs per call | new (the conversion is P-429) |

Not ranked, already documented: `joinToString` concatenates with `+=` (4 sites: Main.go:296 and :342, Clipboard.go:88, ProcFs.go:395; docs/dialect.md:552 "Not yet: quadratic"; `strings.Join` fits all four: List<String>, no transform, empty prefix/postfix).

---

## 1. Comparators box every key

Kotlin `src/main/kotlin/eva/scan/Tree.kt:220` (also :205, :221, :222, Board.kt:111/137/209, ScanView.kt:312):

    ScanSort.SIZE -> xs.sortWith(compareByDescending<ScanNode> { it.bytes }.thenBy { it.name })

Go `gen/eva/scan/Tree.go` (`SortedChildren`, ~l.445):

    _t1 := rt.ComparatorFunc[*ScanNode](func(a, b *ScanNode) int { return rt.CompareValues(b.Bytes, a.Bytes) })
    first := _t1
    slices.SortStableFunc(xs, rt.ComparatorFunc[*ScanNode](func(a, b *ScanNode) int {
        c := first.Compare(a, b)
        if c != 0 { return c }
        return rt.CompareValues(a.Name, b.Name)
    }).Compare)

`rt.CompareValues(a, b any)` boxes both int64 / string keys on every comparison (rt/compare.go:208).

Wanted:

    slices.SortStableFunc(xs, func(a, b *ScanNode) int {
        if c := cmp.Compare(b.Bytes, a.Bytes); c != 0 { return c }
        return strings.Compare(a.Name, b.Name)
    })

Measured: 105 us / 38368 B / 4363 allocs -> 18.6 us / 1792 B / 1 alloc. The edited `gen/eva/scan` builds and its tests pass.

Two steps, the first gives most of the allocation gain:
- (a) Typed comparison. Condition: the selector's static type after inlining is a non-null Int/Long/Short/Byte/Char (`cmp.Compare`) or String (`strings.Compare`; same order as `Compare` on Go strings, P-417). Float/Double must keep Kotlin's total order (-0.0 < 0.0, NaN greatest): no plain `cmp.Compare`. Nullable selectors and user `Comparable` keep the current helpers. The sign is what a sort reads, but `comparator.compare(a, b)` called by user code can print the value: `cmp.Compare` returns -1/0/1, so check what `compareValues` returns today for these types (rt `cmpOrdered`) before swapping.
- (b) Fold a `compareBy().thenBy()` chain that is consumed directly by `sortWith`/`sortedWith` into one func literal. Condition: no comparator of the chain is stored or read elsewhere; receivers have no side effect. Counterexample: `val c = compareBy<N> { it.a }; xs.sortWith(c.thenBy { it.b }); ys.sortWith(c)` must keep `c`.
- Also `rt.ComparatorFunc[T](f).Compare` -> `f`.

Emitted from: `stdlib/src/kotlin/Comparator.kt:24-60` (`compareValues` is the `@GoIntrinsic` to `rt.CompareValues`). Typed overloads or a backend rewrite after inlining. Size: (a) S, (b) M.

## 2. Lazy companion for a pure constructor

Kotlin `src/main/kotlin/eva/hud/Geometry.kt:4,51-53`:

    class Area(val x: Float, val y: Float, val w: Float, val h: Float) { companion object { val ZERO = Area(0f, 0f, 0f, 0f) } }

Go `gen/eva/hud/Geometry.go:18-22, 222-233`:

    func NewArea(x, y, w, h float32) *Area {
        areaClassInit.Run(initAreaCompanion)
        return &Area{X: x, Y: y, W: w, H: h}
    }

Wanted: `var areaZeroValue = &Area{}`, no `ClassInit`, no trigger, no `initAreaCompanion`.

`Area` is the rectangle of the per-frame layout and drawing code, so every allocation pays an atomic load and a call, and `NewArea` costs 72 instead of 11 in Go's inliner (`-m=2`). Escape results hardly change (80 -> 78 `&Area{}` escaping), so this is a time gain only, about 10% on a construction-heavy loop. Hud tests pass on the edited copy.

Condition: every companion initialiser is a constant or a constructor call with constant arguments of a class whose construction has no observable effect (primary constructor only stores parameters; no `init`, no body initialiser that runs code, superclass the same, its own companion not lazy), and no companion `init`. Counterexample: `class P(x: Int) { init { require(x > 0) } companion object { val BAD = P(0) } }` must stay lazy (NoClassDefFoundError at first use).
Emitted from: `codegen/GoNames.kt:847 isLazyCompanion` (any project constructor call makes it impure), `codegen/ClassCodegen.kt:743 classInitTrigger`. Size: S/M.

## 3. `keys.filter` copies the key set

Kotlin `src/main/kotlin/eva/sys/Sampler.kt:271-274` (and :273 for `procCache`; a third `rt.Keys` is `rt.SortedKeys(rt.Keys(..))` in Settings.go:509 for `keys.sorted()`, which is `rt.SortedKeys(m)` directly):

    val gone = prevProcCpu.keys.filter { it !in seen }

Go `gen/eva/sys/Sampler.go:708`:

    _t18 := rt.Keys(s.prevProcCpu)          // new map[int]struct{} of all keys
    gone := []int{}
    for it := range _t18 { if _, ok := seen[it]; !ok { gone = append(gone, it) } }

Wanted: `for it := range s.prevProcCpu { ... }`.
Condition: `map.keys` (or `keys.sorted()`) is consumed at once by one loop or terminal whose lambda does not write the map (nor call unknown code that may). Counterexample: `m.keys.filter { m.remove(it + 1) != null }` works on the snapshot today. A stored `val k = m.keys` keeps the copy.
Measured (500 keys, 10 gone): 31.0 us / 18720 B / 8 allocs -> 9.2 us / 248 B / 5 allocs. Once per sample and map here, about 500 processes.
Where: the chain fusion `lower/CollectionChainFusion.kt` (ADR-0044) could take `keys`/`values` of a map as a source. Size: S/M.

## 4. One Go call in a `try` still gets the closure

Kotlin `src/main/kotlin/eva/sys/Sampler.kt:219-223`:

    val list = try { pids() } catch (e: Exception) { return out }

Go `gen/eva/sys/Sampler.go:~470-505`: three temporaries `_t1 []int`, `_t2 bool`, `_t3 []*ProcInfo`, a `func() { defer func() { recover ... switch rt.ToThrowable ... }(); _t1 = rt.ConvertNums[int](rt.Must(process.Pids())) }()`, then `if _t2 { return _t3 }` (about 30 lines).

Wanted:

    pids, err := process.Pids()
    if err != nil {
        rt.Catch[rt.Exception](err)
        return out
    }
    list := rt.ConvertNums[int](pids)

dialect.md:1745-1883 promises this shape; `try { readDir(path) }` (Scanner.kt:160) gets it, with `rt.OrEmpty` in the `else`. The 8 single-call closures: Sampler.go:490 (`ConvertNums`), :523 (`int64(..)`), :554/:599/:645 (`readTextOrNull` inlined: `rt.Ptr(string(rt.ValidUTF8(..)))`, catch of `GoError` with `errors.Is(.., fs.ErrNotExist)`), :791 (`rt.NonNil(..).Username`), Settings.go:623, Scanner.go:203 (`Lstat`, long catch). `readTextOrNull` in `readProcs` is three closures with `defer` and two boxed strings per process per sample; readProcs is 166 Go lines for 61 Kotlin lines mostly because of it. Allocation/time share not measured (file reads dominate).

Condition: a conversion after the call that cannot throw (number conversion, `ConvertNums`, `OrEmpty`, `ValidUTF8`, `string()`) moves behind the check. `rt.NonNil` can throw: it may move only when the catch would not catch the NPE, or else keeps the closure. For `readTextOrNull`, also allow `throw e` and `errors.Is` in the catch. Stack trace of the rethrown exception must keep the call's line (as `rt.Catch` does).
Where: `codegen/TryShapes.kt`. Size: M.

## 5. `a_`, `r_`, `p_`, `s_` receivers

Kotlin `src/main/kotlin/eva/App.kt:192` `override fun drawBackground(f: HudFrame, a: Area)` renames the receiver of all 46 `App` methods: `func (a_ *App) SetTheme(name string)` (gen/cmd/eva/App.go:759). Also `Rgb` 7, `Panels` 6, `Spec` 2.

Wanted: a normal Go receiver, e.g. the first 2-3 letters or the whole decapitalised class name (`app`, `rgb`, `panels`, `spec`) before the `_` fallback.
Condition: the candidate is no parameter name, package name, package-level name or predeclared identifier (the loop already tests this). Counterexample: a parameter `app` of an `App` method: go on to the next candidate, then `a_`.
Where: `codegen/GoNames.kt:607-614 receiver()`. Size: S.
Related, cosmetic: receiver lambdas give `_this1 *hud.Draw`, `this *hud.Ui` (68 parameter declarations/uses of the `_thisN` form); a name from the type (`draw`, `ui`) reads better (`GoNames.kt:1841`).

## 6. Elvis with a jump copies through a temporary

Kotlin `src/main/kotlin/eva/ScanModel.kt:171` `val j = job ?: return`
Go `gen/cmd/eva/ScanModel.go:~285`:

    _t1 := s.Job
    if _t1 == nil { return }
    j := _t1

Wanted: `j := s.Job; if j == nil { return }`.
Condition: the elvis initialises a `val` and its right side is `return`/`break`/`continue`/`throw` that does not mention the name (Kotlin forbids it anyway; Go needs that no outer variable of the same name is read in the jump value: `val x = f(x) ?: return x` with a parameter `x` must keep the temporary).
Same pass could cover `val x = stack.removeAt(stack.size - 1)` (7 sites: `_t2 := stack[_t1]; stack = slices.Delete(..); n := _t2`).
Where: `lower/ExpressionToStatementLowering.kt` / GoTidy. Size: S.

## 7. Safe call plus elvis goes through `*T`

Kotlin `src/main/kotlin/eva/ScanView.kt:330,333`:

    val total = if (s.findingsTab) (s.root?.bytes ?: 1L) else (level?.bytes ?: 1L)
    val flag = if (node.stale) ... else r?.category?.label ?: ""

Go `gen/cmd/eva/ScanView.go:962-1045`:

    _t1 := s.Root()
    var _t2 *int64
    if _t1 != nil { _t2 = rt.Ptr(_t1.Bytes) }
    if _t2 == nil { total = 1 } else { total = *_t2 }

`r?.category?.label ?: ""` becomes two such boxes (`_t4 *scan.Category`, `_t5 *string`) and 20 lines.

Wanted: `total = 1; if _t1 != nil { total = _t1.Bytes }`; `flag = ""; if r != nil { flag = r.Category.Label() }`.
Condition: the chain's result is read only by the elvis. If a later link is itself nullable (`a?.b?.c ?: d` with nullable `b` or `c`), test each nullable link and fall to the same default; the right side must be emitted once (use a flag-free `x := d` preset only when `d` has no side effect, else `if/else`).
`rt.Ptr` is inlined and the box usually stays on the stack, so this is readability. Where: `ExpressionToStatementLowering.kt`. Size: M.

## 8. `object.property++` through a temporary

Kotlin `src/main/kotlin/eva/hud/CanvasPainter.kt:54` `DrawCounts.rects++`
Go `gen/eva/hud/CanvasPainter.go:~82`: `_t1 := DrawCounts.Rects` / `DrawCounts.Rects = _t1 + 1`. Wanted: `DrawCounts.Rects++`.
Condition: the target is a plain field path without calls or index expressions (else it must be evaluated once, `p := ...`), the old value is unused, the property has no custom accessor. `d.dirs++` of `this` already prints as `++`. Where: the increment lowering output, `IrToGo.kt`. Size: S.

## 9. `coerceIn` and friends

Kotlin `src/main/kotlin/eva/Panels.kt:54` `val freeCells = ((1.0 - usedShare - cache) * n + 0.5).toInt().coerceIn(0, n)`
Go `gen/cmd/eva/Panels.go:104-116`: `_t1 := rt.DoubleToInt(..)`, `var freeCells int`, `if _t1 < 0 {..0} else if _t1 > n {..n} else {.._t1}` (8 lines).
Wanted: `freeCells := min(max(rt.DoubleToInt(..), 0), n)`.
Condition: integer types only, and the order matters: `min(max(v, lo), hi)` gives `hi` when `lo > hi`, today's code gives `lo` (documented, dialect.md:669) unless v > hi; so apply only when `lo <= hi` is provable (both constants) or emit a helper. `coerceAtLeast`/`coerceAtMost`/`minOf`/`maxOf` of integers are unconditionally `max`/`min`. Float/Double: keep the ifs (NaN and -0.0 differ from Go's builtins). Arguments are evaluated once by the builtin. Size: S.

## 10. Data classes

a. Kotlin `src/main/kotlin/eva/App.kt:47` `data class ProcessDetail(val pid: Int)`; Go `gen/cmd/eva/App.go:~58-75`: `if !rt.Is[*ProcessDetail](other) { return false }` then `_t1 := other.(*ProcessDetail)`. Wanted: `o, ok := other.(*ProcessDetail); if !ok { return false }`. Always correct in a generated `equals`. Also 18 `Equals`/`HashCode` and 19 `Copy` methods are emitted whether used or not (Q779 covers private classes only).
b. Kotlin `Main.kt:81` `o = o.copy(screenshot = ...)`; Go `gen/cmd/eva/Main.go:277`: `o = o.Copy(rt.Ptr(need(a, next)), o.Theme, o.Layout, ... 11 more o.X)`, repeated per option (14 `copy` sites in Main.kt, 26 in the project). App.go:~780 also needs `_t2 := _t1.Theme; _t3 := _t1.RefreshMs` temporaries to keep the order. Wanted at a call site with named arguments: `c := *o; c.Screenshot = rt.Ptr(need(a, next)); o = &c`.
Condition: the data class constructor only stores its properties (no `init`, no body property computed from them, no superclass with state) and no explicit `copy`. Counterexample: `data class R(val a: Int) { val d = a * 2; init { require(a > 0) } }` must call the constructor. Where: `lower/DataClassLowering.kt`, `DefaultArgsLowering.kt`. Size: S (a), M (b).

## 11. Converted slices and maps that are only ranged

Kotlin `src/main/kotlin/eva/sys/Sampler.kt:101,118` `for ((name, c) in diskIoCounters())`, `for (c in netIoCounters(true))`
Go `gen/eva/sys/Sampler.go:195,232`: `for name, c := range rt.PtrValues(rt.Must(disk.IOCounters()))` builds a second map with one heap box per entry; `range rt.PtrAll(..)` likewise.
Wanted: `for name, v := range rt.Must(disk.IOCounters()) { c := &v; ... }` (and `for _, v := range xs { c := &v }`).
Condition: the converted value is only the range operand. With per-iteration variables `&v` is a distinct copy, so storing `c` stays right. Where: `codegen/GoCalls.kt` result conversion or a GoTidy step. Size: S/M. Cold here (once per sample).

---

## Ten longest generated functions (Go lines without comments; Kotlin lines of the function)

| Go function (file:line) | Go | Kotlin | why it grew |
|---|---:|---:|---|
| SystemSource.Sample, gen/eva/sys/Sampler.go:80 | 172 | ~124 | five `try` blocks as recover closures (needed: multi-statement), if/else expressions as `var` |
| SystemSource.readProcs, Sampler.go:479 | 166 | 61 | five try closures (#4), elvis temporaries, `keys.filter` (#3) |
| DiskScan.list, gen/eva/scan/Scanner.go:431 | 130 | ~89 | error checks, inlined `withLock`, `if` expressions |
| App.OnKey, gen/cmd/eva/App.go:1154 | 124 | ~63 | inlined `dropLast`, `when` to if/else chain |
| PlanBoard, gen/eva/scan/Board.go:229 | 121 | ~60 | comparator chains (#1), inlined filter/sum |
| Ui_settingsOverlay, gen/cmd/eva/Overlays.go:398 | 120 | ~53 | nested builder literals, `var` per `if` argument |
| ui_scanSidePanel, gen/cmd/eva/ScanView.go:670 | 112 | ~46 | same, plus safe-call boxes |
| ui_scanRow, ScanView.go:953 | 110 | 21 | safe-call/elvis (#7), `var _t; if` per argument |
| Distribute, gen/eva/hud/Layout.go:337 | 109 | ~58 | `if`/min expressions as `var` + branches |
| Squarify, gen/eva/scan/Treemap.go:13 | 107 | ~58 | same |

(Kotlin lengths marked ~ are approximate.) The general cause after #4 and #7: a Kotlin `if` expression used as an argument is 5-7 Go lines (163 `var _t/if` sites, 81 functions). That shape is what hand-written Go does too; no finding.

## Checked and fine
- UI builder closures: they are real function values written by the author; no inline-able lambda leaves a func literal (as P-338). Empty vararg `[]hud.Style{}` does not allocate.
- Numeric code: no `float32(float64(x))` round trips; conversions are the ones Kotlin has; `rt.DoubleToInt` (47) carries Kotlin's saturation and NaN rule.
- String templates: `strconv.Itoa`, `rt.FormatFloat`/`FormatDouble`; no `fmt.Sprintf` or boxing seen in per-frame code.
- Top-level properties: plain package variables; `init()` only registers class names; `Themes()` lazy object is the documented rule.
- `Rgb.toColor()` returns `*widget.Color` through `rt.Ptr` and is dereferenced at 15 sites: a struct-by-value box (P-350/ADR-0055 family); escapes only if not inlined. Not measured.
- Go interfaces implemented from Kotlin (`Layout_` twin, `rt.Ptr`): P-434 won't fix.
- Locals named `len` shadow the builtin (CanvasPainter.go, `Line`): allowed by P-245 because the function does not use the builtin.
- `coerceIn` with min > max returns min where Kotlin throws: documented (dialect.md:669); the "S4" it waits for is done, so the owner may want to revisit.

## Not checked
No run of the app, no CPU or heap profile of a live frame, no bounds-check study, `*_test.go` not read. #4, #11 not benchmarked. The hand edits for #1-#3 were tested with `go test ./gen/eva/...` only (not gen/cmd/eva); `readProcs` itself may not be covered by those tests.

App code, one line: `compareProcs` lowercases both names on every comparison of the NAME sort (`Procs.kt`), and `queryProcs` runs on each sample.
