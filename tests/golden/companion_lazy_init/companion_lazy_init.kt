fun make(label: String): String {
    println("init " + label)
    return label.uppercase()
}

class Config(val name: String) {
    companion object {
        val default = make("default")
        var count = make("count").length
        const val LIMIT = 3
        fun describe(): String = "Config:" + default
    }
}

class Plain {
    companion object {
        val x = 5
    }
}

class Second {
    companion object {
        val tag = make("tag")
        fun hello() = "hello"
    }
}

class Third(val id: Int) {
    companion object {
        val boot = make("boot")
    }
}

class Registry private constructor() {
    companion object {
        val instance: Registry = Registry().also { println("registry created") }
    }
}

fun main() {
    println("start")
    println(Config.LIMIT)
    println(Plain.x)
    println(Config.default)
    Config.count += 1
    println(Config.count)
    println(Config.describe())
    val c = Config("a")
    println(c.name)
    println("before")
    println(Second.hello())
    println("make third")
    val t = Third(1)
    println(t.id)
    println(Registry.instance === Registry.instance)
}
