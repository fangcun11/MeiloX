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

    /** Install once, then leave the directory alone: updates arrive through the normal import path. */
    fun ensure(context: Context, root: File) {
        val destination = File(root, ID)
        if (destination.exists() || File(root, MARKER).isFile) return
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
            check(PluginManifest.parse(File(temporary, "manifest.json").readText()).id == ID)
            File(temporary, "state.json").writeText("""{"enabled":true,"revision":0}""")
            if (destination.exists() || !temporary.renameTo(destination)) return
        } finally {
            temporary.deleteRecursively()
        }
    }

    /** An explicit removal stays removed across upgrades. */
    fun removed(root: File) = File(root, MARKER).writeText("removed")
}
