@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.io

import gokotlin.internal.GoBuiltin

@GoBuiltin("fmt.Println")
public fun println(message: Any?)

@GoBuiltin("fmt.Println")
public fun println()

@GoBuiltin("fmt.Print")
public fun print(message: Any?)
