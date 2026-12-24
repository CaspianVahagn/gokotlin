package auth

class User(val name: String, val admin: Boolean)

class Acl(val users: List<User>) {
    fun allows(name: String): Boolean = users.any { it.name == name && it.admin }
}
