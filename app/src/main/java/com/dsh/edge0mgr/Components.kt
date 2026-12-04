package com.dsh.edge0mgr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** 分组标题（13sp 次级色，全大写感）。 */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = Type.Footnote,
        color = Edge0.Label2,
        modifier = modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp)
    )
}

/** iOS inset-grouped 卡片容器。 */
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Edge0.Card),
        content = content
    )
}

/** 卡片内一行：左标题 + 右内容，行间 0.5dp 分隔线（首行不画）。 */
@Composable
fun ListRow(
    label: String,
    topDivider: Boolean = false,
    labelColor: Color = Edge0.Label,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier.fillMaxWidth()) {
        if (topDivider) {
            Box(
                Modifier
                    .padding(start = 16.dp)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(Edge0.Separator)
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = Type.Body, color = labelColor, modifier = Modifier.weight(1f))
            trailing()
        }
    }
}

enum class BtnKind { Primary, Secondary, Disabled }

/** iOS 胶囊按钮：无涟漪，仅按压缩放。 */
@Composable
fun CapsuleButton(
    text: String,
    kind: BtnKind = BtnKind.Secondary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (kind == BtnKind.Primary) Edge0.Green else Edge0.Card2
    val fg = when (kind) {
        BtnKind.Primary -> Edge0.OnGreen
        BtnKind.Secondary -> Edge0.Label
        BtnKind.Disabled -> Edge0.Label3
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 900f),
        label = "capsuleScale"
    )
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = kind != BtnKind.Disabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = Type.Headline, color = fg)
    }
}

/** 步进器：大范围整数用它替代 Slider（精度 + 可长按连发）。 */
@Composable
fun Stepper(
    value: Int,
    range: IntRange,
    step: Int = 1,
    onValueChange: (Int) -> Unit
) {
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Edge0.Card2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepButton("−") { onValueChange((value - step).coerceIn(range)) }
        Box(Modifier.width(0.5.dp).height(18.dp).background(Edge0.Separator))
        Text(
            text = value.toString(),
            modifier = Modifier.width(64.dp),
            textAlign = TextAlign.Center,
            style = Type.Subhead.copy(fontFamily = FontFamily.Monospace),
            color = Edge0.Label,
            maxLines = 1
        )
        Box(Modifier.width(0.5.dp).height(18.dp).background(Edge0.Separator))
        StepButton("+") { onValueChange((value + step).coerceIn(range)) }
    }
}

@Composable
private fun StepButton(symbol: String, onStep: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 按住 400ms 后进入连发，间隔 200→60ms 递减
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        onStep()
        var wait = 400L
        while (true) {
            delay(wait)
            onStep()
            if (wait > 60L) wait -= 60L
        }
    }
    Box(
        Modifier
            .width(34.dp)
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null) { },
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, style = Type.Headline, color = Edge0.Label)
    }
}

/** iOS 风格开关。 */
@Composable
fun AppleSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Edge0.Green,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Edge0.Card3,
            uncheckedBorderColor = Color.Transparent
        ),
        modifier = Modifier.scaleCompat(0.92f)
    )
}

@Composable
private fun Modifier.scaleCompat(s: Float): Modifier = this.graphicsLayer { scaleX = s; scaleY = s }

/** 资产列表一行：名称占满，大小右对齐（两列对齐，长名省略）。 */
@Composable
fun AssetRow(name: String, size: String, topDivider: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        if (topDivider) {
            Box(
                Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Edge0.Separator)
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                name,
                style = Type.Footnote.copy(fontFamily = FontFamily.Monospace),
                color = Edge0.Label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                size,
                style = Type.Footnote.copy(fontFamily = FontFamily.Monospace),
                color = Edge0.Label2,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.width(82.dp)
            )
        }
    }
}
