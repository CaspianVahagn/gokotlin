@file:GoBuild("!cgo")

package platform

import gokotlin.GoBuild

fun driver(): String = "modernc-purego"

fun dsn(): String = "file:app.db?_pragma=busy_timeout(5000)"
