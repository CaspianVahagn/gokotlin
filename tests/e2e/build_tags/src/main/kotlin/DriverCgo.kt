@file:GoBuild("cgo")

import gokotlin.GoBuild

fun driver(): String = "mattn-cgo"

fun dsn(): String = "file:app.db?cache=shared"
