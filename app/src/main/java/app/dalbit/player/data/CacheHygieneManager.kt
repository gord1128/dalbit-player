package app.dalbit.player.data

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class CacheHygieneManager(
    private val cacheDir: File,
    private val maxSizeBytes: Long = 100L * 1024L * 1024L // 100MB LRU
) {
    private val isEvicting = AtomicBoolean(false)

    fun enforceLimit(activeFiles: Set<File> = emptySet()): Long {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return 0L
        if (!isEvicting.compareAndSet(false, true)) return 0L

        try {
            val allFiles = cacheDir.walkTopDown()
                .filter { it.isFile }
                .toList()

            var totalSize = allFiles.sumOf { it.length() }
            if (totalSize <= maxSizeBytes) {
                return 0L
            }

            // Exclude active files from deletion (e.g. actively playing subtitles)
            val candidates = allFiles
                .filterNot { file -> activeFiles.any { active -> active.canonicalPath == file.canonicalPath } }
                .sortedBy { it.lastModified() } // oldest first (LRU)

            var bytesFreed = 0L
            for (file in candidates) {
                val length = file.length()
                if (file.delete()) {
                    bytesFreed += length
                    totalSize -= length
                    if (totalSize <= maxSizeBytes) {
                        break
                    }
                }
            }
            return bytesFreed
        } finally {
            isEvicting.set(false)
        }
    }

    fun clearAll(activeFiles: Set<File> = emptySet()): Long {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return 0L
        var bytesFreed = 0L
        cacheDir.walkTopDown()
            .filter { it.isFile }
            .filterNot { file -> activeFiles.any { active -> active.canonicalPath == file.canonicalPath } }
            .forEach { file ->
                val length = file.length()
                if (file.delete()) {
                    bytesFreed += length
                }
            }
        return bytesFreed
    }
}
