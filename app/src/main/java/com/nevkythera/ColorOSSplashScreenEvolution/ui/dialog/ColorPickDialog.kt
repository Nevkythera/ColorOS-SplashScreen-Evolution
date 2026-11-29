package com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.skydoves.colorpicker.compose.AlphaSlider
import com.github.skydoves.colorpicker.compose.AlphaTile
import com.github.skydoves.colorpicker.compose.BrightnessSlider
import com.github.skydoves.colorpicker.compose.HsvColorPicker
import com.github.skydoves.colorpicker.compose.drawColorIndicator
import com.github.skydoves.colorpicker.compose.rememberColorPickerController
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CapsuleShapes

/**
 * HSV 颜色选择对话框 —— 对应 MCGA 的 `ColorPickDialog`。
 *
 * 用于背景页「自定义颜色」的浅色 / 暗色取色。依赖 colorpicker-compose：
 *   - [HsvColorPicker]  主色板
 *   - [AlphaSlider]    透明度
 *   - [BrightnessSlider] 亮度
 *
 * 对话框外壳已提取到公共 [BaseDialog]（图标参数化），这里传入取色图标。
 *
 * v262：新增 **8 位 ARGB 精细输入框**（`#AARRGGBB`）。此前只能靠色板 + 滑块
 * 拖拽，无法精确复现某个色值（比如从设计稿抄 `#1A2B3C4D`）—— 输入框与色板
 * **双向同步**：手输即时驱动色板，拖色板也即时回填输入框。全应用只有这一处
 * 颜色选择器实现，改这里即覆盖所有取色入口。
 *
 * v263：内容区改为**可滚动列表** —— 控件总高度在小屏/横屏下会超出对话框卡片，
 * 此前会直接溢出裁切。现在所有控件（色板 / 透明度 / 亮度 / 色值 / 输入框 /
 * 预览块）都放进一个 `verticalScroll` 的 Column，固定最大高度后上下滑动。
 * 底部「取消 / 确定」按钮不参与滚动，保证任何滚动位置都能点到。
 *
 * @param initialColor 初始颜色（ARGB Int），对话框打开时预置。
 * @param allowAlpha v263：是否允许调透明度。**默认 true**（其他入口保持不变）；
 *   传 false 时隐藏透明度滑块与预览块，色值固定不透明（`#FFxxxxxx`）——
 *   用于「用纯色」的场景（如预返回背景色块、启动遮罩背景），那些色块本身
 *   是纯色填充，alpha 位不会被消费，留着只会误导用户。
 * @param onDismissRequest 取消回调。
 * @param onConfirmation 确认时回传选中的 ARGB 颜色。
 */
@Composable
fun ColorPickDialog(
    title: String,
    description: String? = null,
    initialColor: Int,
    allowAlpha: Boolean = true,
    onDismissRequest: () -> Unit,
    onConfirmation: (Int) -> Unit
) {
    val controller = rememberColorPickerController()
    var hexCode by remember { mutableStateOf("") }
    var textColor by remember { mutableStateOf(Color.Transparent) }

    // v262：输入框文本（**不含** '#'，8 位大写十六进制）。以 initialColor 起手，
    // 用户一打开就能看到当前色值、直接改，而不是面对一个空框。
    // v263：不允许调透明度时，起手值也强制成不透明 —— 否则用户会看到一个
    // 改不掉的 alpha 位（滑块已被隐藏），更加困惑。
    var hexInput by remember {
        mutableStateOf(
            if (allowAlpha) {
                String.format("%08X", initialColor)
            } else {
                String.format("%08X", initialColor or 0xFF000000.toInt())
            }
        )
    }
    var hexError by remember { mutableStateOf(false) }

    /** 输入框 → 色板：校验通过才驱动 controller，避免非法输入把色板打乱。 */
    fun applyHex(raw: String) {
        var s = raw.trim().removePrefix("#").uppercase()
        val ok = s.length == 8 && s.all { it.isDigit() || it in 'A'..'F' }
        hexError = !ok
        if (!ok) return
        // v263：不允许调透明度时，把用户输入的 alpha 位就地覆盖为 FF —— 与
        // 「隐藏透明度控件」的语义保持一致（用户看不到、也就不该设得了）。
        if (!allowAlpha) {
            s = "FF" + s.substring(2)
            if (hexInput != s) hexInput = s
        }
        val argb = runCatching { s.toLong(16).toInt() }.getOrNull() ?: return
        // selectByColor 的布尔参数语义为「来自外部控件」—— 传 true 让库按外部
        // 输入处理（不做内部坐标联动），正是我们要的「程序化设定颜色」。
        controller.selectByColor(Color(argb), true)
    }

    // 初次进入时把 controller 同步到起手色 —— 否则「不重新拖动就点确定」会拿到
    // 色板内部默认色（透明），而不是界面显示的初始颜色。
    remember {
        runCatching {
            val base = if (allowAlpha) {
                initialColor
            } else {
                initialColor or 0xFF000000.toInt()
            }
            controller.selectByColor(Color(base), true)
        }
        true
    }

    BaseDialog(
        title = title,
        description = description,
        iconRes = R.drawable.format_color_fill,
        onDismissRequest = onDismissRequest,
        onConfirmation = {
            // 输入框合法（且完整）时以它为准 —— 用户手输的精确色值优先于色板
            // 内部状态；否则回退 controller 的实时色，避免未拖动就点确定时拿到
            // 透明色（既有兜底逻辑保留）。
            val s = hexInput.trim().removePrefix("#").uppercase()
            var parsed = if (s.length == 8) {
                runCatching { s.toLong(16).toInt() }.getOrNull()
            } else {
                null
            }
            // v263：不允许调透明度时，确认回调强制不透明 —— 这是最后一道闸，
            // 保证落到配置里的值一定与界面展示一致。
            if (!allowAlpha) {
                parsed = (parsed ?: controller.selectedColor.value.toArgb()) or 0xFF000000.toInt()
            }
            onConfirmation(parsed ?: controller.selectedColor.value.toArgb())
        }
    ) {
        // v263：所有控件放进一个可滚动列表。固定最大高度（360dp），超出即滑动；
        // 不足则自然收缩（`heightIn` 而非 `height`，避免小内容被撑出空白）。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
        ) {
            HsvColorPicker(
                modifier = Modifier
                    .height(240.dp)
                    .padding(12.dp),
                controller = controller,
                drawOnPosSelected = {
                    drawColorIndicator(
                        controller.selectedPoint.value,
                        controller.selectedColor.value,
                    )
                },
                onColorChanged = { colorEnvelope ->
                    hexCode = colorEnvelope.hexCode
                    textColor = colorEnvelope.color
                    // 色板 → 输入框：以 controller 的 ARGB 为准（ColorEnvelope 的
                    // hexCode 只有 6 位 RGB，会丢掉 alpha）。
                    val argb = controller.selectedColor.value.toArgb()
                    hexInput = String.format(
                        "%08X",
                        if (allowAlpha) argb else argb or 0xFF000000.toInt()
                    )
                    hexError = false
                },
                initialColor = Color(
                    if (allowAlpha) initialColor else initialColor or 0xFF000000.toInt()
                ),
            )

            // v263：透明度相关控件仅在允许调透明度时出现（预返回背景 / 启动遮罩
            // 这类「纯色」场景不显示）。
            if (allowAlpha) {
                AlphaSlider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                        .height(35.dp)
                        .align(Alignment.CenterHorizontally),
                    controller = controller,
                )
            }

            BrightnessSlider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp)
                    .height(35.dp)
                    .align(Alignment.CenterHorizontally),
                controller = controller,
            )

            Text(
                text = "#$hexCode",
                color = textColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            // v262：8 位 ARGB 精细输入框。只放行十六进制字符、最长 8 位；
            // 不足 8 位或含非法字符标红，并且不写回色板。
            OutlinedTextField(
                value = hexInput,
                onValueChange = { v ->
                    val filtered = v.filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }
                        .take(8)
                    hexInput = filtered
                    applyHex(filtered)
                },
                label = { Text(stringResource(R.string.color_hex_label)) },
                prefix = { Text("#") },
                isError = hexError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.Characters
                ),
                supportingText = if (hexError) {
                    { Text(stringResource(R.string.color_hex_invalid)) }
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp)
            )

            // v263：预览块同样只在允许调透明度时显示 —— 它的作用就是展示
            // 「颜色 + 透明度」叠在棋盘格上的效果，没有透明度就没意义。
            if (allowAlpha) {
                AlphaTile(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .size(80.dp)
                        .clip(CapsuleShapes.single(16.dp))
                        .align(Alignment.CenterHorizontally),
                    controller = controller,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
