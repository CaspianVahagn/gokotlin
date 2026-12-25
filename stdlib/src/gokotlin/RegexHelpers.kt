@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.internal

// P-515 (ADR-0062): what `Regex.replace` with a lambda and RegexLowering are written with.

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.ReplaceBy(\$0, \$1, \$2)")
public fun regexReplaceBy(input: String, regex: Regex, transform: (MatchResult) -> String): String

/** A [Regex] of a constant pattern, compiled once. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Constant(\$0)")
public fun regexConstant(pattern: String): Regex

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/regex`.Constant(\$0, \$1)")
public fun regexConstantOption(pattern: String, option: RegexOption): Regex

@GoIntrinsic("\$0.First()")
public fun regexFirst(match: MatchResult): Int

@GoIntrinsic("\$0.Last()")
public fun regexLast(match: MatchResult): Int

@GoIntrinsic("\$0.First()")
public fun regexGroupFirst(group: MatchGroup): Int

@GoIntrinsic("\$0.Last()")
public fun regexGroupLast(group: MatchGroup): Int
