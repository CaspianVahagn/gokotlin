# Second opinion on the stdlib workflow DSLs (2026-12-13)

The owner pasted this second opinion ("B") into `docs/spec/08-stdlib-dsls.md` on 2026-12-13; it is kept here unchanged, and the spec now holds the merged design with a verdict on each of its ideas.

## Second Opinion: 

I would design these as a set of small, compiler-shipped DSLs under gokotlin.*, following the same philosophy as your gokotlin.http DSL:

- Kotlin syntax on the surface.
- Go standard library semantics underneath.
- No wrapper runtime, unless absolutely necessary.
- DSL declarations are inline and compile directly to standard-library calls.
- Preserve access to the underlying Go APIs whenever the DSL isn't sufficient.
- Avoid recreating Kotlin/JVM APIs that don't make sense in Go.

I looked at the project and the HTTP DSL. I particularly like the fact that newServeMux { } compiles to an ordinary http.NewServeMux() and HandleFunc, rather than introducing a framework or a new routing abstraction. That's the design principle I'd extend to the other packages.

gokotlin

+1

My recommendation is to make the DSLs feel like a coherent standard-library layer rather than six unrelated Kotlin libraries.

1. database/sql — gokotlin.sql

The goal should be to make database access concise while retaining explicit resource management and SQL semantics.

Proposed API

kotlin

import gokotlin.sql.*
import go.database.sql.DB

data class User(
val id: Long,
val name: String,
val email: String
)

fun findUser(db: DB, id: Long): User? =
db.queryOneOrNull(
"SELECT id, name, email FROM users WHERE id = ?",
id
) { row ->
User(
id = row.long("id"),
name = row.string("name"),
email = row.string("email")
)
}

fun allUsers(db: DB): List<User> =
db.query(
"SELECT id, name, email FROM users ORDER BY id"
) { row ->
User(
row.long("id"),
row.string("name"),
row.string("email")
)
}

fun createUser(db: DB, name: String, email: String) {
db.exec(
"INSERT INTO users (name, email) VALUES (?, ?)",
name,
email
)
}

Transactions

This is where a DSL can make a particularly nice improvement.

kotlin

fun transfer(db: DB, from: Long, to: Long, amount: Double) {
db.transaction {
exec(
"UPDATE accounts SET balance = balance - ? WHERE id = ?",
amount, from
)

        exec(
            "UPDATE accounts SET balance = balance + ? WHERE id = ?",
            amount, to
        )
    }
}

The intended generated Go:

go

tx, err := db.BeginTx(ctx, nil)
if err != nil {
panic(err)
}

defer tx.Rollback()

_, err = tx.ExecContext(ctx, query1, amount, from)
if err != nil {
panic(err)
}

_, err = tx.ExecContext(ctx, query2, amount, to)
if err != nil {
panic(err)
}

if err := tx.Commit(); err != nil {
panic(err)
}

I'd also support:

kotlin

db.transaction {
// ...
}

and:

kotlin

db.transaction(
isolation = Isolation.Serializable,
readOnly = true
) {
// ...
}

Important API decisions

- query: returns a list.
- queryOne: throws if no row exists.
- queryOneOrNull: returns nullable result.
- exec: returns sql.Result.
- transaction: commits on successful completion, rolls back on exceptions.
- withRows: provides explicit access to streaming rows when loading everything into memory isn't desirable.

One important detail: don't make query() the only way to read rows. Go's database/sql is designed around streaming, and the DSL shouldn't hide that.

2. encoding/json — gokotlin.json

This one should be very lightweight. Go already has an excellent JSON API. The DSL should mostly remove boilerplate around encoding and decoding.

Proposed API

kotlin

import gokotlin.json.*

data class User(
val name: String,
val age: Int,
val email: String?
)

fun main() {
val user = User(
name = "Alice",
age = 25,
email = null
)

    val json = user.toJson()

    println(json)

    val decoded = json.fromJson<User>()

    println(decoded.name)
}

Generated Go should be approximately:

go

data, err := json.Marshal(user)
if err != nil {
panic(err)
}

var decoded User
if err := json.Unmarshal([]byte(jsonString), &decoded); err != nil {
panic(err)
}

More advanced API

kotlin

val json = user.toJson {
pretty = true
escapeHtml = false
}

val user = json.fromJson<User>()

val users = jsonArrayFromJson<User>(jsonString)

For streaming:

kotlin

fun readUsers(reader: Reader): List<User> {
return json.decodeAll<User>(reader)
}

And encoding:

kotlin

json.encode(writer, user)

Struct tags

This is important because JSON tags are fundamental to Go.

I'd reuse the existing @GoTags mechanism rather than introduce another annotation.

kotlin

@GoTags("json")
data class User(
val name: String,
val email: String? = null,
val internalId: Long = 0
)

Ideally, support an explicit tag annotation or property-level tag syntax eventually:

kotlin

data class User(
@GoTag("json", "user_name,omitempty")
val name: String
)

The generated Go should remain a normal Go struct with struct tags.

My preference: Keep toJson() and fromJson<T>() as convenience extensions, but make encode, decode, marshal, and unmarshal available for users who need precise control.

Also, don't silently change Go's JSON behavior. In particular, preserve its handling of unknown fields, numbers, nulls, and custom MarshalJSON/UnmarshalJSON implementations.

3. os + io/fs — gokotlin.fs

I'd combine these under one DSL, because users generally think in terms of filesystem operations rather than the distinction between os and io/fs.

Package:

kotlin

import gokotlin.fs.*

I would avoid creating a Kotlin-style File abstraction. Go already has good filesystem primitives.

Basic operations

kotlin

fun main() {
val content = readText("config.json")

    writeText(
        "output.txt",
        "Hello from gokotlin!"
    )

    val exists = fileExists("config.json")

    val files = listFiles("src")
}

Directory DSL

kotlin

directory("build") {
create()

    directory("output") {
        create()
        writeText("result.txt", "Hello")
    }
}

Walking directories

This is an especially good candidate for a DSL.

kotlin

walk("src") {
files()

    onFile { path ->
        println("File: $path")
    }

    onDirectory { path ->
        println("Directory: $path")
    }

    filter { path ->
        path.endsWith(".kt")
    }
}

However, I'd keep a simple version too:

kotlin

val kotlinFiles = walk("src")
.filter { it.endsWith(".kt") }

Copying and moving

kotlin

copyFile(
source = "input.txt",
destination = "output.txt"
)

moveFile(
source = "old.txt",
destination = "new.txt"
)

delete("temp")

The most important design decision: FS

Go's io/fs abstraction is excellent. I'd expose it directly and build DSL extensions around it.

kotlin

fun loadTemplates(fs: FS): List<String> =
fs.walk("templates")
.filter { it.endsWith(".html") }

And support embedded filesystems naturally:

kotlin

@GoEmbed("templates/*")
object Templates

The intention is that generated code uses:

- os.ReadFile
- os.WriteFile
- os.MkdirAll
- os.Stat
- filepath.WalkDir
- fs.WalkDir
- io/fs.FS

One thing I'd be careful about: readText() should not be the only file-reading API. Provide streaming Reader and Writer access too, and don't make destructive operations look harmless.

4. log/slog — gokotlin.logging

Here I would lean heavily into Kotlin's named arguments and lambda syntax.

Go's slog is already structured and well designed. The DSL should make structured logging pleasant without introducing another logging framework.

Proposed API

kotlin

import gokotlin.logging.*

fun main() {
val log = logger("app")

    log.info("Application started")

    log.info(
        "User logged in",
        "userId" to 123,
        "username" to "alice"
    )

    log.error(
        "Request failed",
        "status" to 500,
        "path" to "/users"
    )
}

Structured context

I'd particularly like this syntax:

kotlin

val log = logger("server") {
level = LogLevel.Debug

    attributes {
        "service" to "api"
        "version" to "1.0"
        "environment" to "production"
    }
}

And:

kotlin

val requestLog = log.with(
"requestId" to requestId,
"userId" to userId
)

requestLog.info("Request completed")

Scoped logging

kotlin

log.group("database") {
info("Connection established")

    warn(
        "Slow query",
        "durationMs" to 250
    )
}

Handler configuration

kotlin

val log = logger {
json {
level = LogLevel.Info
output = SystemOutput.Stdout
}
}

Or:

kotlin

val log = logger {
text {
level = LogLevel.Debug
}
}

These would compile to standard Go slog.New, slog.NewJSONHandler, slog.NewTextHandler, slog.With, and slog.Group.

Important: Don't create your own logging levels, logger implementation, or backend. The DSL should be a thin layer over log/slog.

I'd also preserve the ability to supply custom slog.Handler implementations.

5. os/exec — gokotlin.process

This is probably the DSL where Kotlin syntax can make Go significantly nicer.

The objective is to make command execution readable, but not conceal the fact that a real operating-system process is being launched.

Basic API

kotlin

import gokotlin.process.*

fun main() {
val result = command("git", "status")
.run()

    println(result.stdout)
}

Configuration DSL

kotlin

val result = command("go", "build") {
workingDirectory = "./backend"

    environment {
        "GOOS" to "linux"
        "GOARCH" to "amd64"
    }

    timeout = 30.seconds
}.run()

Output handling

kotlin

command("go", "test", "./...")
.onStdout { line ->
println("OUT: $line")
}
.onStderr { line ->
println("ERR: $line")
}
.run()

Pipelines

I'd consider supporting this eventually:

kotlin

pipeline {
command("git", "log", "--oneline")
command("grep", "feature")
}

But I wouldn't make it part of the initial API. Process pipelines have platform-specific and lifecycle complexities.

Expected generated Go

go

cmd := exec.Command("go", "build")

cmd.Dir = "./backend"

cmd.Env = append(
os.Environ(),
"GOOS=linux",
"GOARCH=amd64",
)

output, err := cmd.CombinedOutput()
if err != nil {
panic(err)
}

Separate execution modes

I'd explicitly distinguish these:

kotlin

// Capture stdout and stderr.
val result = command("git", "status").run()

// Capture stdout only.
val output = command("git", "status").output()

// Inherit terminal streams.
command("go", "test", "./...").inheritIO().run()

// Start a long-running process.
val process = command("server").start()

process.wait()

And expose the underlying exec.Cmd for advanced use.

One important safety/design detail: never implicitly execute command strings through a shell. command("git", "status") should use exec.Command with separate arguments. Shell execution should be a separate, explicit opt-in.

6. testing + net/http/httptest — gokotlin.testing and gokotlin.http.testing

This is the most interesting one because Go's testing package has a different execution model from Kotlin/JUnit.

I would not try to reproduce JUnit. Instead, make Go testing feel natural in Kotlin while retaining go test semantics.

6.1 Basic testing DSL

I'd start with a small API:

kotlin

import gokotlin.testing.*

fun add(a: Int, b: Int) = a + b

test("addition works") {
expect(add(2, 3)).toBe(5)
}

Generated Go:

go

func TestAdditionWorks(t *testing.T) {
if actual := Add(2, 3); actual != 5 {
t.Errorf("expected %v, got %v", 5, actual)
}
}

Assertions

I'd provide:

kotlin

test("user creation") {
val user = createUser("Alice")

    expect(user.name).toBe("Alice")
    expect(user.age).toBeGreaterThan(0)
    expect(user.email).notToBeNull()
}

Useful assertion functions:

kotlin

expect(value).toBe(expected)
expect(value).notToBe(expected)

expect(value).toBeNull()
expect(value).notToBeNull()

expect(value).toBeTrue()
expect(value).toBeFalse()

expect(value).toBeGreaterThan(10)
expect(value).toBeLessThan(100)

expect(list).toContain(item)
expect(list).toHaveSize(3)

expect {
dangerousOperation()
}.toThrow<IllegalArgumentException>()

I would make toBe use the project's equality semantics, with special support for deep equality when testing Go structures and collections.

6.2 Table-driven tests

This is where I'd make the DSL particularly Go-friendly.

kotlin

test("addition") {
cases(
case(1, 2, 3),
case(2, 3, 5),
case(-1, 1, 0),
case(0, 0, 0)
) { a, b, expected ->
expect(add(a, b)).toBe(expected)
}
}

Expected generated Go:

go

func TestAddition(t *testing.T) {
tests := []struct {
a, b, expected int
}{
{1, 2, 3},
{2, 3, 5},
{-1, 1, 0},
{0, 0, 0},
}

    for _, tt := range tests {
        t.Run(
            fmt.Sprintf("%d+%d", tt.a, tt.b),
            func(t *testing.T) {
                if got := Add(tt.a, tt.b); got != tt.expected {
                    t.Errorf("got %d, want %d", got, tt.expected)
                }
            },
        )
    }
}

The generated test names can be customizable.

6.3 Setup and cleanup

Go already has t.Cleanup(). I'd make it accessible through a scoped API:

kotlin

test("database operations") {
val db = openTestDatabase()

    cleanup {
        db.close()
    }

    // Test body
}

Or:

kotlin

test("temporary file") {
val temp = temporaryDirectory()

    temp.writeText("hello.txt", "Hello")

    expect(temp.readText("hello.txt")).toBe("Hello")
}

These should compile to ordinary Go testing and filesystem operations.

6.4 Subtests

kotlin

test("user service") {
test("creates users") {
// ...
}

    test("deletes users") {
        // ...
    }

    test("updates users") {
        // ...
    }
}

This should map to t.Run, not create an independent test runner.

I'd also expose:

kotlin

parallel()
skip("not implemented yet")

with parallel() mapping to t.Parallel() and skip() to t.Skip().

6.5 HTTP testing DSL

This should build directly on your existing gokotlin.http DSL.

I would put it in:

kotlin

import gokotlin.http.*
import gokotlin.http.testing.*

The ideal experience:

kotlin

test("GET /hello returns greeting") {
val app = newServeMux {
get("/hello/{name}") { w, r ->
w.text("Hello ${r.pathValue("name")}")
}
}

    val response = app.request {
        get("/hello/Alice")
    }

    expect(response.status).toBe(200)
    expect(response.body).toBe("Hello Alice")
}

This is the kind of code that makes gokotlin attractive.

Request builder

I'd support:

kotlin

val response = app.request {
post("/users")

    header("Content-Type", "application/json")

    json(
        mapOf(
            "name" to "Alice",
            "age" to 25
        )
    )
}

And:

kotlin

val response = app.request {
get("/users?page=2")

    header("Authorization", "Bearer token")
}

Response assertions

kotlin

expect(response) {
status(201)

    header("Content-Type") {
        contains("application/json")
    }

    body {
        contains("Alice")
    }

    json<User> {
        field("name").toBe("Alice")
        field("age").toBe(25)
    }
}

Expected generated Go

The important part is that the abstraction should use the existing standard library:

go

req := httptest.NewRequest(
http.MethodGet,
"/hello/Alice",
nil,
)

rec := httptest.NewRecorder()

app.ServeHTTP(rec, req)

if rec.Code != http.StatusOK {
t.Errorf("expected 200, got %d", rec.Code)
}

if got := rec.Body.String(); got != "Hello Alice" {
t.Errorf("unexpected body: %s", got)
}

Testing middleware

I'd also support middleware testing naturally:

kotlin

test("authentication middleware") {
val app = newServeMux {
use(authMiddleware)

        get("/private") { w, _ ->
            w.text("secret")
        }
    }

    val unauthorized = app.request {
        get("/private")
    }

    expect(unauthorized.status).toBe(401)

    val authorized = app.request {
        get("/private")
        header("Authorization", "Bearer valid-token")
    }

    expect(authorized.status).toBe(200)
}

Testing HTTP clients

Another useful extension:

kotlin

test("API client") {
val server = testServer {
get("/users") { w, _ ->
w.json(listOf(User("Alice")))
}
}

    val client = apiClient {
        baseUrl = server.url
    }

    val users = client.get<List<User>>("/users")

    expect(users).toHaveSize(1)
}

This would wrap httptest.NewServer and httptest.NewTLSServer.

I'd keep the server lifecycle explicit: a testServer should register cleanup through t.Cleanup().

7. A unified design across all DSLs

I would make the packages feel consistent.

Here's the proposed package structure:

Package | Responsibility
gokotlin.http | HTTP servers, routes, handlers
gokotlin.sql | Database queries and transactions
gokotlin.json | JSON encoding/decoding
gokotlin.fs | Filesystem operations
gokotlin.logging | Structured logging
gokotlin.process | Operating system processes
gokotlin.testing | Tests and assertions
gokotlin.http.testing | HTTP test clients and servers

Common design conventions

I'd establish a few rules that every DSL follows.

1. Use Kotlin extension functions

Prefer:

kotlin

val json = user.toJson()

Over:

kotlin

Json.encode(user)

But retain the latter for APIs requiring explicit configuration.

2. Use receiver lambdas for configuration

Prefer:

kotlin

command("go", "build") {
workingDirectory = "./backend"
timeout = 30.seconds
}

Over:

kotlin

command(
"go",
"build",
workingDirectory = "./backend",
timeout = 30.seconds
)

This is where the Kotlin dialect really shines.

3. Keep Go types visible

Don't hide standard-library types.

For example:

kotlin

fun query(db: DB): Rows

should still return the actual Go *sql.Rows (or its corresponding Kotlin binding), not a new custom result abstraction.

The same applies to:

- *http.Request
- http.ResponseWriter
- *exec.Cmd
- fs.FS
- *slog.Logger
- *testing.T

4. Prefer inline DSLs

Your HTTP DSL already establishes this approach.

For example:

kotlin

transaction {
// ...
}

Should generate ordinary Go transaction code, not instantiate a Kotlin DSL runtime.

5. Errors should remain predictable

This is particularly important in gokotlin because Go errors become exceptions.

I'd establish a consistent policy:

- Convenience functions throw on Go errors.
- Functions with explicit error handling can expose Go's (value, error) tuple.
- Nullable results represent legitimate absence, not operational failure.
- Never silently swallow errors.

For example:

kotlin

val user = db.queryOneOrNull("SELECT ...")

A missing row is null. A database connection failure is an exception.

8. What I'd implement first

Not all DSLs have the same value or implementation complexity.

My suggested priorities:

1. gokotlin.json

Start here

Very high value, relatively simple implementation. Extensions, configuration and struct tags.2. gokotlin.testing

High priority

Makes the developer experience significantly better. Assertions, table-driven tests and cleanup.3. gokotlin.http.testing

High priority

A natural extension of the existing HTTP DSL. Very compelling for real applications.4. gokotlin.fs

Medium priority

Small, useful and broadly applicable.5. gokotlin.logging

Medium priority

Mostly convenient configuration and structured logging.6. gokotlin.sql

Medium priority

High value, but query mapping, transactions and row lifecycle need careful design.7. gokotlin.process

Later

Useful, but the basic Go API is already reasonably concise. Focus on lifecycle and configuration.

9. One architectural suggestion: separate DSLs from language features

I would distinguish three things in the project.

A. Language features

Things that belong to the Kotlin dialect itself:

- Extension functions.
- Receiver lambdas.
- Named arguments.
- Null safety.
- Data classes.
- Exceptions.
- Scope functions.

B. Go interop

Things that should work for any imported Go package:

- Go errors to exceptions.
- Go multiple return values to tuples.
- Go struct tags.
- Go interfaces.
- Go generics.

C. Standard-library DSLs

Compiler-shipped, opt-in extensions:

kotlin

import gokotlin.http.*
import gokotlin.json.*
import gokotlin.testing.*

This distinction matters because someone might want to import go.database.sql.* and use the standard API without importing your SQL DSL.

The DSL should always be optional.

10. My favorite example: putting everything together

This is what I think a small gokotlin backend should eventually look like:

kotlin


package example

import gokotlin.http.*
import gokotlin.json.*
import gokotlin.sql.*
import gokotlin.logging.*

import go.database.sql.DB

data class User(
val id: Long,
val name: String
)

fun routes(db: DB): ServeMux {
val log = logger("users")

    return newServeMux {

        get("/users") { w, _ ->
            val users = db.query(
                "SELECT id, name FROM users"
            ) { row ->
                User(
                    row.long("id"),
                    row.string("name")
                )
            }

            w.json(users)
        }

        post("/users") { w, r ->
            try {
                val user = r.json(User())

                db.exec(
                    "INSERT INTO users (id, name) VALUES (?, ?)",
                    user.id,
                    user.name
                )

                log.info(
                    "User created",
                    "userId" to user.id
                )

                w.json(user, 201)

            } catch (e: GoError) {
                log.error(
                    "Failed to create user",
                    "error" to e.message
                )

                w.json(
                    mapOf("error" to e.message),
                    400
                )
            }
        }
    }
}


And its tests:

kotlin


package example

import gokotlin.testing.*
import gokotlin.http.testing.*

test("GET /users returns users") {
val db = testDatabase()

    db.exec("""
        CREATE TABLE users (
            id INTEGER PRIMARY KEY,
            name TEXT
        )
    """)

    db.exec(
        "INSERT INTO users VALUES (?, ?)",
        1, "Alice"
    )

    val app = routes(db)

    val response = app.request {
        get("/users")
    }

    expect(response.status).toBe(200)

    expect(response.json<List<User>>())
        .toHaveSize(1)

    expect(response.json<List<User>>()[0].name)
        .toBe("Alice")
}


This is the experience I'd aim for: Kotlin's expressiveness, Go's standard library, Go's runtime, and no competing framework.

Final recommendation

There is one principle I'd be particularly strict about:

Don't make gokotlin look like Kotlin/JVM with Go underneath. Make it look like the best possible Kotlin syntax for writing Go.

That means resisting the temptation to create:

- A replacement JDBC.
- A replacement Jackson.
- A replacement filesystem API.
- A replacement logging framework.
- A replacement process abstraction.
- A replacement JUnit.

Instead, create small, composable DSLs that compile into readable, idiomatic Go.

The existing HTTP DSL is a very good template for this. I'd even use its documentation format for every new DSL: overview, Kotlin example, generated Go, API reference, behavior and differences from ordinary Kotlin.

That gives gokotlin a recognizable design language without making the standard library feel like a foreign ecosystem.

gokotlin

+1