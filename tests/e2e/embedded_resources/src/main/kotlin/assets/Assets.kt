package assets

import go.embed.FS
import gokotlin.GoEmbed
import gokotlin.embedded

// a library package of its own: its files are copied next to its Go package (gen/assets)
@GoEmbed("templates")
val templates: FS = embedded()

@GoEmbed("all:templates")
val templatesWithHidden: FS = embedded()

fun template(name: String): String = templates.readFile("templates/" + name).toByteArray().decodeToString()
