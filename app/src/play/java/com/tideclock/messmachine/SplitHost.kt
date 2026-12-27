package com.tideclock.messmachine

import android.content.Context
import com.tideclock.messmachine.platform.Splitter

/** MM-ST2: the Google Play build has no part splitter yet, so its download does not grow (src/split has the real one). */
object SplitHost {
    @Suppress("UNUSED_PARAMETER")
    fun make(app: Context): Splitter? = null
}
