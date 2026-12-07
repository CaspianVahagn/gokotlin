import assets.template
import assets.templates
import assets.templatesWithHidden
import gokotlin.GoEmbed
import gokotlin.embedded

// P-117: text, bytes and a directory behind go.embed.FS, from src/main/resources
@GoEmbed("banner.txt")
val banner: String = embedded()

@GoEmbed("data/logo.bin")
val logo: ByteArray = embedded()

fun main() {
    print(banner)
    println("banner has ${banner.length} bytes, ${banner.lines().size - 1} lines")
    println("logo: ${logo.size} bytes, first ${logo[0].toInt() and 0xff}, last ${logo[logo.size - 1].toInt() and 0xff}")
    print(template("index.html"))
    print(template("partials/footer.html"))
    for (e in templates.readDir("templates")) println("templates/" + e!!.name() + " " + e.isDir())
    println("with all: " + templatesWithHidden.readDir("templates").size)
}
