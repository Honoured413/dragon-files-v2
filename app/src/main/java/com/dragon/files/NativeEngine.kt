package com.dragon.files

/** Kotlin side of the Rust engine (rust/src/lib.rs). */
object NativeEngine {
    init { System.loadLibrary("dragon_core") }

    external fun copyPaths(sources: String, dest: String): Boolean
    external fun extractArchive(archive: String, dest: String): String
    external fun progress(): Long
    external fun total(): Long
    external fun cancel()
}
