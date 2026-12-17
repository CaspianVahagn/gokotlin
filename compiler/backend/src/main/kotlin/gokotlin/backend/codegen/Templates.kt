package gokotlin.backend.codegen

import gokotlin.goast.BasicLit
import gokotlin.goast.Binary
import gokotlin.goast.Call
import gokotlin.goast.Conversion
import gokotlin.goast.GoExpr
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.ImportRegistry
import gokotlin.goast.Selector
import gokotlin.goast.SourcePos

/**
 * S1-05: string templates and `String + x`. Every operand becomes a Go `string` expression, adjacent literals are merged, the
 * parts are joined with `+` (left to right, the evaluation order of Kotlin).
 *
 * Conversions (by Kotlin type): `String` as is, `Int`/`Short`/`Byte` `strconv.Itoa`, `Long` `strconv.FormatInt(x, 10)`,
 * `Boolean` `strconv.FormatBool`, `Char` `string(c)`, `Double`/`Float` `rt.FormatDouble` / `rt.FormatFloat` (Go's own formatting prints
 * `5` for `5.0`, Q39), `Any`/`Any?` `fmt.Sprint(x)`. Constants are converted by the compiler and merged into the neighbouring literals.
 */
object Templates {
    const val RT = "github.com/CaspianVahagn/gokotlin/rt"

    /** One operand: a compile-time [text] or an already translated Go string expression. */
    sealed interface Part {
        class Text(val text: String) : Part
        class Dynamic(val expr: GoExpr) : Part
    }

    /** The text Kotlin prints for the constant [v], or null for a value that has no text here (a lone surrogate, `null`). */
    fun constantText(v: Any?): String? = when (v) {
        is String -> v
        is Char -> if (v.isSurrogate()) null else v.toString()
        is Boolean, is Int, is Long, is Short, is Byte -> v.toString()
        is Double -> kotlinDouble(v)
        is Float -> kotlinDouble(v.toDouble(), v.toString())
        else -> null
    }

    // `Double.toString` of the JVM is what Kotlin prints (shortest digits, `1.0E10`); rt.FormatDouble reproduces it at run time
    private fun kotlinDouble(v: Double, text: String? = null): String = text ?: v.toString()

    /**
     * [e], a Go expression of Kotlin type [fq], as a Go string expression; null when the type has no conversion
     * (nullable types, user classes: S3-09 / S3-12).
     */
    fun toStringExpr(fq: String?, e: GoExpr, pos: SourcePos?, imports: ImportRegistry): GoExpr? {
        fun strconv(name: String, vararg args: GoExpr) = Call(Selector(Ident(imports.use("strconv")), name), args.toList(), pos = pos)
        return when (fq) {
            "kotlin.String" -> e
            "kotlin.Int" -> strconv("Itoa", e)
            "kotlin.Short", "kotlin.Byte" -> strconv("Itoa", Conversion(GoType.Named(null, "int"), e, pos))
            "kotlin.Long" -> strconv("FormatInt", e, BasicLit.int(10, pos))
            // P-07: an unsigned value prints as its unsigned number
            "kotlin.UByte", "kotlin.UShort", "kotlin.UInt" -> strconv("FormatUint", Conversion(GoType.Named(null, "uint64"), e, pos), BasicLit.int(10, pos))
            "kotlin.ULong" -> strconv("FormatUint", e, BasicLit.int(10, pos))
            "kotlin.Boolean" -> strconv("FormatBool", e)
            "kotlin.Char" -> Conversion(GoType.Named(null, "string"), e, pos)
            "kotlin.Double" -> Call(Selector(Ident(imports.use(RT)), "FormatDouble"), listOf(e), pos = pos)
            "kotlin.Float" -> Call(Selector(Ident(imports.use(RT)), "FormatFloat"), listOf(e), pos = pos)
            "kotlin.Any" -> Call(Selector(Ident(imports.use("fmt")), "Sprint"), listOf(e), pos = pos)
            // P-318 (RW-05): `"$sb"` of a StringBuilder (a *strings.Builder) is its text
            "kotlin.text.StringBuilder" -> Call(Selector(e, "String"), emptyList(), pos = pos)
            else -> null
        }
    }

    /** A nullable value type (a box, S3-09) as the Go string Kotlin prints: its value, or `null`. */
    fun nullableToString(fq: String?, e: GoExpr, pos: SourcePos?, imports: ImportRegistry): GoExpr {
        // P-356: the value types with a direct conversion have their own helper (no box of the value, rt/null.go); the rest goes through fmt
        val name = when (fq) {
            "kotlin.Double" -> "StrDouble"; "kotlin.Float" -> "StrFloat"; "kotlin.Char" -> "StrChar"
            "kotlin.Int" -> "StrInt"; "kotlin.Long" -> "StrLong"; "kotlin.Short" -> "StrShort"; "kotlin.Byte" -> "StrByte"
            "kotlin.UInt" -> "StrUInt"; "kotlin.ULong" -> "StrULong"; "kotlin.UShort" -> "StrUShort"; "kotlin.UByte" -> "StrUByte"
            "kotlin.Boolean" -> "StrBool"; "kotlin.String" -> "StrString"
            else -> "Str"
        }
        return Call(Selector(Ident(imports.use(RT)), name), listOf(e), pos = pos)
    }

    /** `a + b + c` for [parts], literals merged; an empty list is `""`. The result is always a Go `string`. */
    fun concat(parts: List<Part>, pos: SourcePos?): GoExpr {
        val merged = ArrayList<Part>()
        for (p in parts) {
            val last = merged.lastOrNull()
            when {
                p is Part.Text && p.text.isEmpty() -> {}
                p is Part.Text && last is Part.Text -> merged[merged.size - 1] = Part.Text(last.text + p.text)
                else -> merged += p
            }
        }
        if (merged.isEmpty()) return BasicLit.string("", pos)
        val exprs = merged.map { if (it is Part.Text) BasicLit.string(it.text, pos) else (it as Part.Dynamic).expr }
        return exprs.reduce { l, r -> Binary("+", l, r, pos) }
    }
}
