# LyricBar（状态栏歌词兜底方案 · 感知层 v1）

无需 root、不解 BL 的状态栏歌词应用：悬浮窗歌词条 + 感知层
（通知监听 + MediaSession 会话枚举）+ 前台服务保活 + 设置页。

当前阶段：只做感知层与悬浮窗骨架。解析层（内嵌标签/.lrc/在线歌词/
通知栏歌词消费）、歌词渲染（Lyricon LyricPlayerView 接入）后续再接，
接口已预留（`LyricRenderer`）。

## 构建

需要 Android SDK（含 platform android-34）与 JDK 17+：

```bat
set ANDROID_HOME=C:\path\to\android-sdk
gradlew.bat :app:assembleDebug
```

JVM 单元测试：

```bat
gradlew.bat :app:testDebugUnitTest
```

## 架构（感知层）

- `LyricNotificationListener`（NotificationListenerService）：通知访问是
  前置权限；未授权时感知层不工作并在 App 内明确提示。附带两件事的骨架：
  读播放器通知标题/歌手做交叉验证；通知正文若带当前行歌词可作保底
  数据源（只留接口，不消费）。
- `SessionWatcher`：MediaSessionManager 会话枚举；未授权返回空。
- `OverlayWindow`：状态栏下沿歌词条骨架，触摸穿透、固定白字加底衬；
  锁屏行为见 `LockScreenPolicy`（ROM 拒绝自动隐藏，不报错不残留）。
- `LyricPerceptionService`：前台服务 + 静音最小化通知（IMPORTANCE_LOW，
  无角标，停服移除）；`foregroundServiceType=specialUse`。
  暂停撤窗不停服务；无活跃播放 30 分钟停服务（`ServiceLifecycle`），
  恢复播放时先显窗再起服务（`PlaybackResumer`，顺序写死）。
- `SettingsActivity`：含「锁屏显示歌词」开关（默认开启，持久化）。
- `PositionTracker`：MediaController 位置 + SystemClock 本地插值，
  每秒对表、漂移超 500ms 纠；切歌/seek/播放暂停切换立即重取。
  duration 恒为 0，任何地方不用时长做匹配或进度（见 `SongIdentity`）。

## 不做的事（v1）

解析层全部、插件加载器、翻译罗马音 UI、椒盐播放器支持、真机调试。
不碰 root/LSPosed/SystemUI；不含任何歌词插件文件。
