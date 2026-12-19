package lib

import go.text.template.FuncMap

// P-198b: inferred types that are Go named types: the header writes the alias, which carries @GoNamedType, so a program converts the value where Go needs the named type

private val funcs: FuncMap = mapOf("up" to "UP")

fun funcsOf() = funcs
fun allFuncs() = listOf(funcs, funcs)
val firstFuncs = allFuncs().first()
