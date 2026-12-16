package com.kiyan.yttascriptmaker

import android.content.Context
import androidx.annotation.Keep
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

class UserService() : IUserService.Stub() {

    @Keep
    constructor(context: Context) : this()

    private val mlbbAssetsDir = File("/storage/emulated/0/Android/data/com.mobile.legends/files/dragon2017/assets")
    private val outputDir = File("/storage/emulated/0/Download/YTTA_Scripts")

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        destroy()
    }

    private data class CodeStats(
        var count: Int = 0,
        var bytes: Long = 0L,
        var sample: String = ""
    )

    override fun scanHeroCodes(keyword: String?): String {
        if (!mlbbAssetsDir.exists()) return "[]"
        val kw = keyword?.trim()?.lowercase() ?: ""
        val idRegex = Regex("(\\d{3,6})")
        val statsMap = HashMap<String, CodeStats>()

        val subDirs = listOf("Art", "Audio", "UI")
        for (sub in subDirs) {
            val dir = File(mlbbAssetsDir, sub)
            if (!dir.exists()) continue
            dir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val name = file.name
                    val lower = name.lowercase()
                    if (kw.isEmpty() || lower.contains(kw)) {
                        val matches = idRegex.findAll(name).toList()
                        for (m in matches) {
                            val code = m.groupValues[1]
                            val st = statsMap.getOrPut(code) { CodeStats(sample = name) }
                            st.count++
                            st.bytes += file.length()
                        }
                    }
                }
            }
        }

        val sorted = statsMap.entries
            .sortedByDescending { it.value.bytes }
            .take(30)

        val arr = JSONArray()
        for ((code, st) in sorted) {
            val mb = String.format("%.1f MB", st.bytes / (1024.0 * 1024.0))
            val obj = JSONObject()
            obj.put("code", code)
            obj.put("label", "${st.count} file • $mb (${st.sample.take(22)})")
            arr.put(obj)
        }
        return arr.toString()
    }

    override fun scanAssets(srcId: String?): String {
        val id = srcId?.trim() ?: ""
        if (id.isEmpty()) return "ERR:Kode ID Sumber kosong."
        if (!mlbbAssetsDir.exists()) return "ERR:Folder assets MLBB tidak ditemukan."

        val artCount = countMatching(File(mlbbAssetsDir, "Art"), id)
        val audioCount = countMatching(File(mlbbAssetsDir, "Audio"), id)
        val uiCount = countMatching(File(mlbbAssetsDir, "UI"), id)
        val total = artCount + audioCount + uiCount

        return if (total == 0) {
            "ERR:Tidak ada file dengan kode '$id' di Art/Audio/UI."
        } else {
            "OK:Ditemukan $artCount Art, $audioCount Audio, $uiCount UI (Total $total file)."
        }
    }

    override fun createScriptZip(
        outName: String?,
        srcId: String?,
        dstId: String?,
        incArt: Boolean,
        incAudio: Boolean,
        incUi: Boolean
    ): String {
        val sId = srcId?.trim() ?: ""
        val dId = dstId?.trim() ?: ""
        if (sId.isEmpty() || dId.isEmpty()) return "ERR:Kode ID Sumber & Target wajib diisi."
        if (!mlbbAssetsDir.exists()) return "ERR:Folder assets MLBB tidak ditemukan."

        val safeName = (outName?.trim().takeIf { !it.isNullOrEmpty() } ?: "YTTA_Script")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .removeSuffix(".zip")

        if (!outputDir.exists()) outputDir.mkdirs()
        val outZip = File(outputDir, "$safeName.zip")

        val folders = mutableListOf<String>()
        if (incArt) folders.add("Art")
        if (incAudio) folders.add("Audio")
        if (incUi) folders.add("UI")

        if (folders.isEmpty()) return "ERR:Pilih minimal satu (Art / Audio / UI)."

        var count = 0
        return try {
            val buffer = ByteArray(8192)
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                for (sub in folders) {
                    val dir = File(mlbbAssetsDir, sub)
                    if (!dir.exists()) continue
                    dir.walkTopDown().forEach { file ->
                        if (file.isFile && file.name.contains(sId, ignoreCase = true)) {
                            val relPath = file.relativeTo(mlbbAssetsDir).path.replace("\\", "/")
                            val newRelPath = relPath.replace(sId, dId, ignoreCase = true)
                            zos.putNextEntry(ZipEntry(newRelPath))
                            FileInputStream(file).use { fis ->
                                var len: Int
                                while (fis.read(buffer).also { len = it } > 0) {
                                    zos.write(buffer, 0, len)
                                }
                            }
                            zos.closeEntry()
                            count++
                        }
                    }
                }
            }

            if (count == 0) {
                outZip.delete()
                "ERR:Tidak ada file yang cocok dengan ID '$sId'."
            } else {
                "OK:Berhasil! $count file dibungkus ke Download/YTTA_Scripts/$safeName.zip"
            }
        } catch (e: Exception) {
            "ERR:Gagal membuat ZIP (${e.message})"
        }
    }

    private fun countMatching(dir: File, id: String): Int {
        if (!dir.exists()) return 0
        var c = 0
        dir.walkTopDown().forEach { f ->
            if (f.isFile && f.name.contains(id, ignoreCase = true)) c++
        }
        return c
    }
}
