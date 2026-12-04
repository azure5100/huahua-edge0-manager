package com.dsh.edge0mgr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 显式声明系统栏样式：深色背景 + 透明栏，避免 3 键导航栏出现浅色底
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        ServerManager.init(applicationContext)
        setContent { Edge0Theme { ManagerScreen() } }
    }
}

@Composable
fun ManagerScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val running by Edge0Runtime.running.collectAsState()
    val busy by Edge0Runtime.busy.collectAsState()
    val pid by Edge0Runtime.pid.collectAsState()
    val logText by Edge0Runtime.log.collectAsState()

    var apiKey by remember { mutableStateOf("") }
    var assets by remember { mutableStateOf<List<Triple<String, Long, Boolean>>>(emptyList()) }
    var chatText by rememberSaveable { mutableStateOf("") }
    var chatReply by rememberSaveable { mutableStateOf("") }
    var modelEntry by remember { mutableStateOf<ModelEntry?>(null) }

    // 从持久化配置读取，首次安装用推荐默认值
    val saved = remember { Prefs.load(ctx) }
    var port by rememberSaveable { mutableIntStateOf(saved.port) }
    var maxTokens by rememberSaveable { mutableIntStateOf(saved.maxTokens) }
    var context by rememberSaveable { mutableIntStateOf(saved.context) }
    var expertSlots by rememberSaveable { mutableIntStateOf(saved.expertSlots) }
    var thinkingOff by rememberSaveable { mutableStateOf(saved.thinkingOff) }

    val params = LaunchParams(port, maxTokens, context, expertSlots, thinkingOff)

    // 参数一变就落盘：下次冷启动仍是这套值
    LaunchedEffect(port, maxTokens, context, expertSlots, thinkingOff) {
        Prefs.save(ctx, params)
    }

    val notifPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 拒绝也能跑前台服务，只是通知不显示 */ }

    val modelPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        scope.launch { modelEntry = ModelStore.list(ctx).firstOrNull { it.current } }
    }

    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 首次进入：同步一次真实状态
    LaunchedEffect(Unit) {
        Edge0Runtime.running.value = ServerManager.checkHealth(port)
        Edge0Runtime.pid.value = ServerManager.queryPid()
        apiKey = ServerManager.apiKey()
        modelEntry = ModelStore.list(ctx).firstOrNull { it.current }
        assets = ServerManager.assetFiles(ModelStore.currentDir(ctx))
    }

    // 3 秒轮询（busy 时不打扰）
    LaunchedEffect(Unit) {
        while (true) {
            delay(3000)
            if (!Edge0Runtime.busy.value) {
                Edge0Runtime.running.value = ServerManager.checkHealth(port)
                Edge0Runtime.pid.value = ServerManager.queryPid()
            }
        }
    }

    Scaffold(
        containerColor = Edge0.Bg,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            // ---------- 大标题 ----------
            Text("huahua 管理器", style = Type.LargeTitle, color = Edge0.Label)
            Text("iQOO 15 · 35B MoE · CPU", style = Type.Subhead, color = Edge0.Label2)
            Spacer(Modifier.height(18.dp))

            // ---------- 状态 ----------
            GroupedCard {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (running) Edge0.Green else Edge0.Red)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (running) "运行中" else "已停止",
                        style = Type.Title2,
                        color = if (running) Edge0.Green else Edge0.Red
                    )
                    Spacer(Modifier.weight(1f))
                    if (running) {
                        Text("PID " + (pid?.toString() ?: "?"), style = Type.Footnote.copy(fontFamily = FontFamily.Monospace), color = Edge0.Label2)
                    }
                }
                ListRow("端口", topDivider = true) {
                    Text(port.toString(), style = Type.Body.copy(fontFamily = FontFamily.Monospace), color = Edge0.Label2)
                }
                ListRow("模型", topDivider = true) {
                    Text("edge0_35b", style = Type.Body.copy(fontFamily = FontFamily.Monospace), color = Edge0.Label2)
                }
                ListRow("API Key", topDivider = true) {
                    Text(if (apiKey.isEmpty()) "未设置" else "已设置", style = Type.Body, color = Edge0.Label2)
                }
            }

            Spacer(Modifier.height(14.dp))

            // ---------- 主操作 ----------
            CapsuleButton(
                text = when {
                    busy -> "处理中…"
                    running -> "重新启动"
                    else -> "启动服务"
                },
                kind = if (busy) BtnKind.Disabled else BtnKind.Primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                ensureNotifPermission()
                if (running) Edge0Service.restart(ctx, params) else Edge0Service.start(ctx, params)
            }

            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth()) {
                CapsuleButton(
                    text = "停止",
                    kind = if (running && !busy) BtnKind.Secondary else BtnKind.Disabled,
                    modifier = Modifier.weight(1f)
                ) { Edge0Service.stop(ctx) }

                Spacer(Modifier.width(10.dp))

                CapsuleButton(
                    text = "重启",
                    kind = if (!busy) BtnKind.Secondary else BtnKind.Disabled,
                    modifier = Modifier.weight(1f)
                ) {
                    ensureNotifPermission()
                    Edge0Service.restart(ctx, params)
                }
            }

            Spacer(Modifier.height(24.dp))

            // ---------- 模型 ----------
            SectionHeader("模型")
            GroupedCard {
                ListRow("当前模型") {
                    Text(modelEntry?.name ?: "—", style = Type.Body, color = Edge0.Label2)
                }
                ListRow("位置", topDivider = true) {
                    Text(
                        modelEntry?.dir?.absolutePath ?: "—",
                        style = Type.Footnote,
                        color = Edge0.Label2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 210.dp)
                    )
                }
                ListRow("大小", topDivider = true) {
                    Text(modelEntry?.sizeText ?: "—", style = Type.Body, color = Edge0.Label2)
                }
                Column(Modifier.padding(16.dp)) {
                    CapsuleButton("管理模型", modifier = Modifier.fillMaxWidth()) {
                        modelPicker.launch(Intent(ctx, ModelPickerActivity::class.java))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // ---------- 模型参数 ----------
            SectionHeader("模型参数")
            GroupedCard {
                ParamRow("端口", port, 1024..65535, 1, topDivider = false) { port = it }
                ParamRow("Max Tokens", maxTokens, 0..512, 128) { maxTokens = it }
                ParamRow("Context", context, 0..65536, 512) { context = it }
                ParamRow("Expert Slots", expertSlots, 1..256, 1) { expertSlots = it }
                ListRow("关闭思考", topDivider = true) {
                    AppleSwitch(checked = thinkingOff, onCheckedChange = { thinkingOff = it })
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("改参数需重启生效", style = Type.Footnote, color = Edge0.Label2, modifier = Modifier.weight(1f))
                Text(
                    "恢复推荐值",
                    style = Type.Footnote,
                    color = Edge0.Blue,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        val d = Prefs.reset(ctx)
                        port = d.port
                        maxTokens = d.maxTokens
                        context = d.context
                        expertSlots = d.expertSlots
                        thinkingOff = d.thinkingOff
                    }
                )
            }

            Spacer(Modifier.height(24.dp))

            // ---------- 工具 ----------
            SectionHeader("工具")
            GroupedCard {
                Column(Modifier.padding(16.dp)) {
                    Text("API Key（局域网访问用）", style = Type.Footnote, color = Edge0.Label2)
                    Spacer(Modifier.height(8.dp))
                    AppleTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        placeholder = "dsh-edge0-key-2026",
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        CapsuleButton("保存", modifier = Modifier.weight(1f)) {
                            scope.launch {
                                val r = ServerManager.setApiKey(apiKey)
                                Edge0Runtime.append(if (r.isSuccess) "API Key 已保存" else "保存失败")
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        CapsuleButton("刷新资产", modifier = Modifier.weight(1f)) {
                            scope.launch { assets = ServerManager.assetFiles(ModelStore.currentDir(ctx)) }
                        }
                    }
                }
                Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Edge0.Separator))
                Text(
                    "35B 资产 · " + assets.size + " 项",
                    style = Type.Footnote,
                    color = Edge0.Label2,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp)
                )
                assets.forEachIndexed { i, (name, size, _) ->
                    AssetRow(name, fmtSize(size), topDivider = i > 0)
                }
                Spacer(Modifier.height(6.dp))
            }

            Spacer(Modifier.height(24.dp))

            // ---------- 对话测试 ----------
            SectionHeader("对话测试")
            GroupedCard {
                Column(Modifier.padding(16.dp)) {
                    AppleTextField(
                        value = chatText,
                        onValueChange = { chatText = it },
                        placeholder = "输入问题…",
                        singleLine = false,
                        minLines = 2
                    )
                    Spacer(Modifier.height(12.dp))
                    CapsuleButton(
                        "发送",
                        kind = if (running && chatText.isNotBlank()) BtnKind.Secondary else BtnKind.Disabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        scope.launch {
                            chatReply = "思考中…"
                            val r = ServerManager.chat(port, apiKey, chatText, 64)
                            chatReply = if (r.isSuccess) r.getOrThrow() else "失败: " + (r.exceptionOrNull()?.message ?: "")
                        }
                    }
                    if (chatReply.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(chatReply, style = Type.Body, color = Edge0.Label)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // ---------- 日志 ----------
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("日志", Modifier.weight(1f))
                Text(
                    "清空",
                    style = Type.Footnote,
                    color = Edge0.Blue,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { Edge0Runtime.clearLog() }
                )
            }
            GroupedCard {
                if (logText.isEmpty()) {
                    Text(
                        "暂无日志 · 启动服务后这里会实时显示输出",
                        style = Type.Footnote,
                        color = Edge0.Label3,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    Text(
                        logText.takeLast(2000),
                        style = Type.MonoSmall,
                        color = Edge0.Label2,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ParamRow(
    label: String,
    value: Int,
    range: IntRange,
    step: Int,
    topDivider: Boolean = true,
    onChange: (Int) -> Unit
) {
    ListRow(label, topDivider = topDivider) {
        Stepper(value = value, range = range, step = step, onValueChange = onChange)
    }
}

@Composable
fun AppleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = Type.Body.copy(color = Edge0.Label),
        cursorBrush = SolidColor(Edge0.Blue),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Edge0.Card2)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text(placeholder, style = Type.Body, color = Edge0.Label3)
                }
                inner()
            }
        }
    )
}

fun fmtSize(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> String.format("%.1f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> bytes.toString() + " B"
}
