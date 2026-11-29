package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.InputField

/**
 * 主题分流的搜索输入框（v522）。
 *
 * - **M3E**：原填充式 TextField（无描边、extraLarge 圆角）；
 * - **COUI 17**：COUI 原生 `InputField(material = true)` —— 完整 COUI 17
 *   `SearchBarBackgroundView` 材质（过滤背景模糊 + 投影 + 边缘光 + 触摸聚光 +
 *   press scale + rubber band 形变）与原生清除按钮。
 *
 * v521 之前 COUI 分支用的是 `basic.TextField`（CouiTextField），它只是通用输入框，
 * 不读取 COUI 材质系统，所以观感是「普通实色框、没有 COUI 材质」。改为 InputField
 * 后才真正落到 COUI 17 SearchBar 的完整材质与动效。
 *
 * 这里的搜索框是常驻胶囊（不是可折叠的 SearchBar），视觉不折叠；v541 起 `expanded`
 * 仅用作焦点开关：初始 false（进页面不对焦、不弹输入法），点击搜索框后由 InputField
 * 的 onFocusChanged 置 true 才聚焦。
 *
 * 公开签名保持不变，三个作用域页（Scope / ForceShow / SplashAcquire）复用。
 */
@Composable
fun ThemedSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // v541：进页面默认不对焦、不弹输入法；只有用户点击搜索框时才聚焦。
        // COUI InputField 在内部 LaunchedEffect(expanded) 中，只要 expanded 为 true
        // 就自动 focusRequester.requestFocus()（SearchBar.kt:1154-1159）。原先这里写死
        // expanded=true，导致进入作用域页就自动聚焦。改为内部状态、初始 false：
        // 点搜索框时 InputField 的 onFocusChanged 会回调 onExpandedChange(true)，
        // 同时 requestFocus —— 键盘只在用户主动点击后才弹出。
        // 常驻胶囊的视觉折叠由 collapsePercent 控制（保持默认 1f），expanded 只管焦点，
        // 因此 expanded=false 不影响胶囊外观。
        var expanded by remember { mutableStateOf(false) }
        InputField(
            query = query,
            onQueryChange = onQueryChange,
            onSearch = {},
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = modifier.fillMaxWidth(),
            label = hint,
            material = true,
        )
        return
    }

    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(hint) },
        leadingIcon = {
            Icon(painter = painterResource(id = R.drawable.search), contentDescription = null)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painter = painterResource(id = R.drawable.close), contentDescription = null)
                }
            }
        },
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
        ),
        shape = MaterialTheme.shapes.extraLarge
    )
}
