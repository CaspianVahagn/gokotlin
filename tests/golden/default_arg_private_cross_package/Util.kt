package util

// a third package: lib's helper calls px, whose default needs a helper of its own here

private val unit = "px"

fun px(n: Int, u: String = unit) = "$n$u"
