package base

// P-328 (MK-11): in a project of several packages a `protected` member is exported, so a subclass of another package can call and override it
open class Config {
    protected var name: String = "base"
    protected val extensions = ArrayList<String>()

    // goktmark's shape: the configuration of a format copies the base fields into a new one
    protected fun copyTo(to: Config) {
        to.name = name
        to.extensions.addAll(extensions)
    }

    protected open fun label(): String = "config $name"

    // overridden in another package without a `super` call: the base must call the override
    protected open fun kind(): String = "base"

    fun describe(): String = kind() + ": " + label() + " " + extensions

    fun register(ext: String) {
        extensions.add(ext)
    }
}

// a subclass of the same package
class Plain : Config() {
    override fun label(): String = "plain " + super.label()
}
