package config

import auth.Acl
import auth.User

/** A small DSL; it builds types of `auth`, so a test of `auth` that uses it closes an import cycle unless it is external. */
class AclBuilder {
    private val users = mutableListOf<User>()

    fun admin(name: String) {
        users.add(User(name, true))
    }

    fun guest(name: String) {
        users.add(User(name, false))
    }

    fun build(): Acl = Acl(users.toList())
}

fun acl(block: AclBuilder.() -> Unit): Acl {
    val b = AclBuilder()
    b.block()
    return b.build()
}
