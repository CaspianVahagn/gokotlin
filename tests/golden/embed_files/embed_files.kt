import go.embed.FS
import gokotlin.GoEmbed
import gokotlin.embedded

// P-117: files of src/main/resources are embedded with //go:embed: as text, as bytes, and as a tree behind go.embed.FS
@GoEmbed("banner.txt")
val banner: String = embedded()

@GoEmbed("blob.bin")
val blob: ByteArray = embedded()

@GoEmbed("docs", "banner.txt")
val files: FS = embedded()

fun main() {
    print(banner)
    println(blob.size)
    println(blob[3].toInt() and 0xff)
    println(files.readFile("docs/sub/b.md").toByteArray().decodeToString().trim())
    for (e in files.readDir("docs")) println(e!!.name() + " " + e.isDir())
    println(files.readFile("banner.txt").size)
}
