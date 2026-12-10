package app

import go.embed.FS
import gokotlin.GoEmbed
import gokotlin.embedded
import store.migrationList
import store.schema

// the app's own resources: the same pattern as the library's, other files
@GoEmbed("migrations")
val own: FS = embedded()

fun main() {
    print(schema)
    for (m in migrationList()) println(m)
    for (e in own.readDir("migrations")) println("app: " + e!!.name())
}
