import go.embed.FS
import gokotlin.GoEmbed
import gokotlin.embedded

// P-117: the patterns are checked against the resources directory of the case

@GoEmbed("missing.txt")
val missing: String = embedded()

@GoEmbed("../outside.txt")
val outside: String = embedded()

@GoEmbed("/etc/passwd")
val absolute: String = embedded()

@GoEmbed("docs/*.nothing")
val noGlob: String = embedded()

@GoEmbed("hidden")
val hiddenOnly: String = embedded()

@GoEmbed("gosrc/src.go")
val goSource: String = embedded()

@GoEmbed("docs//a.txt")
val emptyElement: String = embedded()

@GoEmbed("docs/*")
val several: String = embedded()

@GoEmbed("all:hidden", "docs/ok.txt")
val fine: FS = embedded()

fun main() {
    println(fine.readFile("docs/ok.txt").size)
    println(missing + outside + absolute + noGlob + hiddenOnly + goSource + emptyElement + several)
}
