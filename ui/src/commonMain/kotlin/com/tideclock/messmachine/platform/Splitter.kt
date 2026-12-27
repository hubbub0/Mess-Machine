package com.tideclock.messmachine.platform

import com.tideclock.messmachine.engine.Split

/**
 * MM-ST2 (Dec 27): the part splitter's network on this phone. The model (about 170 MB) is not in the app: the first
 * use downloads it once. Android's sideload build has one (onnxruntime); the Google Play build, the web and the iPhone
 * have none yet, so Platform.splitter() is null there and the keys stay hidden.
 */
interface Splitter {
    /** the model file is on the phone */
    val ready: Boolean
    /** the download's size in MB, for the message before it */
    val downloadMb: Int
    /** fetch the model (worker thread); progress 0 to 1; the problem in words, or null when it is in */
    fun download(progress: (Float) -> Unit): String?
    /** open the network; close() it when done (it holds a lot of memory) */
    fun open(): Session
    interface Session : Split.Model { fun close() }
}
