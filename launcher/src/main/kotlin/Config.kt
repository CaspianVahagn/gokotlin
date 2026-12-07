import go.path.filepath.join

/** `~/.gokt/config`: one `key=value` per line, `#` starts a comment. Today the key `jdk` (the JDK that the user chose); other keys and comments are kept as they are. */
fun configFile(home: String): String = join(home, "config")

/** The value of [key] in `<home>/config`, or null when the file or the key is missing. */
fun configValue(home: String, key: String): String? {
    val file = configFile(home)
    if (!isFile(file)) return null
    for (raw in readText(file).lines()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        val eq = line.indexOf('=')
        if (eq > 0 && line.substring(0, eq).trim() == key) return line.substring(eq + 1).trim()
    }
    return null
}

/** Sets [key] to [value] (null removes it) in `<home>/config`; the other lines stay, a new key is appended. */
fun setConfigValue(home: String, key: String, value: String?) {
    val file = configFile(home)
    val out = ArrayList<String>()
    var done = false
    if (isFile(file)) {
        for (raw in readText(file).lines()) {
            val line = raw.trim()
            val eq = line.indexOf('=')
            if (!line.startsWith("#") && eq > 0 && line.substring(0, eq).trim() == key) {
                if (value != null && !done) out.add("$key=$value")
                done = true
            } else if (raw.isNotEmpty() || out.isNotEmpty()) {
                out.add(raw)
            }
        }
    }
    if (!done && value != null) out.add("$key=$value")
    while (out.isNotEmpty() && out[out.size - 1].isEmpty()) out.removeAt(out.size - 1)
    writeText(file, if (out.isEmpty()) "" else out.joinToString("\n") + "\n")
}
