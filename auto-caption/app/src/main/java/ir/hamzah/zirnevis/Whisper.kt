package ir.hamzah.zirnevis

/** whisper.cpp with the Persian large-v3-turbo model. */
object Whisper {
    init { System.loadLibrary("whisperjni") }

    external fun load(model: String, libDir: String): Long
    external fun transcribe(handle: Long, audio: FloatArray, threads: Int): ByteArray?
    external fun free(handle: Long)
}
