# P-853 · gokt-realworld: login is 13 % slower than the original

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | - |

## Goal
Know why, and close the gap if it is in the generated code, the stdlib or `rt`.

## Scope
Measured 2026-12-30 with 0.22.3-alpha (`realworld-kmp/bench` in the showcase, 16 clients, 8 threads, 2 runs each, in turns): login 6,447 and 6,514 requests per second against 7,422 and 7,449 of the original Go program, CPU per request 245 against 210 microseconds. One article is 3 % faster than the original, the list 4 % slower, a new article equal. So it is in the path of login: decoding the body, the validation, one query, `generateToken`, the answer.

- in: profiles of both programs (`pprof -diff_base`), the same with `GOMAXPROCS=1`, where the noise is far smaller; allocations per request
- out: the single database connection, which both share

## Acceptance criteria
- [x] the cause is named with numbers; fixed in gokt or in the port, or listed as a won't fix with the reason
- [x] login within 0.05 of the original (with the change to the port below; the showcase itself is not changed yet)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause: **not gokt, but the columns that the port selects.** The original (sqlc) reads all 8 columns of `users`, the port reads 6 (`USER_COLUMNS` in `sqlite/Queries.kt`). SQLite takes 280 bytes a column for the column names of a statement (5 cells of 56 bytes). 1,680 bytes are too many for its small-block pool (1,200) and fall into the 2,048 bytes class of `modernc.org/memory`, where nothing else lives during a login. So the driver maps a page of memory for each query and unmaps it when the statement is closed (`Allocator.newSharedPage`, `UintptrFree`). 8 columns (2,240 bytes) are in the 4,096 bytes class, whose page always has another user.
- Profile (`GOMAXPROCS=1`, one client): `Allocator.mmap` is 0.34 of 2.61 s in the port and absent in the original; with the `munmap` at the close that is about the whole difference.
- What does not depend on the load, per login:

  | | original | port | port with 8 columns |
  |---|---|---|---|
  | page faults | 0.01 | 1.01 | 0.01 |
  | bytes allocated | 9,222 | 8,191 | 9,216 |
  | allocations | 170.7 | 147.7 | 179.7 |

  The generated code allocates less than the original, so there is nothing to win in gokt for this path.
- The same in plain Go: `SELECT` of n columns of one row, `GOMAXPROCS=1`: 13 to 14 µs for 4 columns, 31 to 48 for 5, 6 and 7 (one page fault each), 21 to 22 for 8, 15 to 17 for 10.
- Fix: the port selects the same columns as the original. The patch, checked with `git apply --check`, built with gokt 0.22.3-alpha, 26 of 27 acceptance cases as before (the one other is the documented difference):

```diff
--- a/gokt-realworld/src/main/kotlin/sqlite/Queries.kt
+++ b/gokt-realworld/src/main/kotlin/sqlite/Queries.kt
@@ -18,6 +18,8 @@
     val password: String,
     val bio: String?,
     val image: String?,
+    val createdAt: Time,
+    val updatedAt: Time,
 )
 
 class Tag(val id: Long, val name: String)
@@ -72,7 +74,9 @@
 
 class FavoriteCount(val articleId: Long, val count: Long)
 
-private const val USER_COLUMNS = "id, username, email, password, bio, image"
+// All columns of the table, as sqlc selects them. Not only for the fields: modernc.org/sqlite v1.40.1 maps and unmaps a page of memory
+// for every query of 5, 6 or 7 columns, which costs a login about 15 of 120 microseconds.
+private const val USER_COLUMNS = "id, username, email, password, bio, image, created_at, updated_at"
 private const val ARTICLE_COLUMNS = "id, slug, title, description, body, author_id, created_at, updated_at"
 private const val LIST_COLUMNS = """a.id, a.slug, a.title, a.description, a.created_at, a.updated_at, a.author_id,
     u.username, u.bio, u.image"""
@@ -87,8 +91,10 @@
     var password = ""
     var bio: String? = null
     var image: String? = null
-    scan(ptr(id), ptr(username), ptr(email), ptr(password), ptr(bio), ptr(image))
-    return User(id, username, email, password, bio, image)
+    var createdAt = Time()
+    var updatedAt = Time()
+    scan(ptr(id), ptr(username), ptr(email), ptr(password), ptr(bio), ptr(image), ptr(createdAt), ptr(updatedAt))
+    return User(id, username, email, password, bio, image, createdAt, updatedAt)
 }
 
 fun Rows.articleRow(): ArticleRow {
```

- CPU per login with `GOMAXPROCS=1` and one client, 8 runs each in turns, lowest and median: original 106.7 and 114.2 µs, port 121.7 and 126.7, port with 8 columns 106.7 and 113.8. So the gap exists with one processor too, and the patch closes it (median 0.4 % below the original).
- With 16 clients the other work on the machine decided the numbers (2,774 to 9,760 requests per second for the same original program), so the figures of the ticket are not measured again there. To repeat on an idle machine: `bench load -scenario login`.
- Deviations: no golden and no change of the compiler, because gokt is not the cause; the driver's behaviour is in the Won't fix list of `CHANGELOG.md`.
