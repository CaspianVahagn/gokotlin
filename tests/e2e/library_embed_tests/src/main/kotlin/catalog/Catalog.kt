package catalog

import store.migrationList
import store.schema

/** The library's embedded schema and migrations, read through its API. */
fun summary(): String = schema.trim() + " (" + migrationList().size + " migrations)"
