package text

import calc.add

fun countWords(s: String): Int = if (s.isBlank()) 0 else add(s.trim().split(" ").size, 0)
