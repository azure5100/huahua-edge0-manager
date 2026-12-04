package com.dsh.edge0mgr

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** 模型目录的校验结果。 */
data class ModelCheck(
    val valid: Boolean,
    val missing: List<String>,
    val warnings: List<String>
)

/** 模型列表里的一项。 */
data class ModelEntry(
    val dir: File,
    val name: String,
    val bytes: Long,
    val check: ModelCheck,
    val current: Boolean
) {
    val sizeText: String get() = fmtSize(bytes)
}

/**
 * 模型目录管理：默认目录 + 导入目录（files/models/<name>）。
 * Edge0 只认自家格式：model.json(architecture=edge0_35b) + base.gguf + tokenizer.json 等。
 */
object ModelStore {
    private const val DEFAULT_DIR = "/data/local/tmp/edge0-example-transfer/35b"
    private const val PREFS = "edge0_prefs"
    private const val K_MODEL_DIR = "model_dir"
    private const val ARCH = "edge0_35b"
    private const val MIN_BASE_BYTES = 1L * 1024 * 1024 * 1024L

    private val REQUIRED = listOf("tokenizer.json", "assets.tsv", "chat_template.jinja")
    private val OPTIONAL = listOf("prerouter.gguf", "lora.gguf", "generation_config.json")

    fun defaultDir(): File = File(DEFAULT_DIR)

    fun modelsRoot(ctx: Context): File = File(ctx.filesDir, "models").apply { if (!exists()) mkdirs() }

    /** 当前生效的模型目录；配置失效时回退默认。 */
    fun currentDir(ctx: Context): File {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_MODEL_DIR, null)
        val f = if (p.isNullOrBlank()) defaultDir() else File(p)
        return if (f.isDirectory) f else defaultDir()
    }

    fun setCurrent(ctx: Context, dir: File) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(K_MODEL_DIR, dir.absolutePath).apply()
    }

    suspend fun list(ctx: Context): List<ModelEntry> = withContext(Dispatchers.IO) {
        val cur = currentDir(ctx).absolutePath
        val dirs = mutableListOf<File>()
        modelsRoot(ctx).listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.let { dirs += it }
        defaultDir().takeIf { it.isDirectory }?.let { dirs += it }
        dirs.distinctBy { it.absolutePath }
            .map { d -> ModelEntry(d, d.name, dirSize(d), validate(d), d.absolutePath == cur) }
            .sortedWith(compareByDescending<ModelEntry> { it.current }.thenBy { it.name })
    }

    fun validate(dir: File): ModelCheck {
        if (!dir.isDirectory) return ModelCheck(false, listOf("目录不存在"), emptyList())
        val missing = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val mj = File(dir, "model.json")
        if (!mj.isFile) {
            missing += "model.json"
        } else {
            runCatching {
                val arch = JSONObject(mj.readText()).optString("architecture")
                if (arch != ARCH) missing += "model.json（architecture=$arch，应为 $ARCH）"
            }.onFailure { missing += "model.json（无法解析）" }
        }

        val base = File(dir, "base.gguf")
        if (!base.isFile) missing += "base.gguf"
        else if (base.length() < MIN_BASE_BYTES) missing += "base.gguf（仅 " + fmtSize(base.length()) + "，应大于 1GB）"

        REQUIRED.forEach { if (!File(dir, it).isFile) missing += it }
        OPTIONAL.forEach { if (!File(dir, it).isFile) warnings += "缺少 " + it }

        return ModelCheck(missing.isEmpty(), missing, warnings)
    }

    fun dirSize(dir: File): Long {
        if (!dir.isDirectory) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { f -> sum += if (f.isFile) f.length() else dirSize(f) }
        return sum
    }

    /**
     * 从 SAF 目录树导入：复制到 .importing-<ts>，校验通过后原子改名为模型目录。
     * 失败或取消时清掉临时目录。
     */
    suspend fun importTree(
        ctx: Context,
        tree: DocumentFile,
        onProgress: (done: Long, total: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val root = modelsRoot(ctx)
        val name = tree.name?.takeIf { it.isNotBlank() } ?: "model"
        val target = File(root, name)
        if (target.exists()) return@withContext Result.failure(Exception("同名模型已存在：" + name))

        val tmp = File(root, ".importing-" + System.currentTimeMillis())
        if (!tmp.mkdirs()) return@withContext Result.failure(Exception("无法创建临时目录"))

        try {
            val files = tree.listFiles().filter { it.isFile }
            if (files.isEmpty()) throw IllegalStateException("所选目录里没有文件")
            val total = files.sumOf { if (it.length() > 0) it.length() else 0L }
            var done = 0L
            var lastReport = 0L

            for (f in files) {
                val fname = f.name ?: continue
                val out = File(tmp, fname)
                val ins = ctx.contentResolver.openInputStream(f.uri)
                    ?: throw IllegalStateException("无法读取：" + fname)
                ins.use { input ->
                    out.outputStream().use { os ->
                        val buf = ByteArray(1 shl 20)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            os.write(buf, 0, n)
                            done += n
                            if (done - lastReport >= 8L * 1024 * 1024) {
                                lastReport = done
                                onProgress(done, total)
                            }
                        }
                    }
                }
            }
            onProgress(done, if (total > 0) total else done)

            val check = validate(tmp)
            if (!check.valid) {
                tmp.deleteRecursively()
                return@withContext Result.failure(
                    Exception("校验未通过：" + check.missing.joinToString("、"))
                )
            }
            if (!tmp.renameTo(target)) {
                tmp.deleteRecursively()
                return@withContext Result.failure(Exception("重命名失败（目标已存在？）"))
            }
            Result.success(target)
        } catch (e: Exception) {
            tmp.deleteRecursively()
            Result.failure(e)
        }
    }

    /** 删除模型（不允许删当前正在用的）。 */
    fun delete(ctx: Context, dir: File): Result<Unit> {
        if (dir.absolutePath == currentDir(ctx).absolutePath) {
            return Result.failure(Exception("正在使用的模型不能删除，请先切换"))
        }
        val ok = runCatching { dir.deleteRecursively() }.getOrDefault(false)
        return if (ok) Result.success(Unit) else Result.failure(Exception("删除失败"))
    }

    /** 清理上次中断留下的临时目录。 */
    fun cleanTemp(ctx: Context) {
        modelsRoot(ctx).listFiles()
            ?.filter { it.isDirectory && it.name.startsWith(".importing-") }
            ?.forEach { it.deleteRecursively() }
    }
}
