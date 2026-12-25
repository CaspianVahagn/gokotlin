// P-163 (GK-031, ADR-0047): on a Go name clash a type keeps its name, then a property, then a function; the declaration order no longer decides.

// the DSL entry function comes first, the class it builds keeps `Pipeline`: the function is `BuildPipeline` (P-544, ADR-0065)
fun pipeline(name: String, block: PipelineBuilder.() -> Unit): Pipeline {
    val b = PipelineBuilder(name)
    b.block()
    return b.build()
}

class Pipeline(val name: String, val stages: List<String>)

class Settings(var retries: Int)

class PipelineBuilder(private val name: String) {
    private val stages = mutableListOf<String>()

    // GK-005: a configuring function before the property of the same name: the property keeps the field name `Settings`, the method is `WithSettings`
    fun settings(block: Settings.() -> Unit) {
        settings.block()
    }

    val settings = Settings(1)

    fun stage(s: String) {
        stages += s
    }

    fun build() = Pipeline(name, stages.toList())
}

// a function before a property: the package variable keeps `Version`
fun version(): String = "v" + version

val version = "1.0"

// a property before a type: the type keeps `Counter`
var counter = 0

class Counter(var n: Int)

fun main() {
    val p = pipeline("build") {
        stage("compile")
        stage("test")
        settings { retries = 3 }
        println(settings.retries)
    }
    println(p.name + " " + p.stages.joinToString(","))
    println(version())
    counter += Counter(2).n
    println(counter)
}
