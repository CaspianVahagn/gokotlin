import go.regexp.mustCompile

// The order of release versions, and the version to propose for the next release.

// X.Y.Z[-pre]; a leading `v` is accepted and removed.
const val VERSION_PATTERN = "v?[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}(-[0-9A-Za-z]+(\\.[0-9A-Za-z]+)*)?"

// The highest released version, without `v`; "" when there is none. Old releases are tagged `v0.12.0-alpha`, newer ones `0.22.8-alpha`
// (ADR-0037), and the tags of the Go modules (`rt/v...`) do not match.
fun latestRelease(tags: List<String>): String {
    val version = mustCompile("^$VERSION_PATTERN$")
    var latest = ""
    for (tag in tags) {
        if (!version.matchString(tag)) continue
        val found = tag.removePrefix("v")
        if (latest == "" || compareVersions(found, latest) > 0) latest = found
    }
    return latest
}

// The newest section of the changelog when it is not released yet, else the next patch version with the suffix of the latest release.
fun nextRelease(latest: String, changelog: String): String {
    val prepared = newestSection(changelog)
    if (prepared != "" && (latest == "" || compareVersions(prepared, latest) > 0)) return prepared
    if (latest == "") return ""
    val (major, minor, patch) = numbers(latest)
    val pre = preRelease(latest)
    return "$major.$minor.${patch + 1}" + (if (pre == "") "" else "-$pre")
}

// What is wrong with the version of a run, null when nothing is.
fun versionProblem(given: String, latest: String): String? {
    val version = given.removePrefix("v")
    if (latest == "" || compareVersions(version, latest) > 0) return null
    return if (version == latest) "$version is released already" else "$version is not higher than the latest release $latest"
}

// The version of the first `## vX.Y.Z` heading.
private fun newestSection(changelog: String): String {
    val version = mustCompile("^$VERSION_PATTERN$")
    for (line in changelog.lines()) {
        if (!line.startsWith("## ")) continue
        val name = line.removePrefix("## ").substringBefore(" ")
        if (version.matchString(name)) return name.removePrefix("v")
    }
    return ""
}

// Semantic versioning: the numbers first, then a pre-release before its release, then the parts of the pre-release.
fun compareVersions(a: String, b: String): Int {
    val x = numbers(a).toList()
    val y = numbers(b).toList()
    for (i in 0 until 3) if (x[i] != y[i]) return x[i].compareTo(y[i])
    val p = preRelease(a)
    val q = preRelease(b)
    if (p == q) return 0
    if (p == "") return 1
    if (q == "") return -1
    val left = p.split(".")
    val right = q.split(".")
    for (i in 0 until minOf(left.size, right.size)) {
        val m = left[i].toIntOrNull()
        val n = right[i].toIntOrNull()
        val order = when {
            m != null && n != null -> m.compareTo(n)
            m != null -> -1
            n != null -> 1
            else -> left[i].compareTo(right[i])
        }
        if (order != 0) return order
    }
    return left.size.compareTo(right.size)
}

private fun numbers(version: String): Triple<Int, Int, Int> {
    val part = version.substringBefore("-").split(".")
    return Triple(part[0].toInt(), part[1].toInt(), part[2].toInt())
}

private fun preRelease(version: String): String = version.substringAfter("-", "")
