@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.io

import gokotlin.internal.GoIntrinsic

@GoIntrinsic("fmt.Println")
public fun println(message: Any?)

@GoIntrinsic("fmt.Println")
public fun println()

@GoIntrinsic("fmt.Print")
public fun print(message: Any?)
