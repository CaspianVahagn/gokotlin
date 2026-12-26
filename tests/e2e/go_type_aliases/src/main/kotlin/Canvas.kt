import go.example.com.lib.canvas.*

/** P-660: the types of an internal package under the aliases of a public one: fields, methods, constants, kinds. */
class Invert(var seen: Mode? = null) : Filter {
    override fun apply(m: Image, mode: Mode): Int {
        seen = mode
        if (m.width() == 0) throw IllegalStateException("empty")
        return m.data().size
    }
}

class Album(val format: ImageFormat) {
    val images = ArrayList<Image>()
    fun add(w: Int): Image = newImage(w, 1, format).also { images.add(it) }
}

fun name(f: ImageFormat): String = when (f) {
    FormatGray -> "g"
    FormatRGBA -> "c"
    else -> "?"
}

fun kind(x: Any?): String = when (x) {
    is Image -> "image ${x.width()}"
    is ImageFormat -> "format $x"
    is Point -> "point ${x.sum()}"
    else -> "other"
}

fun canvas() {
    val image = newImage(8, 2, FormatRGBA)
    println("${image.width()} ${image.data().size} ${image.format} ${image.format.bytes()} ${image.format == FormatRGBA} ${Default == FormatRGBA}")
    image.format = FormatGray
    println("${name(image.format)} ${name(FormatRGBA)} ${ImageFormat(1)} ${FormatGray < FormatRGBA} ${ModeMultiply.toPlainString()}")
    println(newImageResult(-1, 1, FormatGray).exceptionOrNull()?.message)
    println(image.setResult(1000, 1u).isFailure)

    val origin = Point()
    origin.x = 3
    image.origin = origin
    origin.x = 9
    println("${image.origin.x} ${image.clone()?.origin?.sum()}")
    image.tags = mutableMapOf("a" to 1)
    println(image.tags["a"])

    val options = Options()
    options.format = FormatRGBA
    options.mode = ModeMultiply
    options.at = origin
    options.image = image
    println("${summary(options)} ${options.image?.width()}")

    val invert = Invert()
    println("${run(invert, image)} ${invert.seen == ModeScreen} ${runResult(invert, Image()).isFailure}")
    shade(image) { x, y -> (x + y).toUByte() }
    println(image.data()[4])

    var closed = 0
    image.onClose = { m -> closed += m.width() }
    println(image.use { it.width() * 2 })
    println(closed)

    val formats = formats()
    println("${formats.len()} ${formats["c"]} ${formats["x"]}")
    val layer = newLayer(image, "top")
    println("${layer.name} ${layer.width()} ${layer.format}")
    println(newCounter().add(2).add(3).n)
    val album = Album(FormatGray)
    println("${album.add(5).data().size} ${album.images.size}")
    println(listOf(image, FormatGray, origin, 1).map { kind(it) })
}
