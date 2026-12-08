package com.tideclock.messmachine

/*
 * Night run, Dec 7, stage 1: small shared helpers that sit outside AppState, so other stages' edits to AppState.kt
 * do not collide with these.
 */

/** The button looks kept on Dec 7: Panel and Classic. Anything else (the old Pro dark and Pro light) is Panel. */
fun keptLook(v: String?): String = if (v == "classic") "classic" else "panel"
