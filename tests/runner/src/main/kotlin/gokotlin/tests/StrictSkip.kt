package gokotlin.tests

/**
 * Strict SKIP (P-05, Q304, docs/ci.md): in CI a SKIP is a FAIL, so an empty Go module cache or a missing `dlv` cannot hide a broken pipeline.
 *
 * - `GOKT_STRICT_SKIP=1|true` turns it on, `GOKT_STRICT_SKIP=0|false` turns it off.
 * - Without that variable it is on when `CI` is set to anything but empty, `0` or `false` (the Woodpecker pipeline sets `CI`).
 *
 * Applied by the two CLI entries ([GoldenRunner] `main`, [E2eRunner] `main`) only: [GoldenRunner.runAll] and [E2eRunner.runAll] keep reporting SKIP with its reason.
 */
object StrictSkip {
    fun enabled(env: Map<String, String> = System.getenv()): Boolean {
        when (env["GOKT_STRICT_SKIP"]?.trim()?.lowercase()) {
            "1", "true" -> return true
            "0", "false" -> return false
        }
        val ci = env["CI"]?.trim()?.lowercase()
        return !ci.isNullOrEmpty() && ci != "0" && ci != "false"
    }

    /** With [strict], every SKIP becomes a FAIL of kind [FailKind.STRICT_SKIP] that keeps the reason; otherwise the results are returned unchanged. */
    fun apply(results: List<CaseResult>, strict: Boolean): List<CaseResult> =
        if (!strict) results
        else results.map { r ->
            if (r.status != Status.SKIP) r
            else CaseResult(r.name, Status.FAIL, FailKind.STRICT_SKIP, r.stage, "strict SKIP (CI): ${r.detail}")
        }
}
