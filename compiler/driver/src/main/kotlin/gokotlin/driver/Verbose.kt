package gokotlin.driver

/**
 * `GOKT_VERBOSE=1` (P-87, P-88): the diagnostic lines of the toolchain that a normal build keeps quiet, such as one `gokt: bind cache hit|miss <package>` line per
 * Go package. Errors and the summary lines are printed without it.
 */
fun verboseEnabled(env: Map<String, String>): Boolean = env["GOKT_VERBOSE"] == "1"
