package com.ljyh.mei.source.script

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Ships the Bilibili source inside the APK so a fresh install can search and play Bilibili audio
 * without importing a package first. Kept apart from [BundledSourceProvisioner], which carries
 * NetEase's credential migration and integrity pins.
 */
internal object BundledBilibiliSource {
    const val ID = "org.doubao.bilibili.source"
    private const val ASSET = "music-sources/bilibili.meisource"
    private const val MARKER = ".bilibili-bundled-v1"
    private val packageFiles = setOf("manifest.json", "index.js")

    /** Install the packaged build, and take a newer package on upgrade while keeping user state. */
    fun ensure(context: Context, root: File) {
        val destination = File(root, ID)
        if (File(root, MARKER).isFile) return
        root.mkdirs()
        val bytes = context.assets.open(ASSET).use { it.readBytes() }
        val temporary = File(root, ".bundle-bilibili-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val names = mutableSetOf<String>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    check(!entry.isDirectory && entry.name in packageFiles && names.add(entry.name))
                    val content = zip.readBytes()
                    check(content.size <= 1_048_576)
                    File(temporary, entry.name).writeBytes(content)
                }
            }
            check(names == packageFiles)
            val manifest = PluginManifest.parse(File(temporary, "manifest.json").readText())
            check(manifest.id == ID)
            val installed = File(destination, "manifest.json").takeIf(File::isFile)
                ?.let { runCatching { PluginManifest.parse(it.readText()) }.getOrNull() }
            if (installed != null && !isNewer(manifest.version, installed.version)) return
            val state = File(destination, "state.json").takeIf(File::isFile)?.readText()
                ?: """{"enabled":true,"revision":0}"""
            File(temporary, "state.json").writeText(state)
            File(destination, "artwork").takeIf(File::isDirectory)?.let {
                check(it.copyRecursively(File(temporary, "artwork"), overwrite = true))
            }
            if (!destination.exists()) {
                check(temporary.renameTo(destination))
                return
            }
            val backup = File(root, ".bundle-bilibili-old-${UUID.randomUUID()}")
            check(destination.renameTo(backup))
            try {
                check(temporary.renameTo(destination))
            } catch (error: Exception) {
                destination.deleteRecursively()
                check(backup.renameTo(destination))
                throw error
            }
            backup.deleteRecursively()
        } finally {
            temporary.deleteRecursively()
        }
    }

    private fun isNewer(candidate: String, installed: String): Boolean {
        val next = candidate.split('.')
        val current = installed.split('.')
        for (index in 0 until maxOf(next.size, current.size)) {
            val left = next.getOrNull(index)?.toIntOrNull() ?: 0
            val right = current.getOrNull(index)?.toIntOrNull() ?: 0
            if (left != right) return left > right
        }
        return false
    }

    /** An explicit removal stays removed across upgrades. */
    fun removed(root: File) = File(root, MARKER).writeText("removed")
}
