package com.tideclock.messmachine

/**
 * MM-P167: the line under a note when any pad sounded twice almost at once since the app opened (engine DoubleGuard):
 * how often, and the last few with their pad, which came first, how far apart, the step and loop, and Rec. Empty when
 * nothing doubled, so ordinary notes stay as they were.
 */
fun AppState.doubleHitLine(): String {
    val t = engine.dbl.text { pad ->
        val k = project.kit.getOrNull(pad).orEmpty()
        "pad ${pad + 1}" + (if (k.isNotEmpty()) " (" + lib.titleOf(k) + ")" else "")
    }
    return if (t.isEmpty()) "" else "**Twice at once (since the app opened):** $t\n"
}
