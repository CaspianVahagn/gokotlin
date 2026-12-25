@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.text

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.regexReplaceBy
import kotlin.sequences.Sequence

// P-515 (ADR-0062): `Regex` is Go's `regexp` in the package rt/regex (TypeMapper); the syntax is RE2 and ranges count bytes. `RegexLowering` checks a
// constant pattern, turns a `range` into its bounds and rejects the functions that start at an index.

/** An option of a [Regex] (an `int` of rt/regex); the other options of Kotlin/JVM are not provided. */
public enum class RegexOption { IGNORE_CASE, MULTILINE, LITERAL, DOT_MATCHES_ALL }

/** A regular expression in Go's syntax (RE2): no lookaround and no back references. */
public class Regex {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.New(\$0)")
    public constructor(pattern: String)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.New(\$0, \$1)")
    public constructor(pattern: String, option: RegexOption)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.NewSet(\$0, \$1)")
    public constructor(pattern: String, options: Set<RegexOption>)

    @get:GoIntrinsic("\$0.Pattern()")
    public val pattern: String

    @get:GoIntrinsic("\$0.Options()")
    public val options: Set<RegexOption>

    /** True if the whole of [input] matches. */
    @GoIntrinsic("\$0.Matches(\$1)")
    public infix fun matches(input: String): Boolean

    @GoIntrinsic("\$0.ContainsMatchIn(\$1)")
    public fun containsMatchIn(input: String): Boolean

    @GoIntrinsic("\$0.Find(\$1)")
    public fun find(input: String): MatchResult?

    /** The matches in [input], found one after the other as the sequence is read. */
    @GoIntrinsic("\$0.FindAll(\$1)")
    public fun findAll(input: String): Sequence<MatchResult>

    @GoIntrinsic("\$0.MatchEntire(\$1)")
    public fun matchEntire(input: String): MatchResult?

    /** Every match replaced; `$1` and `${name}` in [replacement] are groups, `\` takes the next character as it is. */
    @GoIntrinsic("\$0.Replace(\$1, \$2)")
    public fun replace(input: String, replacement: String): String

    @GoIntrinsic("\$0.ReplaceFirst(\$1, \$2)")
    public fun replaceFirst(input: String, replacement: String): String

    /** At most [limit] pieces, 0 for all. */
    @GoIntrinsic("\$0.Split(\$1, \$2)")
    public fun split(input: String, limit: Int = 0): List<String>

    // left out (ADR-0062): Go has no search from an index that keeps the meaning of `^` and `\b`; a call is a diagnostic
    public fun find(input: String, startIndex: Int): MatchResult?
    public fun findAll(input: String, startIndex: Int): Sequence<MatchResult>
    public fun matchAt(input: String, index: Int): MatchResult?
    public fun matchesAt(input: String, index: Int): Boolean

    /** Identity, as on the JVM. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HashCode(\$0)")
    public override fun hashCode(): Int

    @GoIntrinsic("\$0.String()")
    public override fun toString(): String

    public companion object {
        @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.New(\$0, `github.com/CaspianVahagn/gokotlin/rt/regex`.RegexOptionLiteral)")
        public fun fromLiteral(literal: String): Regex

        /** A pattern that matches [literal] (Go's `QuoteMeta`). */
        @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Escape(\$0)")
        public fun escape(literal: String): String

        @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.EscapeReplacement(\$0)")
        public fun escapeReplacement(literal: String): String
    }
}

/** [input] with every match replaced by what [transform] gives for it, taken as it is. */
public inline fun Regex.replace(input: String, crossinline transform: (MatchResult) -> CharSequence): String = regexReplaceBy(input, this) { transform(it).toString() }

/** One match of a [Regex]. */
public class MatchResult private constructor() {
    @get:GoIntrinsic("\$0.Value()")
    public val value: String

    /** The byte indexes of the match: `s.substring(m.range)` is [value]. */
    public val range: kotlin.ranges.IntRange

    /** The text of every group, `""` for one that did not take part; group 0 is the match. */
    @get:GoIntrinsic("\$0.GroupValues()")
    public val groupValues: List<String>

    @get:GoIntrinsic("\$0")
    public val groups: MatchGroupCollection

    @get:GoIntrinsic("\$0")
    public val destructured: Destructured

    /** Identity, as on the JVM. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HashCode(\$0)")
    public override fun hashCode(): Int

    @GoIntrinsic("\$0.Next()")
    public fun next(): MatchResult?

    /** `val (a, b) = match.destructured`: the groups 1 and up. */
    public class Destructured private constructor() {
        @get:GoIntrinsic("\$0")
        public val match: MatchResult

        @GoIntrinsic("\$0.GroupValues()[1:]")
        public fun toList(): List<String>

        @GoIntrinsic("\$0.Group(1)")
        public operator fun component1(): String

        @GoIntrinsic("\$0.Group(2)")
        public operator fun component2(): String

        @GoIntrinsic("\$0.Group(3)")
        public operator fun component3(): String

        @GoIntrinsic("\$0.Group(4)")
        public operator fun component4(): String

        @GoIntrinsic("\$0.Group(5)")
        public operator fun component5(): String

        @GoIntrinsic("\$0.Group(6)")
        public operator fun component6(): String

        @GoIntrinsic("\$0.Group(7)")
        public operator fun component7(): String

        @GoIntrinsic("\$0.Group(8)")
        public operator fun component8(): String

        @GoIntrinsic("\$0.Group(9)")
        public operator fun component9(): String

        @GoIntrinsic("\$0.Group(10)")
        public operator fun component10(): String
    }
}

/** A group of a match. */
public class MatchGroup private constructor() {
    @get:GoIntrinsic("\$0.Value")
    public val value: String

    /** The byte indexes of the group. */
    public val range: kotlin.ranges.IntRange
}

/** The groups of a match, by number and by the name of `(?<name>...)`. */
public class MatchGroupCollection private constructor() {
    @get:GoIntrinsic("\$0.GroupCount()")
    public val size: Int

    @GoIntrinsic("\$0.GroupAt(\$1)")
    public operator fun get(index: Int): MatchGroup?

    @GoIntrinsic("\$0.GroupNamed(\$1)")
    public operator fun get(name: String): MatchGroup?
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.New(\$0)")
public fun String.toRegex(): Regex

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.New(\$0, \$1)")
public fun String.toRegex(option: RegexOption): Regex

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.NewSet(\$0, \$1)")
public fun String.toRegex(options: Set<RegexOption>): Regex

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Matches(\$0, \$1)")
public infix fun String.matches(regex: Regex): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Contains(\$0, \$1)")
public operator fun String.contains(regex: Regex): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Replace(\$0, \$1, \$2)")
public fun String.replace(regex: Regex, replacement: String): String

public inline fun String.replace(regex: Regex, crossinline transform: (MatchResult) -> CharSequence): String = regexReplaceBy(this, regex) { transform(it).toString() }

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.ReplaceFirst(\$0, \$1, \$2)")
public fun String.replaceFirst(regex: Regex, replacement: String): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Split(\$0, \$1, \$2)")
public fun String.split(regex: Regex, limit: Int = 0): List<String>
