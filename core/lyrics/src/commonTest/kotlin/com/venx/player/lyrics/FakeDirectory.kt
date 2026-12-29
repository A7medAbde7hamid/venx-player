package com.venx.player.lyrics

/** A folder held in memory, so the parser and the checks are tested without a filesystem. */
internal class FakeDirectory(private val files: Map<String, String>) : SidecarDirectory {

    val reads: MutableList<String> = mutableListOf()

    override fun entries(): List<String> = files.keys.toList()

    override fun readText(entryName: String): String? {
        reads.add(entryName)
        return files[entryName]
    }
}

/** A folder whose listing throws, the way a revoked or unmounted folder does. */
internal class BrokenDirectory : SidecarDirectory {
    override fun entries(): List<String> = throw IllegalStateException("folder unavailable")
    override fun readText(entryName: String): String? = throw IllegalStateException("folder unavailable")
}
