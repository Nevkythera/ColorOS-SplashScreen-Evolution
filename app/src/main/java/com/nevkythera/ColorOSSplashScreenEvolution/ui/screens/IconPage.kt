package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ChoiceWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SliderWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry
import kotlin.math.roundToInt

/**
 * 图标页 —— 对应 RestoreSplashScreen 的 `IconPage`。
 *
 * 搬运「绘制图标圆角 / 缩小图标 / 忽略应用SplashScreen动画 / 替换图标获取方式」
 * 的配置入口（两个图标开关在 hook 层解耦、各归各的接线，见 CoSSplashModule）。
 *
 * 「忽略应用SplashScreen动画」与「替换图标获取方式」是**两个独立开关**，可任意
 * 单独开关。圆角相关的「圆角大小滑块 / 圆角实现方式下拉」仅在圆角功能开启、
 * 且未被「替换图标获取方式」顶掉时展开显示（[SplicedColumnGroup] 的 visible →
 * AnimatedVisibility 展开动画）。
 *
 * 所有图标开关都在 Hook 层受总开关（masterSwitch）门控；UI 层在总开关关闭时
 * 也会把整页置灰禁用（见 [enabled]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    masterEnabled: Boolean,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit
) {
    BasePanelPage(
        title = stringResource(R.string.feature_icon),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick
    ) {
        IconPageContent(
            config = config,
            store = store,
            onConfigChange = onConfigChange,
            enabled = masterEnabled
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconPageContent(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    enabled: Boolean
) {
    val loadingAnimOptions = listOf(
        stringResource(R.string.loading_anim_off),
        stringResource(R.string.loading_anim_shape),
        stringResource(R.string.loading_anim_bar)
    )

    Column {
        // ==================== 「一般」列表组 ====================
        // 顺序：绘制图标圆角 / 缩小图标 / 忽略应用SplashScreen动画（父）/
        //   替换图标获取方式（子，仅在父开启时展开显示）。
        //   「替换图标获取方式」的 hook 生效建立在「忽略动画」的前提上，故二者调换为
        //   上下级：父开关在前，子开关在后，随父开关开合做展开/收起动画（竖向推挤过渡，
        //   详见 SplicedColumnGroup / SegmentedColumn 的 AnimatedVisibility 文档）。
        SplicedColumnGroup(
            title = stringResource(R.string.group_general),
            entries = buildList {
                entry("round_corner") {
                    // 替换图标打开时图标来自 launcher 包服务，launcher 已烘焙圆角，
                    // 再叠我们的 outlineProvider 裁剪会二次裁切；此时卡片置灰、强制
                    // 显示关闭态，并用红字提示先关闭替换图标（stored 值保留，不写回）。
                    val disabledByReplaceIcon = config.replaceIcon
                    SwitchWidget(
                        iconRes = R.drawable.architecture,
                        title = stringResource(R.string.draw_round_corner),
                        description = if (disabledByReplaceIcon)
                            stringResource(R.string.draw_round_corner_disabled_by_replace_icon)
                        else
                            stringResource(R.string.draw_round_corner_desc),
                        checked = config.drawRoundCorner && !disabledByReplaceIcon,
                        enabled = enabled && !disabledByReplaceIcon,
                        descriptionError = disabledByReplaceIcon,
                        onCheckedChange = {
                            store.setDrawRoundCorner(it)
                            onConfigChange(config.copy(drawRoundCorner = it))
                        }
                    )
                }
                // 圆角调节卡片：仅当「绘制图标圆角」开启、且未被「替换图标获取方式」
                // 顶掉时才展开。关闭圆角功能时曲度滑块与方式下拉一并隐藏（visible 门控
                // 走 SplicedColumnGroup 的 AnimatedVisibility 展开/收起动画）。
                val roundCornerActive = config.drawRoundCorner && !config.replaceIcon
                entry("round_corner_rate", visible = roundCornerActive) {
                    SliderWidget(
                        iconRes = R.drawable.architecture,
                        title = stringResource(R.string.round_corner_rate),
                        description = stringResource(R.string.round_corner_rate_desc),
                        value = config.roundCornerRate.toFloat(),
                        valueRange = CseConfig.ROUND_CORNER_RATE_MIN.toFloat()..
                            CseConfig.ROUND_CORNER_RATE_MAX.toFloat(),
                        valueText = "${config.roundCornerRate}%",
                        enabled = enabled,
                        // 无极滑块：steps=0，可连续取值，不按 1% 分档。
                        steps = 0,
                        onValueChange = { v ->
                            val pct = v.roundToInt()
                            store.setRoundCornerRate(pct)
                            onConfigChange(config.copy(roundCornerRate = pct))
                        }
                    )
                }
                entry("round_corner_mode", visible = roundCornerActive) {
                    ChoiceWidget(
                        iconRes = R.drawable.architecture,
                        title = stringResource(R.string.round_corner_mode),
                        description = stringResource(R.string.round_corner_mode_desc),
                        options = listOf(
                            stringResource(R.string.round_corner_mode_normal),
                            stringResource(R.string.round_corner_mode_g2)
                        ),
                        selectedIndex = config.roundCornerMode,
                        enabled = enabled,
                        onSelect = { idx ->
                            store.setRoundCornerMode(idx)
                            onConfigChange(config.copy(roundCornerMode = idx))
                        }
                    )
                }
                entry("icon_scale") {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.icon_size),
                        description = stringResource(R.string.icon_size_desc),
                        value = config.iconScale.toFloat(),
                        valueRange = CseConfig.ICON_SCALE_MIN.toFloat()..
                            CseConfig.ICON_SCALE_MAX.toFloat(),
                        valueText = "${config.iconScale}%",
                        enabled = enabled,
                        onValueChange = { v ->
                            val pct = v.roundToInt()
                            store.setIconScale(pct)
                            onConfigChange(config.copy(iconScale = pct))
                        }
                    )
                }
                // 忽略应用 SplashScreen 动画：独立开关，仅负责停掉应用自带动画，
                // 不干预图标来源，也不作为其它开关的门控。
                entry("disable_snapshot") {
                    SwitchWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.disable_snapshot_overlay),
                        description = stringResource(R.string.disable_snapshot_overlay_desc),
                        checked = config.disablePreview,
                        enabled = enabled,
                        onCheckedChange = {
                            store.setDisablePreview(it)
                            onConfigChange(config.copy(disablePreview = it))
                        }
                    )
                }
                // 替换图标获取方式：独立开关，与「忽略动画」互不依赖，
                // 单独开启即可把图标来源切到系统包服务。
                entry("replace_icon") {
                    SwitchWidget(
                        iconRes = R.drawable.android,
                        title = stringResource(R.string.replace_icon),
                        description = stringResource(R.string.replace_icon_desc),
                        checked = config.replaceIcon,
                        enabled = enabled,
                        onCheckedChange = {
                            store.setReplaceIcon(it)
                            onConfigChange(config.copy(replaceIcon = it))
                        }
                    )
                }
                entry("remove_icon") {
                    SwitchWidget(
                        iconRes = R.drawable.grid_off_filled,
                        title = stringResource(R.string.remove_icon),
                        description = stringResource(R.string.remove_icon_desc),
                        checked = config.removeIcon,
                        enabled = enabled,
                        onCheckedChange = {
                            store.setRemoveIcon(it)
                            onConfigChange(config.copy(removeIcon = it))
                        }
                    )
                }
                entry("icon_offset_x") {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.icon_offset_x),
                        description = stringResource(R.string.icon_offset_x_desc),
                        value = config.iconOffsetX.toFloat(),
                        valueRange = CseConfig.OFFSET_MIN.toFloat()..CseConfig.OFFSET_MAX.toFloat(),
                        valueText = stringResource(R.string.offset_value, config.iconOffsetX),
                        enabled = enabled,
                        onValueChange = { v ->
                            val dp = v.roundToInt()
                            store.setIconOffsetX(dp)
                            onConfigChange(config.copy(iconOffsetX = dp))
                        }
                    )
                }
                entry("icon_offset_y") {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.icon_offset_y),
                        description = stringResource(R.string.icon_offset_y_desc),
                        value = config.iconOffsetY.toFloat(),
                        valueRange = CseConfig.OFFSET_MIN.toFloat()..CseConfig.OFFSET_MAX.toFloat(),
                        valueText = stringResource(R.string.offset_value, config.iconOffsetY),
                        enabled = enabled,
                        onValueChange = { v ->
                            val dp = v.roundToInt()
                            store.setIconOffsetY(dp)
                            onConfigChange(config.copy(iconOffsetY = dp))
                        }
                    )
                }
            }
        )

        // ==================== 「个性化」列表组 ====================
        // 加载动画（不启用 / 几何图形 / 加载条）+ 衍生配置
        SplicedColumnGroup(
            title = stringResource(R.string.group_personalize),
            entries = buildList {
                entry("loading_anim") {
                    ChoiceWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.morph_shape),
                        description = stringResource(R.string.morph_shape_desc),
                        selectedIndex = config.loadingAnimMode,
                        options = loadingAnimOptions,
                        enabled = enabled,
                        onSelect = {
                            store.setLoadingAnimMode(it)
                            onConfigChange(config.copy(loadingAnimMode = it))
                        }
                    )
                }
                entry(
                    key = "morph_size",
                    visible = config.loadingAnimMode == CseConfig.LOADING_ANIM_SHAPE
                ) {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.morph_shape_size),
                        description = stringResource(R.string.morph_shape_size_desc),
                        value = config.morphShapeScale / 100f,
                        valueRange = 0.5f..3f,
                        valueText = String.format(
                            stringResource(R.string.morph_shape_size_value),
                            config.morphShapeScale / 100f
                        ),
                        enabled = enabled,
                        onValueChange = { v ->
                            val pct = (v * 100).toInt().coerceIn(50, 300)
                            store.setMorphShapeScale(pct)
                            onConfigChange(config.copy(morphShapeScale = pct))
                        }
                    )
                }
                entry(
                    key = "loading_bar_length",
                    visible = config.loadingAnimMode == CseConfig.LOADING_ANIM_BAR
                ) {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.loading_bar_length),
                        description = stringResource(R.string.loading_bar_length_desc),
                        value = config.loadingBarLength.toFloat(),
                        valueRange = CseConfig.LOADING_BAR_LENGTH_MIN.toFloat()..
                            CseConfig.LOADING_BAR_LENGTH_MAX.toFloat(),
                        valueText = stringResource(
                            R.string.offset_value,
                            config.loadingBarLength
                        ),
                        enabled = enabled,
                        onValueChange = { v ->
                            val dp = v.roundToInt()
                            store.setLoadingBarLength(dp)
                            onConfigChange(config.copy(loadingBarLength = dp))
                        }
                    )
                }
                entry(
                    key = "loading_bar_thickness",
                    visible = config.loadingAnimMode == CseConfig.LOADING_ANIM_BAR
                ) {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.loading_bar_thickness),
                        description = stringResource(R.string.loading_bar_thickness_desc),
                        value = config.loadingBarThickness.toFloat(),
                        valueRange = CseConfig.LOADING_BAR_THICKNESS_MIN.toFloat()..
                            CseConfig.LOADING_BAR_THICKNESS_MAX.toFloat(),
                        valueText = stringResource(
                            R.string.offset_value,
                            config.loadingBarThickness
                        ),
                        enabled = enabled,
                        onValueChange = { v ->
                            val t = v.toInt().coerceIn(
                                CseConfig.LOADING_BAR_THICKNESS_MIN,
                                CseConfig.LOADING_BAR_THICKNESS_MAX
                            )
                            store.setLoadingBarThickness(t)
                            onConfigChange(config.copy(loadingBarThickness = t))
                        }
                    )
                }
                entry(
                    key = "indicator_offset_x",
                    visible = config.loadingAnimMode != CseConfig.LOADING_ANIM_NONE
                ) {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.indicator_offset_x),
                        description = stringResource(R.string.indicator_offset_x_desc),
                        value = config.indicatorOffsetX.toFloat(),
                        valueRange = CseConfig.OFFSET_MIN.toFloat()..CseConfig.OFFSET_MAX.toFloat(),
                        valueText = stringResource(R.string.offset_value, config.indicatorOffsetX),
                        enabled = enabled,
                        onValueChange = { v ->
                            val dp = v.roundToInt()
                            store.setIndicatorOffsetX(dp)
                            onConfigChange(config.copy(indicatorOffsetX = dp))
                        }
                    )
                }
                entry(
                    key = "indicator_offset_y",
                    visible = config.loadingAnimMode != CseConfig.LOADING_ANIM_NONE
                ) {
                    SliderWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.indicator_offset_y),
                        description = stringResource(R.string.indicator_offset_y_desc),
                        value = config.indicatorOffsetY.toFloat(),
                        valueRange = CseConfig.OFFSET_MIN.toFloat()..CseConfig.OFFSET_MAX.toFloat(),
                        valueText = stringResource(R.string.offset_value, config.indicatorOffsetY),
                        enabled = enabled,
                        onValueChange = { v ->
                            val dp = v.roundToInt()
                            store.setIndicatorOffsetY(dp)
                            onConfigChange(config.copy(indicatorOffsetY = dp))
                        }
                    )
                }
                entry(
                    key = "morph_color",
                    visible = config.loadingAnimMode != CseConfig.LOADING_ANIM_NONE
                ) {
                    ChoiceWidget(
                        iconRes = R.drawable.format_color_fill,
                        title = stringResource(R.string.morph_shape_color),
                        description = stringResource(R.string.morph_shape_color_desc),
                        selectedIndex = config.morphShapeColorType,
                        options = listOf(
                            stringResource(R.string.morph_color_monet),
                            stringResource(R.string.morph_color_icon)
                        ),
                        enabled = enabled,
                        onSelect = {
                            store.setMorphShapeColorType(it)
                            onConfigChange(config.copy(morphShapeColorType = it))
                        }
                    )
                }
            }
        )
    }
}
