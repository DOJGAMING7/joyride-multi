package inc.`fun`.joyride.agent

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import java.io.File
import java.io.IOException

/** Models that run inside the app. Files stay in the app's own folder and go away with it. */
internal class OnPhoneModels(private val context: Context) {
    /** Sizes and revisions match the list in Google's own AI Edge Gallery app. */
    class Choice(val id: String, val repository: String, val revision: String, val bytes: Long, val memoryGb: Int) {
        val url get() = "https://huggingface.co/$repository/resolve/$revision/$id.litertlm?download=true"
    }

    sealed class State {
        object Missing : State()
        class Loading(val percent: Int, val waiting: Boolean) : State()
        object Ready : State()
        class Failed(val message: String) : State()
    }

    private val store = context.getSharedPreferences("on_phone", Context.MODE_PRIVATE)
    private val downloads get() = context.getSystemService(DownloadManager::class.java)!!
    private val folder get() = context.getExternalFilesDir("models")

    /** Google's engine is only built for recent 64-bit phones. */
    val supported get() = Build.VERSION.SDK_INT >= 31 && "arm64-v8a" in Build.SUPPORTED_ABIS

    fun file(id: String) = File(checkNotNull(folder) { "No storage" }, "$id.litertlm")

    fun ready(id: String) = folder != null && store.getBoolean("done.$id", false) && file(id).length() > 0

    fun state(id: String): State {
        if (ready(id)) return State.Ready
        val ticket = store.getLong("ticket.$id", -1)
        if (ticket < 0) return State.Missing
        downloads.query(DownloadManager.Query().setFilterById(ticket))?.use { row ->
            if (!row.moveToFirst()) return forget(id)
            fun number(name: String) = row.getLong(row.getColumnIndexOrThrow(name))
            val total = choices.firstOrNull { it.id == id }?.bytes ?: 1
            return when (number(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    // A captive portal or an error page is also a "successful" download.
                    if (file(id).length() != total) {
                        remove(id)
                        State.Failed("The download was incomplete. Try again.")
                    } else {
                        store.edit().putBoolean("done.$id", true).remove("ticket.$id").apply()
                        State.Ready
                    }
                }
                DownloadManager.STATUS_FAILED -> {
                    val reason = number(DownloadManager.COLUMN_REASON)
                    remove(id)
                    State.Failed(if (reason.toInt() == DownloadManager.ERROR_INSUFFICIENT_SPACE) "There isn't enough free storage."
                        else "The download failed ($reason). Try again.")
                }
                else -> State.Loading((number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / total).toInt().coerceIn(0, 99),
                    number(DownloadManager.COLUMN_STATUS).toInt() == DownloadManager.STATUS_PAUSED)
            }
        }
        return forget(id)
    }

    private fun forget(id: String): State {
        store.edit().remove("ticket.$id").apply()
        return State.Missing
    }

    /** Android's own downloader survives the app being closed and resumes after a lost connection. */
    fun download(choice: Choice, anyNetwork: Boolean) {
        remove(choice.id)
        val free = StatFs(checkNotNull(folder) { "No storage" }.path).availableBytes
        if (free < choice.bytes + SPARE) throw IOException("Free up storage first. This model needs ${gb(choice.bytes + SPARE)} GB.")
        val request = DownloadManager.Request(Uri.parse(choice.url)).setTitle(choice.id)
            .setAllowedOverMetered(anyNetwork).setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, "models", choice.id + ".litertlm")
        store.edit().putLong("ticket.${choice.id}", downloads.enqueue(request)).apply()
    }

    fun remove(id: String) {
        val ticket = store.getLong("ticket.$id", -1)
        if (ticket >= 0) downloads.remove(ticket)
        store.edit().remove("ticket.$id").remove("done.$id").apply()
        if (folder != null) file(id).delete()
    }

    /** Copy a model the user already has. Blocking. */
    fun import(source: Uri) {
        remove(OWN)
        val target = file(OWN)
        val free = StatFs(target.parentFile!!.path).availableBytes
        val size = context.contentResolver.openAssetFileDescriptor(source, "r")?.use { it.length } ?: -1
        if (size > 0 && free < size + SPARE) throw IOException("Free up storage first. This model needs ${gb(size + SPARE)} GB.")
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw IOException("That file can't be opened.")
            val header = ByteArray(8)
            input.use {
                var read = 0
                while (read < 8) { val n = it.read(header, read, 8 - read); if (n < 0) break; read += n }
                if (!isModel(header)) throw IOException("Choose a file that ends in .litertlm.")
                target.outputStream().use { out ->
                    out.write(header)
                    it.copyTo(out, 1 shl 20)
                }
            }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        store.edit().putBoolean("done.$OWN", true).apply()
    }

    /** A guess from the phone's total memory. Too little usually means Android closes the app. */
    fun enoughMemory(choice: Choice): Boolean {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)!!.getMemoryInfo(info)
        // Android reports less than the number on the box.
        return info.totalMem >= (choice.memoryGb - 1.2) * 1_000_000_000
    }

    companion object {
        const val OWN = "my-model"
        private const val SPARE = 500_000_000L
        val choices = listOf(
            Choice("gemma-4-E2B-it", "litert-community/gemma-4-E2B-it-litert-lm",
                "6e5c4f1e395deb959c494953478fa5cec4b8008f", 2_588_147_712, 8),
            Choice("gemma-4-E4B-it", "litert-community/gemma-4-E4B-it-litert-lm",
                "28299f30ee4d43294517a4ac93abd6163412f07f", 3_659_530_240, 12),
        )
        fun gb(bytes: Long) = (bytes + 50_000_000) / 100_000_000 / 10.0
        internal fun isModel(header: ByteArray) = String(header, Charsets.US_ASCII).startsWith("LITERTLM")
    }
}
