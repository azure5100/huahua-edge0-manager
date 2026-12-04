package com.dsh.edge0mgr

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.launch

/** 模型库：查看 / 切换 / 导入（SAF）/ 删除。 */
class ModelPickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { Edge0Theme { ModelPickerScreen(onDone = { finish() }) } }
    }
}

@Composable
fun ModelPickerScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var models by remember { mutableStateOf<List<ModelEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var doneBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            models = ModelStore.list(ctx)
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        ModelStore.cleanTemp(ctx)
        reload()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val tree = DocumentFile.fromTreeUri(ctx, uri)
        if (tree == null) { message = "无法读取所选目录"; return@rememberLauncherForActivityResult }
        scope.launch {
            importing = true; progress = 0f; doneBytes = 0L; totalBytes = 0L; message = null
            val r = ModelStore.importTree(ctx, tree) { d, t ->
                scope.launch {
                    doneBytes = d; totalBytes = t
                    progress = if (t > 0) (d.toFloat() / t).coerceIn(0f, 1f) else 0f
                }
            }
            importing = false
            r.onSuccess { dir ->
                ModelStore.setCurrent(ctx, dir)
                reload()
                message = "已导入并切换：" + dir.name
            }.onFailure { e ->
                message = "导入失败：" + (e.message ?: "未知错误")
            }
        }
    }

    Scaffold(containerColor = Edge0.Bg, contentWindowInsets = WindowInsets.safeDrawing) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹ 返回",
                    style = Type.Body,
                    color = Edge0.Blue,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDone() }
                )
                Spacer(Modifier.weight(1f))
            }
            Text("模型", style = Type.LargeTitle, color = Edge0.Label)
            Text("选择要加载的模型目录", style = Type.Subhead, color = Edge0.Label2)
            Spacer(Modifier.height(18.dp))

            if (importing) {
                GroupedCard {
                    Column(Modifier.padding(16.dp)) {
                        Text("正在导入…", style = Type.Headline, color = Edge0.Label)
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier.fillMaxWidth().height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Edge0.Card2)
                        ) {
                            Box(
                                Modifier.fillMaxWidth(progress).fillMaxHeight()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Edge0.Green)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            (progress * 100).toInt().toString() + "%  ·  " +
                                fmtSize(doneBytes) + " / " + (if (totalBytes > 0) fmtSize(totalBytes) else "?"),
                            style = Type.Footnote,
                            color = Edge0.Label2
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            SectionHeader("可用模型")
            GroupedCard {
                if (loading) {
                    Text("读取中…", style = Type.Footnote, color = Edge0.Label3, modifier = Modifier.padding(16.dp))
                } else if (models.isEmpty()) {
                    Text("还没有模型", style = Type.Footnote, color = Edge0.Label3, modifier = Modifier.padding(16.dp))
                } else {
                    models.forEachIndexed { i, m ->
                        ModelRow(
                            entry = m,
                            topDivider = i > 0,
                            onUse = {
                                if (!m.check.valid) {
                                    message = "不可用：" + m.check.missing.joinToString("、")
                                } else {
                                    ModelStore.setCurrent(ctx, m.dir)
                                    reload()
                                    message = "已切换到 " + m.name
                                }
                            },
                            onDelete = {
                                val r = ModelStore.delete(ctx, m.dir)
                                r.onSuccess { reload(); message = "已删除 " + m.name }
                                 .onFailure { message = it.message }
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            CapsuleButton(
                text = if (importing) "导入中…" else "从文件选择器导入",
                kind = if (importing) BtnKind.Disabled else BtnKind.Primary,
                modifier = Modifier.fillMaxWidth()
            ) { picker.launch(null) }

            Spacer(Modifier.height(10.dp))
            Text(
                "导入会把整个模型目录复制到 App 私有空间（约等于模型大小），完成后自动校验并切换。",
                style = Type.Footnote,
                color = Edge0.Label3
            )

            message?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = Type.Footnote, color = Edge0.Label2)
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ModelRow(
    entry: ModelEntry,
    topDivider: Boolean,
    onUse: () -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        if (topDivider) {
            Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Edge0.Separator))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = Type.Body, color = Edge0.Label, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                val status = when {
                    entry.current -> "使用中"
                    entry.check.valid -> "可用"
                    else -> "缺 " + entry.check.missing.size + " 项"
                }
                Text(
                    entry.sizeText + " · " + status,
                    style = Type.Footnote,
                    color = if (entry.check.valid) Edge0.Label2 else Edge0.Red
                )
            }
            if (!entry.current && entry.check.valid) {
                LinkText("使用", Edge0.Blue, onUse)
            }
            if (!entry.current) {
                Spacer(Modifier.width(14.dp))
                LinkText("删除", Edge0.Red, onDelete)
            }
        }
    }
}

@Composable
private fun LinkText(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        style = Type.Footnote,
        color = color,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick() }
    )
}
