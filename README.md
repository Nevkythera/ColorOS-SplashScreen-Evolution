# COS遮罩进化（ColorOS Splash Screen Evolution）

> Module ID：`com.Nevkythera.ColorOSSplashScreenEvolution`
> 当前版本：2.2.15（versionCode 553）

一个面向 ColorOS 的 **启动遮罩（SplashScreen）还原与自定义 Xposed 模块**。

ColorOS 会把应用启动画面改写成一张 XML 预览图，本模块将其还原为 Android 原生启动遮罩，并提供图标、背景、进出场动画的深度自定义能力。模块自带 Material 3 Expressive 与 COUI 17 两套界面主题，可跟随系统深浅色与莫奈动态取色。

本项目由 AI 辅助制作。虽能保证不包含人工输入的恶意代码，但无法保证 AI 产出的代码完全符合预期效果。

## 免责声明

- 本模块需要 **LSPosed（支持 libxposed API 102）** 与 **Root** 环境，作用域必须勾选 `com.android.systemui` 与「系统框架（android）」。
- 本项目仅在 ColorOS 16.1 设备（一加 Ace5 至尊版）上测试，其它机型与系统版本请自行测试。
- **风险提示**：请勿在未备份的主力机上贸然使用。因使用本模块导致的任何后果由使用者自负。
- 部分功能需重启系统界面（设置页右上角）或重启设备后生效。

## 主要功能

### 图标

- 绘制图标圆角、缩小图标（不缩小 / 缩小全部图标）
- 替换图标获取方式：改由系统包服务取图，可跟随主题图标包；应用自带 SplashScreen 动画时保留动画
- 忽略应用 SplashScreen 动画（让应用自带动画回落为系统原生大图标动画）
- 移除图标（隐藏启动遮罩上的全部图标，含底部品牌图）
- **Material 3 Expressive 几何形变加载动画**

### 背景

- 替换背景颜色：不替换 / Material You 动态取色 / 自定义颜色
- 颜色模式：浅色 / 暗色 / 跟随系统；自定义背景颜色（明、暗分别设置）
- **自定义背景媒体**：用 PNG 图片、GIF 动图或 MP4 视频作为启动遮罩背景
  - 内置裁切器：拖拽平移、双指缩放、90° 旋转
  - 不透明度可调；GIF / MP4 循环播放
  - GIF / MP4 采用「原样存储 + 裁切变换」方案，保留动画与视频播放

### 动画

- 退出动画效果：默认（Android 原生 ripple）/ 粒子扩散 / 粒子消散（实验性）
- 粒子参数：运动时长、持续时长等

### 附加功能

- 还原 AOSP 应用过渡动画（关闭 ColorOS 的连续转场覆盖），支持总闸与子项精细控制
- 热启动也适用启动遮罩（应用从后台恢复时同样显示启动遮罩，而非任务快照）（实验性）

### 界面与主题

- 双主题：**Material 3 Expressive（默认）** / **COUI 17（ColorOS 风格）**
- 深浅色模式：浅色 / 深色 / 跟随系统
- COUI 主题下可开启莫奈取色，从壁纸动态取色

### 应用配置

- 首次启动引导向导（隐私声明、权限检查、主题选择），可在「关于」页底部的「调试」卡片组重置
- 显示桌面图标（含四叶草备用图标，莫奈取色）
- 应用内语言切换（跟随系统 / 简体中文 / English）
- 重启菜单（重启系统界面 / 重启系统），所有页面顶栏可用
- 配置备份与恢复
- 自动检查更新（默认开，启动 App 时静默检查 GitHub 正式版）与独立的「检查更新」页（下载 / 安装 / 校验包名、版本号与签名证书）

### 关于

- 模块激活状态与框架信息、Root 管理器与版本检测
- 设备信息、鸣谢与开源地址
- 赞助（赞赏码，长按可保存到相册）

## 构建

```bash
# 需要 Android SDK（platform 36 / build-tools 36.0.0）与 JDK 17+
# 版本号在 app/build.gradle.kts 的 defaultConfig，
# 并需同步 app/src/main/resources/META-INF/xposed/module.prop

gradle :app:assembleRelease
```

## 参考与致谢

本项目为 **GPL-3.0** 许可。以下项目在思路、公式、界面或素材层面被参考：

| 项目 | 作者 | 用途 |
|---|---|---|
| [RestoreSplashScreen / 启动遮罩进化](https://github.com/GSWXXN/RestoreSplashScreen/tree/Compose) | GSWXXN | 启动遮罩 Hook 思路与灵感 |
| [ONextBox](https://github.com/MiToverG422/ONextBox/) | MiToverG422 | 界面与动画效果参考 |
| [MCGA](https://github.com/JiaGuZhuangZhi/MCGA) | JiaGuZhuangZhi | 设置界面与组件结构参考 |
| [Telegram](https://github.com/DrKLO/Telegram) | Telegram FZ-LLC | 实现粒子尘埃效果 |
| [Aghajari/ThanosEffect](https://github.com/Aghajari/ThanosEffect) | Amir Hossein Aghajari | 上述效果的复刻与参考 |

## 许可

[GPL-3.0](LICENSE)
