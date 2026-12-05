# AGENTS.md

文库 EPUB 工坊（`app-wenku8-epub`）的智能体工作说明。本文件记录项目约定、构建验证方式和远程同步流程，任何自动化代理在修改仓库前都应先阅读。用中文输出

## 1. 项目概况

一个把 wenku8 公开轻小说整理为 EPUB 的应用，包含两套实现：

- `public/` + `src/`：本机单用户 Web 版本（Express + 原生前端）
- `android/`：独立的原生 Android 版本（Kotlin + Jetpack Compose + MiuiX）
- `rust/epub-core/`：EPUB 结构解析的 Rust 核心（编译为 Android JNI 的 `libepub_core.so`）
- `data/`、`output/`：Web 版运行时的书目数据与 EPUB 产物目录（已 gitignore）

当前主要发版对象是 **Android 原生应用**。Android 版本不需要 Node.js 服务，WebView 仅用于 wenku8 登录。

当前版本：`0.19.0-alpha05`（versionCode 30，见 `android/app/build.gradle.kts`，以该文件为准）
发布节奏：0.18.x 为**预发布**（prerelease，标签带 `-alphaNN`），功能收敛后再转正式版。
包名：`com.example.hyperreader`（由 `com.wenku8.epubstudio` 于 0.9.0 重命名，非原地改名，升级需数据迁移）

仓库地址：`https://github.com/Gan332/app-wenku8-epub`

## 2. 技术栈

### Android

- Kotlin
- Jetpack Compose
- MiuiX `v0.9.5-rc04`（依赖坐标 `top.yukonga.miuix.kmp:miuix-ui` + `miuix-core` + `miuix-icons-symbol` + `miuix-preference`）
- ~~Material3~~（0.9.3 起全量移除，界面统一 MiuiX，material 依赖已从构建中断开）
- OkHttp
- Jsoup
- DataStore Preferences
- AndroidX Security Crypto（Keystore 加密 Cookie）
- AGP 9.5.3 / Kotlin 2.5.0 / Gradle 9.9.2 / Compose Multiplatform 1.13.0
- Compile SDK 37.2（minor 2，MiuiX 0.9.5 要求）/ Target SDK 36 / Min SDK 26
- JDK 21

### 0.9.x 升级踩过的坑（务必先读）

1. **Maven 坐标在 0.9.0 变了**。旧坐标 `top.yukonga.miuix.kmp:miuix` 在 Maven Central 上止于
   `0.8.8`，0.9.x 只发布在新坐标 `miuix-ui` / `miuix-core`（`miuix-icons` / `miuix-icons-symbol` 同版本序列）。
2. **`platforms;android-37` 这个包不存在**。SDK 37 起平台包强制带小版本号，基础包是
   `platforms;android-37.0`（`source.properties` 里 `ApiLevel=37.0`、`IsBaseSdk=true`，
   安装目录 `android-37.0/`）。`build-tools` 对应 `build-tools;37.0.0`。
   MiuiX 0.9.5-rc02 起 AAR 要求 **`minCompileMinorSdk=2`**，rc04 沿用，必须装 `platforms;android-37.2`，
   `compileSdk` 用新 DSL `compileSdk { version = release(37) { minorApiLevel = 2 } }`。
3. **MiuiX 0.9.5-rc02 起的 AAR 强制 `compileSdk >= 37`（minor 2）**，`targetSdk` 可以保持 36。
4. **AGP 9.5.2 强制 Gradle >= 9.9.x**。`gradle-wrapper.properties` 和 workflow 里的
   `gradle/actions/setup-gradle` 的 `gradle-version` **两处必须一致**，只改一处会在
   `com.android.internal.version-check` 挂掉。
5. **`kmp.extra` 包已整体删除**，`SuperDialog` → `top.yukonga.miuix.kmp.overlay.OverlayDialog`。
6. 0.9.4 中 **`TextStyles`（14 个字段）、`ThemeController`、`ColorSchemeMode`、`MiuixTheme`
   签名均未变化**，主题层代码不需要为升级而改。
7. **rc04 起图标改用可变字重符号集**：`miuix-icons` 换为 `miuix-icons-symbol`，
   `MiuixIcons.X`（`icon.extended`）已移除，改为 `MiuixIcons.Symbol.X` +
   `Icon(painter = rememberSymbolPainter(...))`；`Close` 在符号集中叫 `Close1`。
   `rememberLayerBackdrop(backgroundColor = surface)` 把底色的绘制并进离屏录制，
   不要再在 block 里手写 `drawRect(surfaceColor)`。


### 数据源

- Wenku8 是唯一注册的数据源
- 通过 `NovelDataSource` 抽象，后续可扩展
- 探索页参考 LightNovelReader 的 `ExplorePageProvider` 思路
- 源站编码为 GBK/GB18030，解析前必须正确解码
- 请求有全局限流、HTTP 429 `Retry-After` 和退避重试

## 3. 目录结构

```text
rust/epub-core/               Rust EPUB 结构解析 → libepub_core.so（JNI 快路径，见 §4.10）

android/app/src/main/java/com/example/hyperreader/
├── Wenku8Application.kt         依赖容器：设置、书架、统计、数据源、任务
├── auth/                        wenku8 登录 WebView（LoginActivity）
├── core/                        URL 白名单、HTTP、Cookie、解析、书目索引、探索数据源
├── data/                        DataStore：设置、书架、阅读统计
├── epub/                        EPUB 3 + NCX 打包
├── file/                        EPUB 保存、分享、字体导入
├── http/                        全局限流 HttpRateLimiter
├── model/                       业务模型（Book、Chapter、BookshelfEntry 等）
├── reader/                      EPUB 解析、阅读器宿主（XyReader/OnlineReader）、数据桥、进度
├── service/                     导出任务队列、前台进度通知
├── settings/                    设置模型与 DataStore 仓储、配置导入导出
└── ui/                          Compose 页面、ViewModel、封面缓存（ui/cover/）

android/app/src/main/java/com/xyreader/     ← xy-reader 阅读器（保留上游包名，见 §4.8）
├── core/                        契约与配置：PageSource/Chapter、ReaderPrefs、ArchiveFactory、ReaderGraph
├── archive/                     页面源：NovelPageSource（排版引擎）、各压缩包/PDF/MOBI 页面源
├── reader/                      ReaderScreen（阅读界面）、ReaderViewModel、PageZoom
└── ui/                          ReaderConfigScreen、NovelSpacingControls、Common

android/app/src/main/java/io/nightfish/lightnovelreader/api/   ← LNR 书源抽象（见 §4.5.1）
├── web/                         书源契约、注册表、探索页/搜索提供者与过滤器
├── book/ explore/ content/      书本/章节模型、内容组件、探索页模型
└── identifier/ serializer/ xml/ text/ image/ util/ error/ plugin/
```

入口：Manifest 声明的启动 Activity 是 `.MainActivity`，但它**不是独立文件**，类定义在
`ui/StudioApp.kt`（`proguard-rules.pro` 的 keep 规则也指向它）。找入口别搜 `MainActivity.kt`。

页面：**书架**（含书籍操作二级菜单）、**探索**（书籍详情全屏页）、**设置**（二级：主题与外观/阅读器设置/阅读统计/书目缓存/关于）。0.17.0 起**导出**不再是一级入口，而是书架卡片菜单里的次级动作，其向导是全屏覆盖层（`StudioUiState.exportStep != null`）。

## 4. 关键设计约束

### 4.1 主题统一

首页和阅读器必须共用 `ui/AppMiuixTheme.kt`，禁止在阅读器里硬编码 `ThemeController` 或 `ColorSchemeMode`。

- 主题模式、动态色、强调色来自 DataStore
- MiSans 字体通过 `AppMiuixTheme` 统一注入
- 阅读正文背景可独立自定义，但控件、BottomSheet、工具栏跟随应用主题

### 4.2 安全与源站边界

- 只允许 wenku8.net / wenku8.cc / wenku8.com，以及独立书源哔哩轻小说的
  `linovelib.com` / `bilinovel.net` / `bilinovel.com`（含子域，见 §4.14）
- **图片专用白名单**（0.19.0）：图片下载额外放行站点自有图床 `img.wenku8.com` / `pic.wenku8.com` /
  `pic.777743.xyz`（`Wenku8Url.isAllowedImageHost` / `assertAllowedImage`）。它**只作用于图片请求**，
  页面、接口、会话链路一律仍只用上面三个域（`assertAllowed` 不变）
- 阻止本机和内网地址，重定向后重新校验
- Cookie 使用 Keystore 加密保存，过期需清理
- EPUB 解析必须限制解压大小、条目大小，并拒绝路径穿越


**会话链路**（合规路径，依据 §4.5.3 第2 条）：只携带 `Wenku8SessionStore` 里
**用户本人**的会话 Cookie，经 `Wenku8HttpClient` 访问（限流/退避不变），实现分别在
`core/Wenku8SearchProvider`（搜索页）、`core/ExploreRepository`（榜单/标签）。
返回登录页即清会话并提示重新登录，

三条链路都用 `core/Wenku8SessionStore.kt` 里的 `SessionGate`（`hasSession` / `clear`）
拿会话，而不是直接依赖实现类——实现类要 Context + Keystore，JVM 单测里构造会 `Stub!`。

搜索页的分页口径（0.15.0 起）：请求带 `page=`（从 1 开始），**页码以请求参数为准**，
`em#pagestats` 只用于推断总页数（认 `2/5`、`共5页`），否则退回「下一页」锚点；
请求序号（`StudioViewModel.searchRequestId`）保证旧响应不覆盖新结果。

免登录抓取（上表白名单）由 `CatalogCrawler` / `CatalogRepository` 负责，必须使用
**独立的无会话 Cookie 客户端**，即使设备存在登录态也不得携带 `jieqiUserInfo` / `PHPSESSID`；
与会话链路分开，两条链路不要混用。

唯一例外是 Cloudflare 的 `cf_clearance`（人机验证通过凭证，**不是账号凭据**）：
用户在验证窗口亲手通过后，公开链路必须能带上它，否则验证对公开页无效（见 §4.2.1）。
它由 `Wenku8SessionStore.clearanceCookieJar()` 单独承载——只发这一枚，且只发往 wenku8 域名。

用户可自行为公开页配置**第三方中继**（见 §4.11）；那是传输路径的可选替换，
**不改变本节的端点白名单，也不新增任何接口**。

### 4.2.1 客户端协议与 403 口径（0.18.0）

**客户端口径（对齐 LNR `Wenku8Api`，0.18.0）**：
- **HTTP/2 优先**（ALPN 协商，回落 HTTP/1.1）、**TLS 1.3 优先**（回落 1.2），在`core/Wenku8NetProtocols.kt` 声明并由 `NetProtocolsTest` 锁定；
- 请求头是**完整导航头组**（`Sec-Fetch-Dest: document` / `Sec-Fetch-Mode: navigate` / `Sec-Fetch-Site` / `Sec-Fetch-User`、`Upgrade-Insecure-Requests`、`Accept: …image/avif,image/webp`），
  图片请求用独立的 `image` 语义头组（`Wenku8NetProtocols.imageHeaders`），不冒用 `document`；
- **`Accept-Encoding` 必须显式声明 `gzip, deflate`**（2026-11 实测的关键判据）。OkHttp 默认只发
  `Accept-Encoding: gzip`，Cloudflare 会据此把客户端判成脚本并下发 managed challenge
  （`Cf-Mitigated: challenge` + `Just a moment...`）。显式声明会关闭 OkHttp 的透明解压，
  因此 `Wenku8HttpClient` 按 `Content-Encoding` 自行解压（`decodeHttpContent`）；
  **不要声明 `br`/`zstd`**：OkHttp 解不开，而服务端会真的返回该编码；
- **User-Agent 使用标准浏览器 UA**（与平台一致的 Android Chrome 形态）——但 UA **不用于**绕过任何访问控制，登录墙与验证页照旧按§4.2 处理；
- **编码**：源站声明 gbk/gb2312 但实际输出 GB18030，一律按 **GB18030** 解码（`Wenku8Encoding`，LNR issue #485）；
- **直连入口轮换**：`.net → .cc`，遇到 CF 拦截或 TLS 证书异常换一个边缘入口重试一次
  （`Wenku8Endpoint.rotateHost`），两个都试过则原样抛出，避免把全部镜像打进风控。
  **起始入口**可在「设置 → 网络 → 直连入口」里选
  （`DirectEntry` / `Wenku8Endpoint.applyPreferredHost`，默认 `.net`）——只影响第一次请求打哪个镜像，
  规范 URL、书架与 EPUB 内链永远是 `www.wenku8.net`；
  `wenku8.com` **不再是入口**：该域 2026 年起已停放（DNS `47.243.247.59`、证书 `CN=s1.n9z.net`），
  请求必然报 `Hostname www.wenku8.com not verified`，白名单里仅为兼容历史链接保留；
- **图片域不参与任何改写**：入口轮换（`rewire`）与中继（`toRelayUrl`）只改写**入口域**
  （`Wenku8Url.isEntryHost`）。改到图片 CDN 的 host 上会让请求落到主站并不存在的
  `/image/…`（实测 404），封面与插图会静默消失。

**403 排查口径**（2026-11 实测，推翻 0.18.0「与 UA/Referer 无关、波动、只能换网络」的旧结论）：

- 决定项是 **`Accept-Encoding`**。浏览器发 `gzip, deflate, br, zstd`；OkHttp 默认只发 `gzip`。
  同一网络、同一组头，逐个替换其它变量（UA / Sec-Fetch / 客户端提示 / Cookie / HTTP 版本 /
  TLS 栈 / IPv4 / IPv6 / Referer）**都 200**；只把 `Accept-Encoding` 改成单纯 `gzip`，
  立刻 `403 Cf-Mitigated: challenge`；改成 `gzip, deflate` 即 200（服务端选 gzip）。
  这就是「浏览器能过、App 不能」的真正原因，与 TLS 指纹、HTTP/2 无关。
- 因此修复在客户端本身：`Wenku8NetProtocols.headers()` 声明 `gzip, deflate`，
  `Wenku8HttpClient` 自行解压。`cf_clearance` 仍保留（部分网络仍会挑战），但不再是主路径。
- 挑战页仍按 `UPSTREAM_CHALLENGE` 归类（`Wenku8Parser.looksLikeChallenge()`，含 gzip 解码）；
  验证窗口只从「设置 → 网络 → 浏览器验证」与在线阅读错误页按钮主动打开，不自动弹窗。
- 图域`img.wenku8.com` 走 nginx、不经 Cloudflare，**不受影响**（封面/插图链路正常）；
  插图在 2026 年迁到新图床 `pic.777743.xyz`（同样不经 CF），按 §4.2 的图片白名单放行；
  页面给的图片常是相对路径或明文 http，解析出口必须走 `Wenku8Url.normalizeImage`
  （相对 `/image/…` → `img.wenku8.com`、`/pictures/…` → `pic.wenku8.com`、http → https）；
- `wenku8.com` 镜像已停放（证书 `CN=s1.n9z.net`，TLS 主机名不匹配），白名单里留着但**不要请求**。

应用侧无需为 403 改解析逻辑：`Wenku8Parser.looksLikeChallenge()` 会转成 `UPSTREAM_CHALLENGE`。
遇到该错误时**不自动弹窗**（403 是常态策略，不是需要点击的挑战，自动打断无意义）；
验证入口只在「设置 → 网络 → 浏览器验证」与在线阅读的错误页按钮里，由用户主动打开。
注意登录页 WebView 必须用 `Wenku8NetProtocols.USER_AGENT`（早先版本用的是 App 自家 UA，
会被当可疑客户端拦下）。

**为什么 WebView 能过而 OkHttp 不能（2026-11 修正）**：不是「WebView 能执行 JS 所以被放行」——
而是浏览器与 OkHttp 在 `Accept-Encoding` 上不同（见上）。WebView 本来就发完整浏览器编码列表，
OkHttp 现在显式发 `gzip, deflate`，公开页不再需要先做验证。
`cf_clearance` 作为兜底保留：按 host 存在 `Wenku8SessionStore`，只发给 wenku8 域名，
但 **不要假定它一定有效**——实测在部分网络下，用它拿到的 token 回放到 OkHttp 仍然被挑战
（token 与验证时的会话/握手也有关）。凭证失效时客户端会自动挂起重试、必要时提示重新验证；
仍不行则用自建中继（§4.13）。

凭证还**与入口域名绑定**：`Wenku8SessionStore` 按 host 分开存（键 `cf_clearance@www.wenku8.cc`），
验证窗口打在当前直连入口（`Wenku8Endpoint.directRewire`，忽略中继）上，通过后把该入口钉住；
换镜像后需要重新验证一次，不能把 `.net` 的 token 回放到 `.cc`。

### 4.3 状态与持久化

- 设置、书架、阅读统计、阅读进度均使用 DataStore，不引入 Room
- `preferencesDataStore(name = "wenku8_settings")` 全项目只有一个实例，位于 `data/AppDataStore.kt`
- 阅读统计只在阅读器前台 `onStart` 到 `onStop` 之间累计，单次最长 30 分钟
- 书架条目按 `id`/`bookId` 去重
- 书架标签存在 `BookshelfEntry.tags`，规范化统一走 `model/ShelfTags.kt`
  （去 `#`、合并空白、大小写不敏感去重、单本最多 8 个且每个 16 字）；
  标签筛选只影响列表呈现，不改变排序、分组与置顶
- 阅读统计的 `recentSessions` 只保留最近 200 条（`MAX_RECENT_READING_SESSIONS`），
  仅用于统计页「最近阅读」；旧版 JSON 缺字段时按默认值解码，不要写迁移代码

### 4.4 Compose 约定

- 按钮最小触摸区域 48dp（用 `UiDimens.touchMin`，**不要**写裸 `48.dp`）
- **尺寸令牌**（0.18.0）：控件高度、页面边距、字号一律取 `ui/UiDimens.kt` 的令牌
  （`touchMin` / `rowMin`、`spaceXXS…spaceXL`、`captionSmall…display`、`MOTION_*`）；
  只有装饰性小值（进度圈直径、圆角等）允许直接写数值
- **阅读器另有一份令牌**：`com/xyreader/core/ReaderDimens.kt`。因为 `com.xyreader`
  不得反向依赖宿主（§4.8 第 1 条），它不能 import `UiDimens`，数值必须与 `UiDimens`
  逐项一致；`DesignTokenTest` 同时锁定「两处数值相等」与「阅读器界面不出现裸 `dp`/`sp`」
- **动效**（0.18.0）：统一用 `ui/Motion.kt`（交错入场/按压/展开/shimmer），
  时长经 `Motion.duration()` 换算，**必须尊重系统「移除动画」**（`ANIMATOR_DURATION_SCALE=0` 时归零）；
  长列表交错延迟只对前 `Motion.STAGGER_VISIBLE_LIMIT` 项累加，否则靠后的项会等几秒才出现
  （阅读器侧同源实现是 `com/xyreader/core/ReaderMotion.kt`，独立声明的原因同 `ReaderDimens`）
  **所有 `tween(...)` 的时长都不得写裸常量**：包括 `animateItem()` 的 spec，
  默认 spring 同样不行——它不响应系统动画缩放
- **入场动画必须真的会播**：`animateFloatAsState(targetValue=…)` 首次组合时初值即终值，
  进场动画等于没做；需要入场动画时用 `Animatable` + `LaunchedEffect`，
  或 `AnimatedVisibility(visibleState = remember { MutableTransitionState(false).apply { targetState = true } })`
- **状态呈现**（0.19.0）：加载中用 `ui/StateBlocks.kt` 的 `LoadingBlock`（转圈 + 可选说明），
  空态用 `EmptyState`（标题 + 可选说明 + 可选动作）；骨架用 `ShimmerLine`（整行）或
  `ShimmerBlock`（封面等非整行占位）。**骨架尺寸必须与真实内容一致**，否则数据到达时
  内容整屏跳位；同一屏不要同时出现骨架与转圈两套加载指示
- 长列表使用 `LazyColumn`，不要一次性构建全部条目
- 读图/解析类操作放 `Dispatchers.IO`
- MiuX 组件**唯一**：0.9.3 起 material/material3/material-icons 全量移除，
  有单测 `mainSourcesUseNoMaterialComponents` 守卫，源码出现 material 引用直接失败
- 主题色从 `MiuixTheme.colorScheme` 获取，不要写死颜色
- **系统栏跟随应用主题**（0.19.0）：`enableEdgeToEdge()` 默认只按**系统**深色模式决定
  状态栏/导航栏图标与底部手势小白条的明暗，而应用主题可独立于系统（浅色/深色/Monet）。
  主界面与 Cloudflare 验证窗口必须在 `AppMiuixTheme` 内调用 `ui/SystemBars.kt` 的
  `SyncSystemBars()`，由 `MiuixTheme.colorScheme.surface` 决定图标明暗，并直接设置
  `window.isNavigationBarContrastEnforced = false`（API 29+），去掉 3 键导航自动加的灰白底衬。
  根 `Scaffold` 用 `containerColor = MiuixTheme.colorScheme.surface`（不能透明），
  否则底栏槽位与系统手势区会露出窗口背景色，形成一条与页面不同的色带。
  阅读器是例外：`com.xyreader` 不得依赖宿主，由 `ReaderPagerArea` 按阅读背景
  `bgColor.luminance()` 同步手势条明暗（纯白/护眼黄 → 深色图标），`ReaderWindow`
  同样关闭对比度底衬——**不要**改成固定的 `SystemBarStyle.dark` 一了百了。

### 4.4.1 页面外框：页名与返回只有一个来源（0.19.0-alpha05）

`ui/PageChrome.kt` 的三个纯函数是**唯一**决策点，顶栏标题、返回图标按钮、系统返回键、
底部导航显隐全部从它读：

| 函数 | 作用 |
| --- | --- |
| `shellPage()` | 当前显示哪一层（同作者 > 详情 > 探索展开页 > 导出记录 > 搜索 > 书签 > 导出向导 > 主导航） |
| `chromeTitle()` | 顶栏页名 |
| `upTarget()` | 返回键/返回图标该关哪一层；`NONE` = 不拦截，交回系统退出 |

硬约束：

1. **页名只由顶栏给**。页内**不得**再画一遍同名大标题（书架/阅读/探索/搜索曾经的
   `fontSize = UiDimens.display` + 同名文字），否则同一屏两个标题且白占一行高度。
   守卫：`DesignTokenTest.pageTitlesAreOnlyRenderedByTheTopBar`。
2. **返回只走 `navigateUp(upTarget)`**。禁止再写页内「‹ 返回」文字按钮；
   新增覆盖页时必须同时接进 `shellPage()`/`upTarget()`/`chromeTitle()` 三处，
   `PageChromeTest` 会卡住遗漏的层级（标题为空或返回为 `NONE` 即失败）。
   守卫：`DesignTokenTest.settingsSubPagesHaveNoInlineBackButton`。
3. **主导航上必须 `NONE`**：`BackHandler(enabled = upTarget != NONE)`，否则返回键彻底失效。
4. **导出向导的返回是逐级后退**：`PACKAGING` 退回 `CHAPTERS`（已选章节不丢），
   其余步骤才 `closeExport()`。
5. **`SettingsScreen` 里不要再接自己的 `BackHandler`**：根 `StudioApp` 已统一处理，
   两处都接会互相抢先、首层按下就弹两层。

### 4.5 探索页（0.14.0 自动获取；LNR 复刻：三标签页）

0.7.0–0.13.0 探索页是**被动触发**的；0.14.0 起改为**自动获取**。当前信息架构按 LNR
复刻为**三个标签页**，且**没有登录墙**：

- **首页**：站点主页 `#centers` 的 3 个推荐块（`Wenku8Parser.parseHomeBlocks`）；
  主页被 403/登录墙拦截或解析为空时，回落到公开年度榜前 3 行（`ExploreFeed.homeFallbackRows()`）
- **全部**：公开年度精选（当前年往前 5 年）+ 月度新书（当前月往前 3 月）+
  四类 `toplist.php` 榜单（热门/动画化/今日更新/新书一览）
- **分类**：官方 `tags.php` 标签（登录后）与本地书目索引标签合并后，最多 49 行
- 每行横向滑动书卡，行标题右侧箭头进入**全屏展开页**（纵向书卡列表）；
  年/月榜不翻页，榜单/标签行支持继续翻页与本地筛选
- 探索页的搜索入口在**顶栏**（`StudioApp` 的 tab action），页内不画大标题与搜索按钮
- **未登录不弹登录墙**：`requiresSession` 的行（toplist）由 `ExploreState.visibleRows`
  直接隐藏；公开年/月榜、首页兜底与本地标签始终可用，单行失败只影响本行

数据链路：

- 分区与行定义由 `ExploreFeed.sections()` 生成；`Wenku8BookSource.exploreSectionSource`
  （`ExploreSectionSource`）与 LNR 的 `ExplorePageProvider` 共用同一实现
- 公开年/月榜与首页必须走**无会话**的 `ExplorePublicSource` / `Wenku8HttpClient`，
  即使设备已登录也不得携带 `jieqiUserInfo` / `PHPSESSID`；
  解析用 `Wenku8Parser.parsePublicCards` / `parseHomeBlocks`（公开页页眉自带登录表单，
  不能按 HTML 判登录墙，只看最终落地 URL）
- `toplist.php` / `tags.php` 仅在用户已登录时走**本人会话**的 `Wenku8DataSource`；
  未登录时 top 行隐藏、分类退化为本地索引标签
- 行 URL 在请求前经 `ExploreFeedRow.resolveUrl()` 按当前 `publicBase()` 重新生成：
  用户切换第三方中继后立即生效，图片 CDN 仍直连（中继白名单不含 `/image/`）
- 进入探索页即自动抓取当前标签页，并把缺作者/封面的书逐本走 `articleinfo.php` 补全；
  全局预算 `StudioViewModel.EXPLORE_AUTO_FETCH_LIMIT = 20`（全局限流 1 秒/请求），
  连续失败 `EXPLORE_PUBLIC_FAILURE_STREAK = 3` 即停止本轮，已补结果写入
  `ExploreCardCache` 跨轮保留
- 两阶段落地：**页面阶段**逐行请求、每行返回就写入状态；**卡片阶段**在全部行拿到 ID 后
  统一补全，补一本就刷新包含它的行

仍然生效的边界：

- 所有请求必须走 `Wenku8HttpClient`（全局限流 + 429 退避 + 重定向复校验），
- 书源契约里的搜索仍走**本地书目索引**；站内 `search.php` 搜索在搜索页走会话链路。
  未登录时搜索页自动回落到本地索引（不再弹登录墙），登录后才搜索站内全量（见 §4.5.3 第 2 条）
- `CatalogRepository.expandAuthor` 仍只在用户显式点击时调用

### 4.5.1 书源体系（0.14.0 起）

LNR 的书源抽象在 `io.nightfish.lightnovelreader.api`（102 文件），本工程的实现是
`core/Wenku8BookSource.kt`：

- `Wenku8BookSource` 实现 `WebBookDataSource`，取数一律走 `Wenku8HttpClient` +
  `Wenku8SessionStore`（用户自己的会话 Cookie），**不沿用上游的 `defaultplugin/wenku8`**
  ——上游那份硬编码了作者账号 Cookie 且用 Ktor 绕过限流，理由见 `THIRD_PARTY_NOTICES.md`
- 装配在 `Wenku8Application.bookSource`；探索页/详情页从这里取数
- 探索提供者 `Wenku8ExplorePageProvider` 同时实现 LNR `ExplorePageProvider` 与本工程的
  `ExploreSectionSource`；公开榜取数走注入的无会话 `ExplorePublicSource`，
  **不**复用书源的会话客户端
- `permits` 压到 2：节奏由 `HttpRateLimiter` 决定，放大并发只会让请求排队

### 4.5.2 标签浏览（0.14.0 起；LNR 分类页）

分类标签页把标签渲染成**多行**（每行一个标签的横向书卡），标签两路合并、官方在前
（`StudioViewModel.mergedTags`）：

- **官方标签**（登录后）：`tags.php` 首页的标签锚点，由 `Wenku8DataSource.officialTags()`
  用**用户本人会话**抓取，`Wenku8Parser.parseTagList` 按 GBK 解码 `t` 参数；
  冷启动已有会话与登录返回（`refreshSession`）时各拉一次，失败静默
- **本地索引标签**（始终）：已抓 `articleinfo.php` 的「作品Tags」由 `CatalogIndex.tagIndex`
  聚合（`CatalogRepository.tagList()` / `searchTag()`），未登录时的唯一来源，断网可用
- 分类页行定义：`ExploreFeed.tagRows(tags)` 去空白、去重、最多 49 行；
  已登录时每行取 `tags.php?t=X` 第 1 页（`Wenku8DataSource.tagPage`），
  未登录时用本地索引 `tagLookup(tag)` 兜底；单行失败不阻塞其它行
- 展开某一行后可按页追加（`ExploreRowPage.hasNext`），并做本地筛选；
  旧的 `selectTag` 状态只在其它入口复用，不再是探索页的主界面



### 4.6 探索详情 ≠ 导出向导（0.11.0 起；0.17.0 起导出改为二级页）

「看一眼书」和「导出这本书」是两条**互不相干**的链路，不要互相调用：

| | 探索详情（含书架书详情） | 导出向导 |
| --- | --- | --- |
| 入口 | 探索页点书 / 书架卡片菜单「查看详情」 | 书架卡片菜单「导出 EPUB」 |
| 数据 | `ExploreDetailRepository`（`articleinfo.php` + 目录页） | `ExportJobManager.parseSource` → `resolveForExport()` |
| 节奏 | `Wenku8HttpClient.fetchTextInteractive()` | `Mode.BATCH`（默认） |
| 状态 | `StudioUiState.exploreDetail*` | `StudioUiState.exportStep` + `book` / `index` / `selectedIds` |
| 产物 | `ExploreBookDetail`（展示用） | `Book` + `BookIndex`（选章导出） |

硬约束：

- 探索详情**不得**调用 `resolveForExport()`，也**不得**改动 `book` / `index` / `exportStep`
- 导出向导**不得**在解析前假定有详情数据；解析成功即默认全选并进入选章节
- 探索详情走 `Wenku8HttpClient.fetchTextInteractive()`，批量路径继续用 `fetchText()`
- 详情页目录页失败可降级（`ExploreBookDetail.indexError` 非空、`chapters` 为空），
  不得因此整页报错
- `HttpRateLimiter.Mode.INTERACTIVE` 只是「允许突刺」，**不降低批量节奏**：
  6 秒滑动窗口内最多 6 次，超限自动退回 1 秒/请求

### 4.6.1 阅读优先（0.17.0 起）

信息架构的第一原则：**读者打开应用是为了读，不是为了导出**。为此定下几条硬约束：

1. 底部导航**只有四项**（阅读 / 书架 / 探索 / 设置，0.19.0 起对齐 LNR `MainDestination`）；
   任何**导出**入口都不得回到一级导航——它只在书架卡片菜单与探索详情里。
   「阅读」是新增的默认首屏，不属于导出类入口，加它不违反本条的立法意图。
   新增功能时不要为了“放得下”而给导出一个 tab。
2. **点书即读**：书架卡片主体点击 = 打开阅读器（本地 EPUB → `XyReaderActivity`，
   远程书 → `onlineReaderIntent`，并 `markShelfRead`）。详情与导出是卡片「更多」菜单里的条目。
3. **详情只有一个实现**：书架书与探索书共用 `ExploreDetailScreen` + `ExploreDetailRepository`；
   不允许再写第二套详情 UI（0.17.0 已删掉 `BookDetailScreen`）。
4. **导出向导是覆盖层**：`StudioUiState.exportStep != null` 时全屏接管（`StudioUiState.exportStep`
   为 null 表示不在向导里）；状态迁移集中在纯函数 `ExportWizard`，便于单测。
5. **导出记录跟着导出走**：独立成页，入口在设置 → 概览与通知栏路由，不占书架页顶部。
6. 解析逻辑（`ExportJobManager`）与阅读解耦：阅读走 `OnlineReaderActivity` 自己的目录预取与分页源，
   不经过 `parseSource()` / `resolveForExport()`。

### 4.7 封面加载

自研 `ui/cover/CoverRepository`，**不引入 Coil/Glide**：第三方图片库会自建
OkHttp 客户端，从而绕过 `Wenku8HttpClient` 的全局 1 秒限流与 429 退避。

- 内存 LruCache + 磁盘 `cacheDir/covers`
- 下载走共享的无 Cookie 客户端
- **`CoverImage.targetWidth` 必须是布局实际 dp**（内部乘 density），禁止把 3x 像素值当 dp；
  按目标宽度与 2048px 长边上限取更小采样，避免 OOM
- 封面与在线阅读插图走 `INTERACTIVE` 图片请求，导出继续 `BATCH`（1 秒/请求）
- 瞬时网络/解码错误重试 1 次；`loadBytes` 按规范化 URL 合并并发请求
- 缩放手势自行实现（`detectTransformGestures`），不引入 panpf

### 4.8 阅读器：XY reader（0.13.0 起）

本地 EPUB 阅读器来自 [TerryYu12/xy-reader](https://github.com/TerryYu12/xy-reader)（MIT），
代码在 `com/xyreader/`，**保留上游包名**便于日后与上游比对。0.12.0 引入的
LightNovelReader 阅读器（126 个文件）已在 0.13.0 整体移除。

它是**页面位图**阅读器，不是 Compose 文本排版：`PageSource` 只暴露
`pageCount` + `renderPage(i): ImageBitmap`；文字小说走 `NovelPageSource`，用
`StaticLayout` 把段落预分页后把每页画到**透明底 Bitmap** 上，pager 背景直接透出。

三条不能违反的边界：

1. **`com.xyreader` 不得反向依赖 `com.example.hyperreader`**。阅读器只认
   `com.xyreader.core.ReaderRepository`（8 个成员），实现由
   `reader/XyReaderBridge.kt` 提供，经 `ReaderGraph.install(...)` 在 `setContent` 前安装。
2. **EPUB 解析仍走本工程管线**。`ReaderViewModel` 的 `sourceOpener` 由宿主注入
   `XyEpubPageSourceOpener`（内部调 `EpubReaderRepository` 的 Rust + 回退链），
   **不要**改回上游的 `NovelTextExtractor.parseEpub`。
3. **不引入上游的 Room / Coil / WebDAV / GDrive / 书库管理界面**。远程链路已整体删去
   （`RemoteArchiveSources` / `RemoteGdriveSources` / `HttpRangeChannel` 及其入口）；
   本工程数据源只有 wenku8。

数据落点全部在既有 `wenku8_settings` DataStore（**实例唯一**，AGENTS §4.3），键前缀 `xy_reader_`：
阅读配置 `xy_reader_prefs`（单键 JSON）、书签 `xy_reader_bookmarks`、收藏
`xy_reader_favorites`、页进度 `xy_reader_page_<bookId>`。

进度口径：上游是「页 / 总页数」，本工程 `ReadingProgress` 是「章 + 段」，两者**不换算**
（分页依赖字号与边距）。页进度单独存并作为续读唯一依据，同时刷书架 `recordRead`。

在线阅读（OnlineReaderActivity）已完成 0.14.0 step 3/3，走 xy-reader：
OnlinePageSource 按章抓取后，用与本地 EPUB 完全同一套 StaticLayout 分页生成位图页，
并以 growable = true + loadMore 在接近末尾时追加章节。Activity 先在 IO 协程预取目录，
再安装 OnlineReaderRepository 并把 OnlinePageSourceOpener 注入 xy-reader 的 ReaderScreen。
在线页进度保存在 xy_reader_online_progress_<bookId>，必须同时保存页轴起始章与当前章，
恢复时先按起始章重建页轴再应用页码；旧 ReadingProgress 只用于第一次迁移时选择起始章，
不做页↔章换算。在线正文插图经 CoverRepository.loadBytes 下载，仍走共享 Wenku8HttpClient
限流链路。旧 reader/ReaderScreen.kt（ReaderScreenCore）、ReaderActions 接口与
ReaderImage/RemoteImage/FlatBlocks 已无调用点，于 0.19.0-alpha02 整体移除；
同文件里的 ReaderUiState 与 controlsShown/resolveBack/withPanel 三个纯函数**保留**
（CoreSmokeTest 直接测试，是阅读交互回归基线），现落在 reader/ReaderUiState.kt。

MiuiX 化对照（上游全是 material3，本项目禁止 material，有守卫单测）：
`Text/Icon/IconButton/Button/Slider/Switch/Surface/Card/RadioButton/CircularProgressIndicator`
签名基本兼容，只换 import；`TextButton` 改收 `text: String`；`ModalBottomSheet` →
`overlay.OverlayBottomSheet(show = true, onDismissRequest = ...)`；
`MaterialTheme.colorScheme` → `MiuixTheme.colorScheme`（无 `surfaceContainerLow`，用
`surfaceContainerHigh`；`onSurfaceVariant` → `onSurfaceVariantSummary`）；
`MaterialTheme.typography` → `MiuixTheme.textStyles`；图标用 `MiuixIcons`（本项目已有的
`Back` / `ListView` / `Tune` / `ChevronBackward` / `ChevronForward`）或
`ImageVector.vectorResource(R.drawable.*_24px)`；无 `FilterChip`，用 `ReaderScreen.kt`
末尾的本地同名实现。

刘海 / 水滴挖孔适配：两个阅读器 Activity 都调用
`reader/ReaderWindow.kt` 的 `applyReaderWindowInsets()`（edge-to-edge +
`LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`），否则竖屏刘海会被系统缩成黑边。
窗口铺满后，正文用 `WindowInsets.displayCutout` 缩进，工具栏 / 目录 / Snackbar 用
`WindowInsets.safeDrawing` 的对应边；**不要**再退回只读 `statusBars`（状态栏隐藏后
inset 为 0，挖孔仍会压字）。

### 4.9 双 EPUB 导出引擎（0.14.0 起）

`settings/SettingsModels.kt` 的 `EpubEngine` 枚举有两个引擎，产出同样的 EPUB 3.3
结构、统一实现 `epub/EpubPackager`，由 `ExportJobManager` 的引擎注册表按配置选择：

- `CLASSIC`：自研 `epub/EpubBuilder`，保留已 sanitize 的行内强调标签，默认。
  编排之外拆成 `EpubChapterResolver`（归一化）、`EpubPackageBuilder`（manifest/spine）、
  `EpubDocumentWriter`（OPF/nav/NCX/XHTML/CSS 纯字符串）、`EpubArchiveWriter`（ZIP）。
  失败时必须清理 `*.tmp`，不得留下半截成品。
- `POTATO`：LightNovelReader 的 `:epub` 模块（`io.nightfish.potatoepub`，Apache-2.0，源码整体 vendored 进仓库），正文按段落纯文本写入

切换入口：设置页「EPUB 导出引擎」（`SettingsRepository.EXPORT_ENGINE`）。
探索详情页有**两个导出小按钮**（`StudioViewModel.exportExploreDetail(engine)`），
各对应一个引擎，**不受全局设置影响**；其它导出路径走全局配置。

### 4.10 Rust 解析快路径（`rust/epub-core`）

`EpubReaderRepository.parseArchive` 优先走 JNI 快路径（`EpubNative.parse(path, stripCjkGaps)` →
`libepub_core.so`），失败任何一步（so 缺失、结构解析失败、JSON 失败、超限）都回退
`parseArchiveLegacy`（zip + Jsoup）。约束：

- Rust 完成 **结构解析**（container/OPF/nav/NCX + 读出章节 HTML）与
  **HTML → 内容块**（`blocks.rs`，scraper/html5ever），语义与 Kotlin Jsoup
  `parseBlocks` 的 legacy 路径逐点对齐（容器递归、图片路径归一化、CJK 空格开关）
- native JSON 的章节字段是 `blocks`（`paragraph` / `image` / `heading`）；旧 so 或
  测试夹具仍可只给 `html`，Kotlin 会回退 Jsoup 解析，升级期间不会读不了书
- native 是**加速路径，不是单点依赖**，改 Rust 时必须保留 legacy 回退
- `so` 不入库：CI 用 `cargo-ndk` 在构建期产出到 `android/app/src/main/jniLibs/`
  （已 gitignore）；Rust 依赖 `zip`/`serde`/`jni`/`scraper`，均为纯 Rust（无 C 依赖）
- Rust 测试在 CI 跑（`working-directory: rust` 的 `cargo test`），改动 `rust/` 时同样要过 CI

### 4.11 第三方中继（0.16.0 起，仅公开页）

用户可为「免登录公开页」链路自选**第三方中继**（设置 → 概览 →「第三方中继（仅公开页）」）。
起因是源站对部分网络返回 Cloudflare 403 直连不通；中继只是**换传输路径**，
不改变端点集合、限流与 429 退避，也**不允许任何形式的登录规避**。

实现全在 `core/Wenku8Endpoint.kt`（单例路由状态），硬约束五条：

1. **端点必须用户填写，禁止内置猜测值**。MewX 官方 App 的中继地址从未公开
   （1.x 已移除相关常量，`wenku8.mewx.org` 只是其前端页），只接受 `https://域名[:端口]`；
   拒绝 http、IP 字面量（含内网）、明文凭据、wenku8 自身域名。默认关闭。
2. **只作用于公开端点**：`Wenku8Urls` 里`articleInfo` / `index` / `sugoi` / `booklist` /
   `authorArticle` 走 `publicBase()`；`search.php` / `toplist.php` / `tags.php` / `login.php`
   与「来源地址」`book()` **永远直连**。
3. **Cookie 不出wenku8**：`Wenku8Url.carriesSession` 是唯一判据，
   `Wenku8SessionStore.cookieJar()` 的存取两侧都用它过滤；中继永远收不到
   `jieqiUserInfo` / `PHPSESSID`。
4. **URL 双向变换**：解析出口`Wenku8Endpoint.restoreToDirect` 把中继 URL 还原成wenku8 原域
   （书架、EPUB 内链、再次抓取都不得指向第三方）；真正下载前用 `toRelayUrl` 改写，
   封面缓存键保持直连 URL。粘贴来源网址也先还原再 `assertAllowed`。
   `toRelayUrl` 只改写**入口域**且**路径在白名单内**的 URL：图片 CDN 一律直连
   （Worker 的 `ALLOWED` 里没有图片路径，改写过去只会拿到 404 `not relayable`）。
5. **白名单不放宽**：`Wenku8Url.isAllowedHost` 只在「开关开且端点合法」时额外放行中继 host，
   内网拦截、重定向复校验、scheme 与凭据校验一律不变。

设置流由 `Wenku8Application.onCreate` 监听（`relay_base` + `relay_enabled` + `direct_entry`）后应用；
关开关时自动清空端点。回归见单测 `RelayEndpointTest` 与 `ImageUrlTest`。

### 4.12 设置页信息架构（0.18.0，对齐 Kazumi）

设置索引页采用「分类 + 分组」结构（Kazumi 的 `_SettingsCategory` / `_SettingsGroup`）：

- 分类枚举在 `ui/SettingsScreen.kt` 的 `SettingsCategory`，每个分类对应一个
  `SettingsSection` 二级页；`SETTINGS_GROUPS` 决定索引页的分组标题；
- 分类侧栏：宽屏常驻左侧 rail（`SettingsRail`），窄屏用 `OverlayBottomSheet` 抽屉；
- **编辑型设置用Sheet 轻量编辑**（如 EPUB 导出引擎）；长内容（阅读器、外观）仍走二级页；
  网络分区里「直连入口」是两项选择（`.net` / `.cc`），单一职责：决定第一次请求打哪个镜像；
- 新增分类必须在 `SettingsSection` 加枚举 + 在 `CoreSmokeTest.settingsSectionsCoverEveryCategory`
  更新计数（该测试会卡住遗漏）。

### 4.13 自建 Cloudflare Worker 中继（0.18.0）

`relay/worker.js` 是完整可部署的中继实现，用**用户自己的** Cloudflare 账号部署
（`wrangler deploy`，说明见 `relay/README.md`），App 在「设置 → 网络」填端点。

硬约束（Worker 与 App 两侧都写死，并由契约测试锁定）：

1. **只代理匿名白名单端点**：`articleinfo.php`、`authorarticle.php`、目录页、
   `/zt/sugoi/`、`/zt/booklist/`；
2. **拒绝登录墙内接口**：`login.php`、`search.php`、`toplist.php`、`tags.php`、
   `articlelist.php`、`/api/*`；App 侧先由 `Wenku8Endpoint.isRelayablePath` 拒绝，
   Worker 侧再用 `DENIED` 兜底；
3. **不转发 Cookie / Authorization**，不记录访问日志，不透传客户端 IP；
4. 保留上游 GBK 原始字节（不解码/重编码），5 分钟缓存 + 每 IP 每分钟 60 次令牌桶限流；
5. Worker 与 App 的路径白名单是**同一份契约**，改一边必须改另一边，否则
   `RelayEndpointTest.relayPathContractMatchesWorkerAllowList` 会失败。

不得内置或推荐任何第三方中继端点（包括上游作者的）：它是可选路径，不是默认路径。

### 4.14 哔哩轻小说书源（0.19.0 起）

第二个正式书源（站点名「哔哩轻小说」，`linovelib.com` / `bilinovel.net`）。它**不是**
wenku8 镜像，不参与入口轮换，也不携带 wenku8 会话 Cookie。

- **取数入口**：`w.linovelib.com`（`www.bilinovel.com` 在部分网络不可达）。详情
  `/novel/{id}.html`、目录 `/novel/{id}/catalog`、章节 `/novel/{id}/{chapterId}.html`
  （分页 `_2.html`，由 `url_next` 判定同章续页）；全部公开，无登录墙。
- **双轨装配**：`BilinovelBookSource` 实现 LNR `WebBookDataSource`，
  `BilinovelExploreSource` 实现本工程 `ExploreSectionSource`，`BilinovelSearchProvider`
  实现 `SearchProvider`；三者都在 `Wenku8Application` 里装配，共用 `bilinovelHttp`。
- **id 编码**：原始数字 id 加 `BilinovelIds.OFFSET = 2_000_000_000L`，避免与 wenku8
  书 id 撞车。`BilinovelIds.isBilinovel` 是阅读器、更新检查、缓存与书架来源判断的
  唯一依据；`BookshelfEntry.source` 同步记 `BILINOVEL`。
- **搜索验证码**：`/search.html` 首次访问返回图片验证（`search_challenge`），
  用户手动输入 4 位验证码后由 `BilinovelSearchProvider.verify` POST 提交；
  **禁止任何自动识别/绕过**。通过后站点给 30 分钟免验证窗口，Cookie 由
  `AndroidCookieJar` 桥接 `CookieManager`。
- **正文**：静态 HTML 解析（`#acontent`），不做浏览器自动化；正文按 `url_next`
  逐页聚合（上限 30 页），防御性检查 Cloudflare 挑战。linovelib 正文是明文 `<p>`，
  不需要 novelpackager 的字体解密映射；仍保留「加载失败」占位符清理。
- **探索**：首页取 `/top.html` 六个推荐块，全部取 `/top/{kind}/{page}.html` 六类榜单，
  分类取 `/wenku/` 的 `jsTag` 标签；全部匿名公开页，不依赖会话。
- **不支持的路径**：导出（`ExportJobManager` 仍只解析 wenku8 URL）、按作者聚合、
  第三方中继（中继白名单只含 wenku8 公开端点）。这些入口会给出明确提示，
  不静默失败。
- **书源切换**：设置 → 阅读 → 书源（`BookSource.WENKU8 / BILINOVEL`）。切换会重建
  探索页骨架并重新取数；搜索页验证码状态同时清空。

### 4.15 应用更新通道（0.19.0 起）

设置 → 关于 → 应用更新可在**正式版**与 **CI 构建**之间切换（`UpdateChannel`）：

- 正式版：GitHub Releases API，选严格高于当前版本的 Release，APK 走 `gh-proxy.org`。
- CI：读取 `releases/tags/ci-latest`，固定下载
  `https://v4.gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/ci-latest/app-release.apk`；
  同版本也允许下载（CI 只是同一版本的后续提交），但安装包仍校验包名与版本不低。
  用发布说明里的 `app-release.apk` SHA-256 与已安装 APK 比对：相同即视为已是最新；
  下载后再用同一哈希校验完整性（`parseApkSha256`），避免同版本 CI 包被反复当成更新。
- 更新链路不使用 `Wenku8HttpClient`，不携带任何书源会话；下载 URL 只接受
  `gh-proxy.org` / `v4.gh-proxy.org` 前缀且内嵌地址必须是本仓库的 Release 下载路径。

## 5. 构建与验证

### 5.1 Web 版（Node，改动 `src/` / `public/` / `server.js` 时）

```powershell
npm ci            # Node >= 20
npm run verify    # = npm run check && npm test && npm run smoke:epub
npm start         # 或 npm run dev（--watch），http://127.0.0.1:3210
```

- 单个测试文件：`node --test test/parsers.test.js`；`npm test` 强制 `--test-concurrency=1`
- `npm run test:live` 会访问真实 wenku8 源站，只在需要验证源站时运行
- 仓库**没有** ESLint / Prettier / tsc 等校验：`npm run check` 只是 `node --check` 语法检查

### 5.2 不要在本地编译 Android

本项目 **不在本地执行 Gradle 构建**，所有 Android 编译和测试通过 GitHub Actions 完成。

工作流：`.github/workflows/android-apk.yml`

- 推送到 `main`（含 PR）：Rust 测试（`cargo test`）+ Kotlin 单元测试 + debug APK + 有签名 Secrets 时的 release APK + 上传 Artifact
- 推送 `v*` 标签：额外附加 APK 到 Release

其它门禁工作流按路径分工，避免改文档或网页也跑 Android 构建：

- `web-verify.yml`：`src/`、`public/`、`test/`、`relay/`、`scripts/**/*.js`、`server.js`
  或 npm 清单变动时执行 `npm ci && npm run verify`
- `actionlint.yml`：workflow 文件变动时校验 YAML
- `dependency-review.yml`：PR 中拦截高危漏洞依赖
- `dependabot-auto-merge.yml`：Dependabot 自动合并，见 §5.6

### 5.3 提交后必须跟踪 CI

推送后用 `gh` 跟踪，失败时读取失败日志并修复：

```powershell
& 'D:\SW\gh\gh.exe' run list --repo Gan332/app-wenku8-epub --workflow android-apk.yml --limit 3 --json databaseId,status,conclusion,headSha,url
& 'D:\SW\gh\gh.exe' run watch <runId> --repo Gan332/app-wenku8-epub --exit-status
& 'D:\SW\gh\gh.exe' run view <runId> --repo Gan332/app-wenku8-epub --log-failed
```

失败修复流程：

1. 读 `--log-failed`
2. 只修复日志中的确切错误
3. 本地 `git commit`
4. 用 Git Database API 推送
5. 重新跟踪新的 run
6. 直到 `conclusion == "success"`

### 5.4 单元测试

测试位于 `android/app/src/test/java/com/example/hyperreader/`，覆盖：

- URL 白名单和书籍 ID 规范化
- 目录、插图标记、书籍元数据和字数解析
- 搜索结果与登录页识别
- 探索 URL 和阅读统计序列化
- EPUB mimetype、OPF 与阅读器回读
- 哔哩轻小说详情/目录/正文解析与 id 编码（`BilinovelParserTest`）
- 书架标签规范化、筛选与批量添加（`ShelfTagsTest`）
- 阅读会话保留上限、旧 JSON 兼容与序列化往返（`ReadingSessionTest`）

新增解析逻辑时，必须同时新增测试夹具。

### 5.5 Release 签名与 R8（0.9.0 起）

release 变体开启 `isMinifyEnabled` + `isShrinkResources`，签名配置**全部来自环境变量**，
密钥与口令**绝不进入版本库**。CI 需要的 4 个仓库 Secret：

| Secret | 内容 |
| --- | --- |
| `HYPERREADER_KEYSTORE` | keystore 文件的 base64 编码 |
| `HYPERREADER_STORE_PASSWORD` | keystore 口令 |
| `HYPERREADER_KEY_ALIAS` | 密钥别名 |
| `HYPERREADER_KEY_PASSWORD` | 密钥口令 |

未配置时 CI 会在脚本内**跳过** release 构建（打印 notice 后 `exit 0`），
**不回退到 debug 签名**，避免产出「看起来正常」的假包。

注意 Secret 与 env 变量名不同：Secret `HYPERREADER_KEYSTORE` 是 base64 内容，workflow 把它
解码到临时文件后，以 `HYPERREADER_KEYSTORE=<文件路径>`（另有 `HYPERREADER_KEYSTORE_B64`）传给
Gradle；`build.gradle.kts` 读的是**文件路径**，不是 base64。

两个必须知道的坑：

1. **不要在 step 级 `if:` 里用 `secrets` 上下文** —— 会导致整个 workflow 校验失败、
   run 没有任何 job（total_count = 0）、`run view --log` 报 `log not found`。
   判断要放在 `run:` 脚本里做。
2. **AGP 9.x 的默认 ProGuard 文件名是 `proguard-android-optimize.txt`**，
   旧的 `proguard-optimize.txt` 会在**配置期**直接报
   `Supplied proguard configuration file name is unsupported`。

**R8 只能在运行期证伪**：`assembleRelease` 通过不代表包能用。被裁掉的
`@Serializable` 生成器、反射读取的 DTO、JSoup 反射都会编译期无感、运行期崩。
改了 `proguard-rules.pro` 或引了新库之后，**release APK 必须真机冒烟**。

### 5.6 依赖更新（Dependabot）

- `.github/dependabot.yml` 每周一 06:00（Asia/Shanghai）检查四个生态：
  `github-actions`、`gradle`（`/android`）、`npm`（`/`）、`cargo`（`/rust`）。
  minor + patch 按生态分组以减少 PR/CI 次数；major 不分组，单独开 PR。
- `.github/workflows/dependabot-auto-merge.yml` 是自动合并 bot：
  `pull_request_target` 下只调用 `gh` 与 `dependabot/fetch-metadata`（**不 checkout、
  不执行 PR 里的代码**）。它先等该 PR head SHA 的 `dependency-review.yml` 通过，
  再按生态等待对应 CI：npm → `web-verify.yml`、github_actions → `actionlint.yml`、
  gradle/cargo → `android-apk.yml`；全部成功后 `gh pr merge --squash`。
  major 只打 `major-update` 标签，不自动合并；`do-not-merge` 标签可跳过。
- `android-apk.yml` 用 `paths-ignore` 跳过纯文档/网页改动，npm 依赖 PR 不再触发
  APK 构建；`web-verify.yml` 也只是 `npm run verify`，两者不要合并成一个大工作流。
- **不要给 `main` 加要求 PR 的 branch protection**：仓库推送走 Git Database API
  直接更新 ref，保护规则会把推送挡掉。自动合并的安全性由 bot 等待 CI 成功保证，
  不依赖 required checks。
- Dependabot PR 拿不到签名 Secrets，release 构建按既有逻辑跳过；Rust 测试、
  Kotlin 单元测试与 debug APK 仍会完整运行。
- 自动合并会让远端 `main` 前进，而本地因换行差异本来就不是同一 SHA。合并后先
  `git fetch` 查看远端改过的文件；下一次用 Git Database API 推送前，把 `LOCAL_BASE`
  换成与远端内容等价的新本地基准，避免用旧版本覆盖刚升级的依赖。

## 6. 推送方式（重要）

本机 `git push` 在 Windows Schannel 下不可靠，**必须使用 GitHub Git Database API 推送**：

1. `gh api repos/<repo>/git/ref/heads/main` 取当前 `parent` SHA
2. `gh api repos/<repo>/git/commits/<parent>` 取 `base_tree`
3. 对每个改动文件 `POST /git/blobs`（base64 内容）
4. `POST /git/trees`（`base_tree` + 文件树）
5. `POST /git/commits`（message + tree + parents）
6. `PATCH /git/refs/heads/main`（新 SHA）

`gh` 可执行文件：`D:\SW\gh\gh.exe`

**已有脚本**：`scripts/push-via-api.sh`，封装了上面 6 步，用法：

```bash
# 首次推送（LOCAL_BASE = 内容等价于远端 main 的本地提交）
LOCAL_BASE=9bce89f bash scripts/push-via-api.sh

# 之后每次增量推送，LOCAL_BASE 用「上一次推送时本地对应的那个提交」
LOCAL_BASE=eee860e bash scripts/push-via-api.sh
```

### 6.1 API 推送会让远端 SHA 与本地分叉（最容易踩）

API 创建的 commit **SHA 与本地不同**（内容等价，但换行可能被归一化成 CRLF）。
后果：

- `git merge-base --is-ancestor <remote> <local>` **会失败**，不能用它判祖先；
- 不能用「远端 SHA == 本地 SHA」判断是否需要推送；
- 必须以**远端 tree** 作 `base_tree`，并以一个「内容等价的本地提交」作 diff 基准，
  否则会把 CRLF 差异回冲到本地内容上。

脚本已内置这个策略（`LOCAL_BASE` 环境变量），增量推送只需改这一个值。

### 6.2 其它已知坑

- `gh api ... --input -` + stdin 管道、bash 进程替换 `<(...)` 在本机 Git Bash 下**不可用**
  （`open /proc/<pid>/fd/63: cannot find the path`）。必须先把 JSON 写进临时文件再 `--input <文件>`。
- Node `spawnSync` 调 `gh.exe` 会偶发 `EBUSY`（安全软件锁文件），**改用 bash 直接调用**更稳定。
- 某个 `gh api` 响应可能为空导致 `unexpected end of JSON input`，此时先检查远端 SHA 是否已更新，
  再决定是否重试，避免重复提交。

## 7. 发版流程

0. 选预发布还是正式版：`v0.x.y-alphaNN` / `-betaNN` / `-rcN` 打 **prerelease** 标签，
   `v0.x.y` 才是正式版；版本号语义化、不覆盖已发布标签
1. 更新 `android/app/build.gradle.kts`：
   - `versionCode` +1
   - `versionName` 改为新版本
2. 更新 `CHANGELOG.md`
3. 新增 `docs/RELEASE_NOTES_vX.Y.Z.md`
4. 更新 `README.md` 和 `android/README.md`
5. 推送并确认 main 构建成功
6. 创建 Release：

```powershell
& 'D:\SW\gh\gh.exe' release create 'v0.6.0' --repo Gan332/app-wenku8-epub --target 'main' --title '文库 EPUB 工坊 v0.6.0' --notes $notes
```

7. 跟踪标签构建，确认 APK 上传
8. 核对 Release 资产：

```powershell
& 'D:\SW\gh\gh.exe' release view v0.6.0 --repo Gan332/app-wenku8-epub --json url,assets
```

版本规则：语义化版本，不覆盖已发布标签。

## 8. 分支与提交信息

分支：`docs/ENGINEERING_SOP.md` 写了 develop/feature 分支流程，但 `develop` 已落后 `main`
80+ 提交且不再使用 —— **直接在 `main` 上工作**，推送 main（含 PR）即触发 CI。

Conventional Commits：

```text
feat: 新功能
fix: 缺陷修复
docs: 文档
test: 测试
refactor: 重构
```

示例：

```text
feat: add bookshelf explore stats and unified app theme
fix: resolve explore repository and bookshelf coroutine errors
docs: release reader interaction fixes as v0.5.0
```

## 9. 参考实现

修改相关模块前先阅读对应参考项目：

- [TerryYu12/xy-reader](https://github.com/TerryYu12/xy-reader)
  - `app/src/main/java/com/xyreader/reader/`：阅读器界面与 ViewModel（本工程阅读器的上游）
  - `app/src/main/java/com/xyreader/archive/NovelPageSource.kt`：文字分页引擎
  - 升级阅读器时对照上游 `main`，注意本工程已按 §4.8 做了裁剪
- [dmzz-yyhyy/LightNovelReader](https://github.com/dmzz-yyhyy/LightNovelReader)
  - `api/web/`：数据源与探索页接口
  - `defaultplugin/wenku8/`：Wenku8 数据源实现
  - `data/bookshelf/`：书架模型与排序
  - `data/statistics/`：阅读时长与连续天数统计
  - （阅读器已于 0.13.0 移除，仅数据源与探索页思路仍可参考）
- [MewX/light-novel-library_Wenku8_Android](https://github.com/MewX/light-novel-library_Wenku8_Android)
  - Wenku8 页面组织方式和阅读交互

只借鉴思路，不复制其旧 View 架构（XML、AsyncTask、自建图片缓存）。

## 10. 禁止事项

- 不要在本地执行 Gradle 构建
- 不要使用 `git push`
- 不要提交 APK、密钥、签名文件或 `local.properties`
- 不要提交构建产物（`rust/target/`、`android/app/src/main/jniLibs/`，均已 gitignore）
- 不要绕过源站登录/验证码
- 不要把用户密码写入代码或日志
- 不要新增 `preferencesDataStore` 实例
- 不要在阅读器中硬编码主题
- 不要在没有测试的情况下修改 EPUB 解析逻辑
- 不要覆盖已发布 Release 标签

## 11. 交付前自检

- [ ] `git status` 干净
- [ ] 版本号已递增
- [ ] CHANGELOG 和 Release Notes 已更新
- [ ] main 分支 Actions 成功
- [ ] 标签构建成功
- [ ] Release 包含 `app-debug.apk`
- [ ] 单元测试全部通过
- [ ] 未引入新的密钥或本地路径
