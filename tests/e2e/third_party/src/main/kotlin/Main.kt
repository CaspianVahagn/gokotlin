import go.github.com.google.uuid.*

fun main() {
    val id = parse("123e4567-e89b-12d3-a456-426614174000")
    println(id.string())
    println(id.version().string())
    println(id.urn())
    println(parseResult("not-a-uuid").isFailure)
    println(newString().length)
}
