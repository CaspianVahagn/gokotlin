package store

import go.embed.FS
import gokotlin.GoEmbed
import gokotlin.embedded

// resolved against the library's own src/main/resources, not against the app's
@GoEmbed("migrations")
val migrations: FS = embedded()

@GoEmbed("schema.txt")
val schema: String = embedded()

/** The migration files in order, each with its first line. */
fun migrationList(): List<String> {
    val out = ArrayList<String>()
    for (e in migrations.readDir("migrations")) {
        val name = e!!.name()
        out.add(name + ": " + migrations.readFile("migrations/" + name).decodeToString().lines().first())
    }
    return out
}
