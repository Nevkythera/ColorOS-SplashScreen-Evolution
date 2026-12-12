package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Checkbox as CouiCheckbox
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 三个应用列表页（作用域 / 应用获取 / 强制显示）共用的数据与行组件。
 *
 * 这里只做归置，不改任何行为：COUI 走原生 Card / CouiCenteredBasicRow / CouiCheckbox，
 * M3E 走圆角行 + Checkbox。
 */

/**
 * 一条应用列表项。
 *
 * **不持有 icon**。设备上装了 800+ 应用（含系统应用），每个自适应图标
 * 内部都带好几张位图，一次性全部 `getApplicationIcon` 会直接 OOM ——
 * 表现就是「加载一会儿后 Activity 崩溃」。图标因此按行懒加载（见 AppRow）。
 */
internal data class AppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean
)

/**
 * 空态文案：COUI 用 COUI typography / color，M3E 保持原 typography / onSurfaceVariant。
 * 避免三个应用列表页各写一份主题分流。
 */
@Composable
internal fun ThemedScopeEmptyText() {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiText(
            text = stringResource(R.string.scope_no_apps),
            style = COUITheme.textStyles.bodyM,
            color = COUITheme.colorScheme.labelSecondary,
        )
    } else {
        Text(
            text = stringResource(R.string.scope_no_apps),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 内容区顶部与顶栏之间的留白。 */
internal val M3ePageTopGap = 8.dp

/** 应用行圆角：首/末行与按压态用大圆角，中间行用小圆角（与 SegmentedColumn 同值）。 */
internal val AppRowCornerRadius = 16.dp
internal val AppRowConnectionRadius = 5.dp

/**
 * 应用图标懒加载缓存（进程内单例）。
 *
 * 800+ 个自适应图标不可能常驻内存；但快速滚动时同一行的图标会被反复请求，
 * 所以用一个有字节上限的 LruCache 兜住最近可见的图标 —— 上滑回来看时命中缓存，
 * 无需再走一次 PackageManager。
 *
 * 按**字节**而不是条数计量：自适应图标体积差异极大（矢量图标几十 KB，
 * 位图图标可能上 MB），按条数封顶在极端图标集上仍可能吃掉上百 MB。
 */
internal object AppIconCache {
    private const val MAX_BYTES = 24 * 1024 * 1024 // 24MB

    private val cache = object : android.util.LruCache<String, Drawable>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Drawable): Int {
            val w = value.intrinsicWidth.coerceAtLeast(1)
            val h = value.intrinsicHeight.coerceAtLeast(1)
            // 粗估 ARGB_8888；自适应图标按最外层尺寸算，宁多勿少。
            return w * h * 4
        }
    }

    fun get(pkg: String): Drawable? = cache.get(pkg)

    fun put(pkg: String, d: Drawable) {
        cache.put(pkg, d)
    }
}

/**
 * 应用列表的单行（M3E 列表项观感：圆角行、无描边、选中态弱高亮）。
 *
 * 名称 / 包名都显式给 `onSurface` / `onSurfaceVariant`：深色模式下若不下发颜色，
 * 文字会保持黑色而不可见。
 *
 * 图标**按行懒加载**（一次性持有全部应用的 Drawable 会直接 OOM 导致 Activity 崩溃）。
 * 加载走 IO 线程，期间位置留空占位不塌行。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppRow(
    app: AppEntry,
    checked: Boolean,
    isFirst: Boolean = false,
    isLast: Boolean = false,
    // 由调用点（LazyItemScope）传入 Modifier.animateItem()，让勾选置顶的重排
    // 走连贯位移 + 淡入淡出，而不是瞬间跳变。必须作用在 item 的根容器上。
    modifier: Modifier = Modifier,
    // 自定义尾部标签；传非 null 时用徽标替代勾选框（单应用背景页用「默认/自定义」）。
    // 其余三个应用列表页不传，保持 COUI/M3E 原生勾选框行为不变。
    trailingBadge: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var icon by remember(app.packageName) { mutableStateOf(AppIconCache.get(app.packageName)) }

    // 首次进入（或缓存未命中）时异步取图标；用 packageName 做 key，
    // 列表复用节点换行时 key 变化会取消上一次协程，不会错位。
    LaunchedEffect(app.packageName) {
        if (icon == null) {
            icon = withContext(Dispatchers.IO) {
                AppIconCache.get(app.packageName) ?: try {
                    context.packageManager.getApplicationIcon(app.packageName).also {
                        AppIconCache.put(app.packageName, it)
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    // COUI 17：滚动容器内的控件全部换成 COUI 原生 ——
    //   · 行容器：COUI Card（squircle 超椭圆角 + COUI 卡片色 / 按压色）
    //   · 文字：CouiCenteredBasicRow 内部走 COUI headlineXS / bodyS + labelPrimary / Secondary
    //   · 勾选框：COUI Checkbox（COUI 17 形状 + fill 淡入 / 对勾描绘 AVD 动画）
    //   · 按压：BasicComponent 自带 couiTouchFeedback 材质形变
    // 三个应用列表页共用本行，一次覆盖。M3E 分支保持原样。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 1.dp),
            cornerRadius = CardDefaults.CornerRadius,
        ) {
            CouiCenteredBasicRow(
                title = app.label,
                summary = app.packageName,
                enabled = true,
                startAction = {
                    // 图标槽恒定 40dp：异步加载期间留空占位，避免整列文字来回平移。
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        icon?.let { d ->
                            AndroidView(
                                factory = { ctx -> ImageView(ctx) },
                                // 勾选变化 → 列表重排 → Compose 复用同一 AndroidView 节点但换了
                                // app，必须在这里同步重设图标，否则显示的还是上一行的图标。
                                update = { it.setImageDrawable(d) },
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }
                },
                endActions = {
                    if (trailingBadge != null) trailingBadge()
                    else CouiCheckbox(
                        state = if (checked) ToggleableState.On else ToggleableState.Off,
                        onClick = onClick,
                    )
                },
                onClick = onClick,
            )
        }
        return
    }

    // 与设置页卡片同步：surfaceBright 底 + 连接圆角 + 2dp 缝隙 + 按压圆角放大到 16dp。
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val topRadius by animateDpAsState(
        if (pressed) AppRowCornerRadius else if (isFirst) AppRowCornerRadius else AppRowConnectionRadius,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "scope_row_top_radius",
    )
    val bottomRadius by animateDpAsState(
        if (pressed) AppRowCornerRadius else if (isLast) AppRowCornerRadius else AppRowConnectionRadius,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "scope_row_bottom_radius",
    )
    val rowShape = RoundedCornerShape(topRadius, topRadius, bottomRadius, bottomRadius)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)   // 行间 2dp 缝隙（与 SegmentedColumn 一致）
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 图标槽**恒定占位**（40dp）：图标是异步加载的，若按 `icon != null` 决定
        // 是否渲染图标，加载完成前后行的左边缘会来回平移 54dp，快速滚动时整列
        // 文字 visibly 抖动。这里让槽位恒在、图标就位后再填进去。
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            icon?.let { d ->
                AndroidView(
                    factory = { ctx -> ImageView(ctx) },
                    // 勾选变化 → 列表重排 → Compose 复用同一 AndroidView 节点但换了
                    // app，必须在这里同步重设图标，否则显示的还是上一行的图标。
                    update = { it.setImageDrawable(d) },
                    modifier = Modifier.size(40.dp)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // COUI 分支已在上方提前 return；此处只剩 M3E 尾部内容。
        if (trailingBadge != null) trailingBadge()
        else Checkbox(
            checked = checked,
            onCheckedChange = { onClick() }
        )
    }
}

/**
 * 单应用背景列表行的状态徽标：已自定义显示「自定义」实色块，未设置显示「默认」描边块。
 * COUI 用官方 label 色 / 材质描边口径，M3E 用 primary / outline 口径，两套主题都带背景色块。
 */
@Composable
internal fun PerAppBgStatusBadge(customized: Boolean) {
    val label = stringResource(
        if (customized) R.string.per_app_bg_status_custom else R.string.per_app_bg_status_default
    )
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        io.github.suqi8.coui.kmp.basic.Text(
            text = label,
            color = if (customized) COUITheme.colorScheme.onPrimary else COUITheme.colorScheme.labelSecondary,
            style = COUITheme.textStyles.bodyS,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (customized) COUITheme.colorScheme.primary
                    else COUITheme.colorScheme.labelSecondary.copy(alpha = 0.12f)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    } else {
        Text(
            text = label,
            color = if (customized) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (customized) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
