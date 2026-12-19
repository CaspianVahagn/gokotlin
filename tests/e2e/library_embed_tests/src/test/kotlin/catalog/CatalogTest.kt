package catalog

import kotlin.test.*
import store.migrationList
import store.schema

class CatalogTest {
    @Test
    fun theLibrarysEmbeddedStringReachesTheTests() {
        assertEquals("store schema v2\n", schema)
    }

    @Test
    fun theLibrarysEmbeddedDirectoryIsListedInOrder() {
        assertEquals(listOf("001_users.sql: create table users (id int);", "002_orders.sql: create table orders (id int, user_id int);"), migrationList())
    }

    @Test
    fun thisPackageReadsTheLibrarysResourcesThroughItsApi() {
        assertEquals("store schema v2 (2 migrations)", summary())
    }
}
