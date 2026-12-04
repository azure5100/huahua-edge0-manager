package com.dsh.edge0mgr

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Edge0 后台 serve 进程管理：启动/停止/状态/参数。 */
object ServerManager {
    private const val TAG = "Edge0Mgr"
    const val EDGE0_BIN = "/data/local/tmp/edge0/edge0-infer"
    const val ASSET_DIR = "/data/local/tmp/edge0-example-transfer"
    const val MODEL_DIR = "35b"
    const val DEFAULT_PORT = 18080
    const val API_KEY_FILE = "/data/local/tmp/edge0-api-key.txt"

    @Volatile private var proc: Process? = null
    private var appContext: android.content.Context? = null

    fun init(ctx: android.content.Context) { appContext = ctx.applicationContext }

    /** edge0-infer 以 jniLibs 形式随 APK 安装到 nativeLibraryDir（该目录 App 可 exec）。 */
    private suspend fun ensureLocalBin(): File = withContext(Dispatchers.IO) {
        val ctx = appContext ?: throw IllegalStateException("ServerManager.init 未调用")
        val nativeDir = ctx.applicationInfo.nativeLibraryDir
        val local = File(nativeDir, "libedge0infer.so")
        if (!local.exists()) throw IllegalStateException("native 库缺失: " + local.absolutePath + "（请确认 APK 含 libedge0infer.so）")
        local
    }

    data class Status(
        val running: Boolean,
        val pid: Long? = null,
        val model: String? = null,
        val uptimeSec: Long = 0,
        val lastError: String? = null
    )

    /** 通过 health 检查判断服务是否在跑（HTTP 200 ok）。 */
    suspend fun checkHealth(port: Int = DEFAULT_PORT): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("http://127.0.0.1:" + port + "/health")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 1500
            conn.readTimeout = 1500
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        } catch (_: Exception) {
            false
        }
    }

    /** 查询当前进程 pid（exec edge0-infer 的进程或外部 serve）。 */
        suspend fun queryPid(): Long? = withContext(Dispatchers.IO) {
        // 注意：从 nativeLibraryDir exec 时进程名是 libedge0infer.so，不是 edge0-infer
        for (name in listOf("libedge0infer.so", "edge0-infer")) {
            try {
                val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", "pidof " + name))
                val out = p.inputStream.bufferedReader().readText().trim()
                p.waitFor()
                out.split(" ").firstOrNull()?.toLongOrNull()?.let { return@withContext it }
            } catch (_: Exception) { }
        }
        null
    }

    /** 启动 serve（App 进程内 exec；cwd=ASSET_DIR，read模型 35b）。 */
    suspend fun start(
        modelDir: File,
        port: Int,
        params: LaunchParams,
        onLog: (String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (checkHealth(port)) return@withContext Result.success(Unit)
            val bin = ensureLocalBin()
            if (!bin.exists()) return@withContext Result.failure(Exception("edge0-infer 不存在: " + EDGE0_BIN))
            val args = mutableListOf(
                bin.absolutePath, "serve", "--model", modelDir.name,
                "--device", "cpu", "--host", "0.0.0.0",
                "--port", port.toString(), "--api-key-file", API_KEY_FILE
            )
            if (params.maxTokens > 0) args += listOf("--max-tokens", params.maxTokens.toString())
            if (params.context > 0) args += listOf("--context", params.context.toString())
            if (params.thinkingOff) args += listOf("--thinking", "off")
            if (params.expertSlots > 0) args += listOf("--model-option", "expert_slots=" + params.expertSlots)
            val pb = ProcessBuilder(args)
            pb.directory(modelDir.parentFile ?: File(ASSET_DIR))
            pb.redirectErrorStream(true)
            val p = pb.start()
            proc = p
            // 后台读日志
            Thread {
                try {
                    p.inputStream.bufferedReader().forEachLine { line ->
                        Log.i(TAG, "serve: " + line)
                        onLog(line)
                    }
                } catch (_: Exception) {}
            }.start()
            // 等待健康（最多 120s）
            val deadline = System.currentTimeMillis() + 120_000
            while (System.currentTimeMillis() < deadline) {
                if (checkHealth(port)) return@withContext Result.success(Unit)
                if (!p.isAlive) return@withContext Result.failure(Exception("serve 进程已退出"))
                Thread.sleep(1000)
            }
            Result.failure(Exception("启动超时（120s 未通过健康检查）"))
        } catch (e: Exception) {
            Log.e(TAG, "start failed", e)
            Result.failure(e)
        }
    }

    /** 停止 serve（先 stop 进程，再 kill pidof）。 */
    suspend fun stop(onLog: (String) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            proc?.let { p ->
                p.destroy()
                if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
                proc = null
            }
            queryPid()?.let { pid ->
                Runtime.getRuntime().exec(arrayOf("sh", "-c", "kill -9 " + pid)).waitFor()
                onLog("killed pid " + pid)
            }
            Thread.sleep(500)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 便捷：重启 */
    suspend fun restart(modelDir: File, port: Int, params: LaunchParams, onLog: (String) -> Unit): Result<Unit> {
        stop(onLog)
        return start(modelDir, port, params, onLog)
    }

    /** 从 serve 读取一次对话（测试用，OpenAI 兼容）。 */
    suspend fun chat(port: Int, apiKey: String, userText: String, maxTokens: Int = 64): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("http://127.0.0.1:" + port + "/v1/chat/completions")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 5000
            conn.readTimeout = 180_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer " + apiKey)
            val body = JSONObject()
                .put("model", "edge0_35b")
                .put("messages", org.json.JSONArray().put(JSONObject().put("role", "user").put("content", userText)))
                .put("max_tokens", maxTokens)
                .toString()
            conn.outputStream.write(body.toByteArray())
            val code = conn.responseCode
            val resp = if (code in 200..299) conn.inputStream.bufferedReader().readText()
                       else conn.errorStream?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (code !in 200..299) return@withContext Result.failure(Exception("HTTP " + code + ": " + resp.take(200)))
            val json = JSONObject(resp)
            val content = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            Result.success(content)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 读取 35b 资产目录文件列表。 */
    suspend fun assetFiles(modelDir: File): List<Triple<String, Long, Boolean>> = withContext(Dispatchers.IO) {
        try {
            modelDir.listFiles()?.sortedBy { it.name }?.map { Triple(it.name, it.length(), it.isFile) } ?: emptyList()
        } catch (_: Exception) { emptyList() }
    }

    /** 读取 API key 文件。 */
    suspend fun apiKey(): String = withContext(Dispatchers.IO) {
        try { File(API_KEY_FILE).readText().trim() } catch (_: Exception) { "" }
    }

    /** 设置 API key。 */
    suspend fun setApiKey(key: String): Result<Unit> = withContext(Dispatchers.IO) {
        try { File(API_KEY_FILE).writeText(key); Result.success(Unit) } catch (e: Exception) { Result.failure(e) }
    }
}

/** serve 启动参数（可调）。 */
data class LaunchParams(
    val port: Int = 18080,
    val maxTokens: Int = 0,
    val context: Int = 0,
    val expertSlots: Int = 4,
    val thinkingOff: Boolean = true
)
