// gokt-ext-go: log/slog io context time
//
// P-283 (ADR-0038, spec 08 section 4): a small `log/slog` helper package. A compiler-shipped extension source: every declaration is `inline`, so it emits no Go of its own.
// `jsonLogger(w) { level = LevelDebug }` / `textLogger(w) { }` build `slog.New(slog.NewJSONHandler(w, opts))` with the bound `slog.HandlerOptions` as receiver; `attr(key, v)` is one name for the
// typed `slog.String`, `Int`, `Int64`, `Bool`, `Float64`, `Duration`, `Time` and `Any` constructors; `ifEnabled(level) { }` guards expensive logging. Go's own key-value form
// `log.info("msg", "k", v)` needs nothing. A Kotlin `Pair` (`"k" to v`) is NOT a key-value pair: it reaches Go's `...any` as a struct and slog prints `!BADKEY`.
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.slog

import go.context.Context
import go.context.background
import go.io.Writer
import go.log.slog.Attr
import go.log.slog.HandlerOptions
import go.log.slog.Level
import go.log.slog.Logger
import go.log.slog.any as slogAny
import go.log.slog.bool as slogBool
import go.log.slog.duration as slogDuration
import go.log.slog.float64 as slogFloat64
import go.log.slog.int as slogInt
import go.log.slog.int64 as slogInt64
import go.log.slog.new as slogNew
import go.log.slog.newJSONHandler
import go.log.slog.newTextHandler
import go.log.slog.string as slogString
import go.log.slog.time as slogTime
import go.time.Duration
import go.time.Time

/** `slog.New(slog.NewJSONHandler(w, opts))`; [configure] runs with the `slog.HandlerOptions` as receiver (`level`, `addSource`, `replaceAttr`). */
inline fun jsonLogger(w: Writer, configure: HandlerOptions.() -> Unit = {}): Logger {
    val opts = HandlerOptions()
    opts.configure()
    return slogNew(newJSONHandler(w, opts))
}

/** `slog.New(slog.NewTextHandler(w, opts))`; [configure] runs with the `slog.HandlerOptions` as receiver. */
inline fun textLogger(w: Writer, configure: HandlerOptions.() -> Unit = {}): Logger {
    val opts = HandlerOptions()
    opts.configure()
    return slogNew(newTextHandler(w, opts))
}

/** `slog.String(key, value)`. */
inline fun attr(key: String, value: String): Attr = slogString(key, value)

/** `slog.Int(key, value)`. */
inline fun attr(key: String, value: Int): Attr = slogInt(key, value)

/** `slog.Int64(key, value)`. */
inline fun attr(key: String, value: Long): Attr = slogInt64(key, value)

/** `slog.Bool(key, value)`. */
inline fun attr(key: String, value: Boolean): Attr = slogBool(key, value)

/** `slog.Float64(key, value)`. */
inline fun attr(key: String, value: Double): Attr = slogFloat64(key, value)

/** `slog.Duration(key, value)`. */
inline fun attr(key: String, value: Duration): Attr = slogDuration(key, value)

/** `slog.Time(key, value)`. */
inline fun attr(key: String, value: Time): Attr = slogTime(key, value)

/** `slog.Any(key, value)`: any other value, also a `slog.LogValuer`. */
inline fun attr(key: String, value: Any?): Attr = slogAny(key, value)

/** `if log.Enabled(context.Background(), level) { ... }`: [block] runs with the logger as receiver only when [level] is enabled. */
inline fun Logger.ifEnabled(level: Level, block: Logger.() -> Unit) {
    if (enabled(background(), level)) block()
}

/** `if log.Enabled(ctx, level) { ... }` with an explicit context. */
inline fun Logger.ifEnabled(ctx: Context, level: Level, block: Logger.() -> Unit) {
    if (enabled(ctx, level)) block()
}
