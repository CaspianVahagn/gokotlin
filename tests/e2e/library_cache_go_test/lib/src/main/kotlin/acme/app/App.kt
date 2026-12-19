package acme.app

import acme.core.greeting

fun shout(name: String): String = greeting(name).uppercase()
