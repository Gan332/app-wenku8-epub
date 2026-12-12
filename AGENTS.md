# AGENTS.md

> `app-wenku8-epub` 的代理工作手册。**动手前先读 §0 与 §1**，按路由表进入对应章节；所有输出用中文。
> 本文件只记录仍然生效的约定。版本升级的来龙去脉放在附录 A，不要把它们重新写回正文。

## 0. 铁律与禁止事项

**构建与发布**

1. **不要在本地执行 Gradle 构建**。Android 编译、单测、APK 全部走 GitHub Actions（§5.1）。
2. **不要使用 `git push`**。推送一律走 Git Database API（§6）。
3. 不要提交 APK、密钥、签名文件、`local.properties`、`rust/target/`、`android/app/src/main/jniLibs/`。
4. 不要覆盖已发布的 Release 标签；预发布标签带 `-alphaNN` / `-betaNN` / `-rcN`。
5. 改了 `proguard-rules.pro` 或引入新库后，release APK **必须真机冒烟**，`assembleRelease` 通过不算数。

**网络与数据**

6. 访问源站只能走 `Wenku8HttpClient`（或书源注入的等价客户端），不得让第三方库自建客户端绕过全局限流、429 退避与重定向复校验。
7. 只允许白名单内的 host；阻止本机/内网地址；重定向后重新校验；不得绕过登录、验证码或 Cloudflare。
8. 会话、公开抓取、图片、中继四条链路必须分离：用户会话 Cookie 只发往 wenku8 自身域名；公开页与中继不得携带 `jieqiUserInfo` / `PHPSESSID`；图片只走图片白名单。
9. 不要把用户密码、Cookie 明文、`cf_clearance` 写入代码、日志或仓库。
10. EPUB 解包必须限制总大小、条目大小，并拒绝路径穿越。
11. 全项目只能有一个 `preferencesDataStore(name = "wenku8_settings")` 实例，位于 `data/AppDataStore.kt`。

**架构与 UI**

12. 界面只用 MiuiX。不得引入 `androidx.compose.material` / `material3` / `material-icons`。
13. `com.xyreader` 不得反向依赖 `com.example.hyperreader`；只通过 `ReaderGraph` + `ReaderRepository` 注入。
14. 页名、返回目标、系统返回键、底栏显隐只从 `ui/PageChrome.kt` 读取，页内不得再写同名大标题或「‹ 返回」按钮。
15. 详情、阅读、导出是三条独立链路：详情不调 `resolveForExport()`，阅读不经过导出解析，导出不假定已有详情。
16. 阅读器不得硬编码 `ThemeController` / `ColorSchemeMode`；主题统一由 `ui/AppMiuixTheme.kt` 注入。
17. 修改 EPUB 解析或新增解析逻辑时，必须同时新增/更新测试夹具。

**工具使用（Codex CLI）**

18. 优先使用 Codex CLI 原生工具，不要用 shell 命令替代：读取文件用 `Read`，修改文件用 freeform `patch`（`apply_patch`），搜索用 `grep` / `glob`，浏览目录用原生目录工具。
19. 修改文件一律走 freeform `patch`（`*** Begin Patch`）格式，保留精确上下文；不要整文件覆盖，也不要用 `Set-Content`、`>`、`sed -i` 等命令直接改文件。
20. 只有原生工具无法完成时才回退到 shell（运行构建、Git 操作、移动/删除目录、执行脚本等），并在需要时说明原因。

## 1. 快速路由

| 要改什么 | 先读 | 主要落点 | 守卫/测试 |
| --- | --- | --- | --- |
| 主题、颜色、系统栏、尺寸、动效 | §3.4 | `ui/AppMiuixTheme.kt`、`SystemBars.kt`、`UiDimens.kt`、`Motion.kt` | `DesignTokenTest`、`SystemBarsTest`、`MotionLogicTest` |
| 顶栏标题、返回键、页面层级 | §3.5 | `ui/PageChrome.kt`、`ui/StudioApp.kt` | `PageChromeTest` |
| 网络、403、白名单、入口轮换 | §3.1 | `core/Wenku8Url.kt`、`Wenku8NetProtocols.kt`、`Wenku8HttpClient.kt`、`Wenku8Endpoint.kt` | `NetProtocolsTest`、`ClientParityTest`、`ImageUrlTest`、`RelayEndpointTest` |
| 登录、会话、Cloudflare 验证 | §3.2 | `auth/`、`core/Wenku8SessionStore.kt` | `ClearanceCookieTest`、`CfChallengeStateTest` |
| 探索页、榜单、标签 | §4.1 | `core/ExploreFeed.kt`、`ExploreRepository.kt`、`ui/ExploreScreen.kt` | `ExploreFeedTest`、`ExploreParserTest`、`ExploreStateTest`、`SessionExploreTest` |
| 书籍详情 | §4.2 | `core/ExploreDetailRepository.kt`、`ui/ExploreDetailScreen.kt` | `SeamlessFlowTest` |
| 导出向导、EPUB | §4.2 / §4.4 | `service/ExportJobManager.kt`、`epub/` | `ExportPipelineTest`、`ExportWizardTest`、`EpubRefactorTest` |
| 阅读器、在线章节、进度 | §4.3 | `com/xyreader/`、`reader/` | `CoreSmokeTest`、`OnlineReaderTest`、`LnrOnlineReadingSourceTest` |
| 封面、插图、图片缓存 | §4.5 | `ui/cover/` | `CoverSizingTest`、`CoverCacheTrimTest`、`ImageRetryTest` |
| 书架、标签、分组、统计 | §4.6 | `data/BookshelfRepository.kt`、`ui/Bookshelf*.kt`、`Reading*.kt` | `ShelfTagsTest`、`BookshelfGroupsTest`、`ReadingStatsDerivedTest` |
| 设置页、配置迁移、更新 | §4.7 | `ui/SettingsScreen.kt`、`settings/`、`core/AppUpdate.kt` | `ConfigTransferTest`、`BackupTransferTest`、`AppUpdateTest` |
| 书源切换、哔哩轻小说 | §4.8 | `core/Bilinovel*.kt`、`Wenku8Application.kt` | `BilinovelParserTest` |
| Rust 解析 | §4.4 | `rust/epub-core/` | CI `cargo test` |
| 发版 / 推送 | §6 / §7 | `build.gradle.kts`、`CHANGELOG.md`、`docs/RELEASE_NOTES_*` | GitHub Actions |

## 2. 项目概况

### 2.1 组成

| 路径 | 说明 |
| --- | --- |
| `android/` | 原生 Android 应用（Kotlin + Compose + MiuiX），当前主要发版对象 |
| `rust/epub-core/` | EPUB 结构解析 Rust 核心，编译为 Android JNI `libepub_core.so` |
| `relay/worker.js` | 可选的自建 Cloudflare Worker 中继（Android 网络设置使用） |

Android 应用不需要 Node.js 服务，WebView 只用于 wenku8 登录与 Cloudflare 验证。

### 2.2 版本与发布

- 当前版本：`0.19.0-alpha05`，`versionCode = 30`；以 `android/app/build.gradle.kts` 为准。
- 包名 / namespace：`com.example.hyperreader`（0.9.0 由 `com.wenku8.epubstudio` 重命名，升级需数据迁移）。
- 仓库：`https://github.com/Gan332/app-wenku8-epub`
- 发布节奏：`0.19.x-alphaNN` 为预发布；功能收敛后发正式版。版本号语义化，不覆盖已发布标签。

### 2.3 技术栈

- Kotlin `2.5.0` / Compose Multiplatform `1.13.0` / AGP `9.5.3` / Gradle `9.9.2` / JDK 21
- MiuiX `0.9.5-rc04`：`top.yukonga.miuix.kmp:miuix-ui`、`miuix-core`、`miuix-icons-symbol`、`miuix-preference`（构建中还声明了 `miuix-glass` / `miuix-blur` / `miuix-material`，均为 MiuiX 坐标，不是 androidx material）
- Compile SDK 37.2（minor 2）/ Target SDK 36 / Min SDK 26
- OkHttp、Jsoup、DataStore Preferences、AndroidX Security Crypto（Keystore 加密 Cookie）
- 不使用 Room、Coil、Glide、Material3

### 2.4 入口与信息架构

- Manifest 启动 Activity 是 `.MainActivity`，类定义在 `ui/StudioApp.kt`，不是独立文件。找入口别搜 `MainActivity.kt`。
- 底部导航四项：**阅读 / 书架 / 探索 / 设置**（`StudioTab`），默认首屏是阅读。
- 覆盖页优先级：同作者 > 详情 > 探索展开页 > 导出记录 > 搜索 > 书签 > 导出向导 > 主导航。
- 设置二级页（`SettingsSection`）：概览、账号、网络、主题与外观、阅读器设置、阅读统计、书目缓存、配置导入导出、关于。
- 导出不是一级入口：只在书架卡片菜单与探索详情里；向导是全屏覆盖层（`StudioUiState.exportStep != null`）。

### 2.5 目录速查

```text
android/app/src/main/java/
├── com/example/hyperreader/
│   ├── Wenku8Application.kt   依赖容器：设置、书架、统计、书源、任务
│   ├── auth/                  登录与 Cloudflare 验证 Activity
│   ├── core/                  URL/HTTP/Cookie/解析/书目索引/探索/书源/更新
│   ├── data/                  DataStore：设置、书架、任务、阅读统计
│   ├── epub/                  EPUB 3 + NCX 打包（CLASSIC / POTATO）
│   ├── file/                  EPUB 保存、分享、字体导入
│   ├── http/                  全局限流 HttpRateLimiter
│   ├── model/                 Book、Chapter、BookshelfEntry、ShelfTags
│   ├── reader/                XY 阅读器宿主、在线章节、进度、书签中心
│   ├── service/               导出任务队列、前台进度通知
│   ├── settings/              设置模型、仓储、配置迁移、刷新率
│   └── ui/                    Compose 页面、ViewModel、主题、封面
├── com/xyreader/              上游阅读器（保留包名）：core/archive/reader/ui
└── io/nightfish/lightnovelreader/api/   LNR 书源契约（vendored）
rust/epub-core/                Rust EPUB 结构解析
relay/worker.js                Cloudflare Worker 中继
.github/workflows/             CI（Android / lint / dependabot）
docs/                          发布说明与版本记录
```

## 3. 全局约束

### 3.1 网络、源站与安全

#### 链路分层

| 链路 | 用途 | 客户端 | 允许 host | Cookie |
| --- | --- | --- | --- | --- |
| 会话 | 站内搜索、`toplist.php`、`tags.php`、登录 | `Wenku8HttpClient` + `Wenku8SessionStore` | `www.wenku8.net` / `.cc` | 用户本人会话 |
| 公开 | 探索首页/年榜/月榜、`articleinfo`、目录、作者页、书目列表 | `Wenku8HttpClient`（无会话）或 `ExplorePublicSource` | 同上，或合规中继 | 无，仅可带 `cf_clearance` |
| 目录抓取 | `CatalogCrawler` / `CatalogRepository` | 独立无会话客户端 | 同上 | 无 |
| 图片 | 封面、在线插图 | `CoverRepository` + 共享无 Cookie 客户端 | 图片白名单 | 无 |
| 哔哩轻小说 | 详情、目录、正文、探索、搜索 | `bilinovelHttp` | `linovelib.com` / `bilinovel.net` / `bilinovel.com` | 仅该站验证 Cookie |
| 应用更新 | APK 下载 | 独立客户端 | `gh-proxy.org` / `v4.gh-proxy.org` | 无 |

页面请求只能使用 `Wenku8Url.assertAllowed`；图片请求才可用 `assertAllowedImage`。图片白名单为
`img.wenku8.com`、`pic.wenku8.com`、`pic.777743.xyz`、`img3.readpai.com`，**只作用于图片**。

- `wenku8.com` 已停放（证书 `CN=s1.n9z.net`），白名单保留仅为兼容历史链接，**不要请求**。
- 阻止本机与内网地址；Cookie 用 Keystore 加密保存，过期清理。
- EPUB 解包限制总大小与单条目大小，拒绝 `..`、绝对路径、符号链接等穿越形式。

#### 客户端协议与 403

- HTTP/2 优先（ALPN，回落 HTTP/1.1），TLS 1.3 优先（回落 1.2）；声明集中在 `core/Wenku8NetProtocols.kt`，由 `NetProtocolsTest` 锁定。
- 页面请求带完整导航头组（`Wenku8NetProtocols.headers()`）：`Sec-Fetch-*`、`Upgrade-Insecure-Requests`、浏览器 `Accept`；图片用独立的 `Wenku8NetProtocols.imageHeaders`，不冒用 `document`。
- **`Accept-Encoding` 必须显式声明 `gzip, deflate`**。OkHttp 默认只发 `gzip`，Cloudflare 会据此下发 managed challenge；显式声明会关闭透明解压，因此 `Wenku8HttpClient` 必须按 `Content-Encoding` 自行解压（`decodeHttpContent`）。
- **不要声明 `br` / `zstd`**：OkHttp 解不开，而服务端会真的返回该编码。
- 2026-11 实测：同一网络下只把 `Accept-Encoding` 从 `gzip, deflate` 改为 `gzip`，立即 `403 Cf-Mitigated: challenge`；UA、Sec-Fetch、Cookie、HTTP 版本、TLS 栈、IPv4/IPv6 都不是决定项。不要把这套头改回去。
- User-Agent 使用与平台一致的标准 Android Chrome 形态，但 UA **不用于**绕过访问控制。登录 WebView 必须使用 `Wenku8NetProtocols.USER_AGENT`。
- 源站常声明 gbk/gb2312，实际按 **GB18030** 解码（`Wenku8Encoding`）。

#### 入口轮换、图片与中继

- 直连入口 `.net → .cc`：遇 CF 拦截或 TLS 证书异常换一个边缘入口重试一次（`Wenku8Endpoint.rotateHost`），两个都失败就原样抛出。
- 起始入口由「设置 → 网络 → 直连入口」决定（`DirectEntry`，默认 `.net`），只影响第一次请求；规范 URL、书架与 EPUB 内链永远是 `www.wenku8.net`。
- 入口轮换与中继只改写**入口域**（`Wenku8Url.isEntryHost`）。图片 CDN 一律直连，改写过去会 404。
- 图片地址解析出口统一走 `Wenku8Url.normalizeImage`：相对 `/image/…` → `img.wenku8.com`，`/pictures/…` → `pic.wenku8.com`，http → https。
- 中继只是公开页的传输路径替换：端点由用户填写，只接受 `https://域名[:端口]`，拒绝 http、IP 字面量、内网、明文凭据与 wenku8 自身域名；默认关闭。
- 中继只作用于公开端点（`articleinfo`、目录、`/zt/sugoi/`、`/zt/booklist/`、作者页）；`search.php`、`toplist.php`、`tags.php`、`login.php` 与来源地址永远直连。
- 中继 URL 在解析出口必须用 `Wenku8Endpoint.restoreToDirect` 还原，真正下载前用 `toRelayUrl` 改写；封面缓存键保持直连 URL。`Wenku8Url.carriesSession` 是 Cookie 归属的唯一判据，`Wenku8SessionStore.cookieJar()` 存取两侧都用它过滤，中继永远收不到会话 Cookie。
- 中继路径白名单与 `relay/worker.js` 的 `ALLOWED` 是同一份契约，改一边必须改另一边（`RelayEndpointTest.relayPathContractMatchesWorkerAllowList`）。
- 全局限流默认 1 秒/请求；429 按 `Retry-After` 退避，不要用并发或自建客户端绕过。

### 3.2 会话、公开抓取与验证

- 会话链路只使用 `Wenku8SessionStore` 里**用户本人**的会话，经 `Wenku8HttpClient` 访问；返回登录页即清会话并提示重新登录。实现分别在 `core/Wenku8SearchProvider`（搜索页）、`core/ExploreRepository`（榜单/标签）。
- 三条会话链路统一通过 `SessionGate`（`hasSession` / `clear`）取会话，不要直接依赖实现类——实现类需要 Context + Keystore，JVM 单测里构造会 `Stub!`。
- 搜索页分页：请求带 `page=`（从 1 开始），**页码以请求参数为准**；`em#pagestats` 只用于推断总页数（认 `2/5`、`共5页`），否则退回「下一页」锚点。`StudioViewModel.searchRequestId` 保证旧响应不覆盖新结果。
- 公开页必须使用独立的无会话客户端，即使设备已登录也不得携带 `jieqiUserInfo` / `PHPSESSID`。公开页页眉自带登录表单，**不能按 HTML 判断登录墙**，只看最终落地 URL。
- 唯一例外是 `cf_clearance`：它由 `Wenku8SessionStore.clearanceCookieJar()` 单独承载，只发这一枚，只发往 wenku8 域名。
- 凭证按 host 分开存（如 `cf_clearance@www.wenku8.cc`）；验证窗口打在当前直连入口（`directRewire`，忽略中继），通过后钉住该入口。换镜像要重新验证，不能把 `.net` 的 token 回放到 `.cc`。
- **不要假定 `cf_clearance` 一定有效**：部分网络下回放仍会被挑战。客户端自动挂起重试、必要时提示重新验证。
- 挑战页统一归类为 `UPSTREAM_CHALLENGE`（`Wenku8Parser.looksLikeChallenge()`，含 gzip 解码）。**不自动弹窗**；验证入口只在「设置 → 网络 → 浏览器验证」与在线阅读错误页按钮。

### 3.3 状态与持久化

- 设置、书架、阅读统计、阅读进度、书签、收藏均使用 DataStore，不引入 Room。
- `preferencesDataStore(name = "wenku8_settings")` 全项目只有一个实例，位于 `data/AppDataStore.kt`。
- 阅读统计只在阅读器前台 `onStart` 到 `onStop` 之间累计，单次最长 30 分钟。
- 书架条目按 `id` / `bookId` 去重；标签存在 `BookshelfEntry.tags`，规范化统一走 `model/ShelfTags.kt`（去 `#`、合并空白、大小写不敏感去重、单本最多 8 个且每个 16 字）。标签筛选只影响列表呈现，不改变排序、分组与置顶。
- 阅读统计的 `recentSessions` 只保留最近 200 条（`MAX_RECENT_READING_SESSIONS`），仅用于「最近阅读」；旧 JSON 缺字段按默认值解码，不要写迁移代码。
- 阅读器数据键前缀 `xy_reader_`：配置 `xy_reader_prefs`、书签 `xy_reader_bookmarks`、收藏 `xy_reader_favorites`、页进度 `xy_reader_page_<bookId>`、在线进度 `xy_reader_online_progress_<bookId>`。

### 3.4 UI / Compose / MiuiX

- 控件高度、页面边距、字号一律取 `ui/UiDimens.kt` 的令牌（`touchMin` / `rowMin`、`spaceXXS…spaceXL`、`captionSmall…display`、`MOTION_*`）；按钮最小触摸区用 `UiDimens.touchMin`（48dp），不要写裸 `48.dp`。只有装饰性小值（进度圈直径、圆角等）允许直接写数值。
- 阅读器另有一份 `com/xyreader/core/ReaderDimens.kt`：因为不能反向依赖宿主，数值必须与 `UiDimens` 逐项一致；`DesignTokenTest` 同时锁定「两处数值相等」与「阅读器界面不出现裸 `dp`/`sp`」。
- 动效统一用 `ui/Motion.kt`（阅读器侧为 `com/xyreader/core/ReaderMotion.kt`），时长经 `Motion.duration()` 换算，必须尊重系统「移除动画」（`ANIMATOR_DURATION_SCALE=0` 时归零）。长列表交错延迟只对前 `Motion.STAGGER_VISIBLE_LIMIT` 项累加。
- 所有 `tween(...)` 的时长都不得写裸常量；`animateItem()` 的 spec 也必须走 `Motion`，默认 spring 不响应系统动画缩放。
- 入场动画必须真的会播：`animateFloatAsState(targetValue=…)` 首次组合时初值即终值，等于没做。用 `Animatable` + `LaunchedEffect`，或 `AnimatedVisibility(visibleState = remember { MutableTransitionState(false).apply { targetState = true } })`。
- 加载态用 `ui/StateBlocks.kt` 的 `LoadingBlock`；空态用 `EmptyState`；骨架用 `ShimmerLine`（整行）或 `ShimmerBlock`（非整行）。骨架尺寸必须与真实内容一致；同一屏不要同时出现骨架与转圈。
- 长列表用 `LazyColumn`；读图/解析放 `Dispatchers.IO`。
- 界面只用 MiuiX，有单测 `mainSourcesUseNoMaterialComponents` 守卫。主题色从 `MiuixTheme.colorScheme` 获取，不要写死颜色。
- 系统栏跟随应用主题：主界面与 Cloudflare 验证窗口在 `AppMiuixTheme` 内调用 `ui/SystemBars.kt` 的 `SyncSystemBars()`，由 `MiuixTheme.colorScheme.surface` 决定图标明暗，并设置 `window.isNavigationBarContrastEnforced = false`（API 29+）。
- 根 `Scaffold` 的 `containerColor` 必须是 `MiuixTheme.colorScheme.surface`（不能透明），否则底栏与手势区会露出窗口背景色。
- 阅读器是例外：`com.xyreader` 不得依赖宿主，由 `ReaderPagerArea` 按阅读背景 `bgColor.luminance()` 同步手势条明暗；`ReaderWindow` 同样关闭对比度底衬。不要改成固定 `SystemBarStyle.dark`。

### 3.5 页面外框：页名与返回只有一个来源

`ui/PageChrome.kt` 的三个纯函数是**唯一**决策点：

| 函数 | 作用 |
| --- | --- |
| `shellPage()` | 当前显示哪一层（同作者 > 详情 > 探索展开页 > 导出记录 > 搜索 > 书签 > 导出向导 > 主导航） |
| `chromeTitle()` | 顶栏页名 |
| `upTarget()` | 返回键/返回图标该关哪一层；`NONE` = 不拦截，交回系统退出 |

硬约束：

1. 页名只由顶栏给。页内不得再画同名大标题（书架/阅读/探索/搜索曾经的 `fontSize = UiDimens.display` + 同名文字）。守卫：`DesignTokenTest.pageTitlesAreOnlyRenderedByTheTopBar`。
2. 返回只走 `navigateUp(upTarget)`。禁止页内「‹ 返回」文字按钮；新增覆盖页必须同时接进 `shellPage()` / `upTarget()` / `chromeTitle()` 三处。`PageChromeTest` 会卡住遗漏的层级（标题为空或返回为 `NONE` 即失败）。守卫：`DesignTokenTest.settingsSubPagesHaveNoInlineBackButton`。
3. 主导航上必须是 `NONE`：`BackHandler(enabled = upTarget != NONE)`，否则返回键失效。
4. 导出向导逐级后退：`PACKAGING` 退回 `CHAPTERS`（已选章节不丢），其余步骤才 `closeExport()`。
5. `SettingsScreen` 不要再接自己的 `BackHandler`：根 `StudioApp` 已统一处理，两处都接会互相抢先、首层按下弹两层。

### 3.6 信息架构：阅读优先

信息架构第一原则：**读者打开应用是为了读，不是为了导出**。

1. 底部导航只有阅读 / 书架 / 探索 / 设置四项；任何导出入口都不得回到一级导航。
2. 点书即读：书架卡片主体点击 = 打开阅读器（本地 EPUB → `XyReaderActivity`，远程书 → `onlineReaderIntent`，并 `markShelfRead`）。详情与导出在卡片「更多」菜单里。
3. 详情只有一个实现：书架书与探索书共用 `ExploreDetailScreen` + `ExploreDetailRepository`，不允许第二套详情 UI。
4. 导出向导是覆盖层：`StudioUiState.exportStep != null` 时全屏接管；状态迁移集中在纯函数 `ExportWizard`，便于单测。
5. 导出记录独立成页，入口在设置 → 概览与通知栏路由，不占书架页顶部。
6. 解析逻辑（`ExportJobManager`）与阅读解耦：阅读走 `OnlineReaderActivity` 自己的目录预取与分页源，不经过 `parseSource()` / `resolveForExport()`。

## 4. 功能域

### 4.1 探索与标签

探索页按 LNR 复刻为三个标签页，**没有登录墙**：

- **首页**：站点主页 `#centers` 的 3 个推荐块（`Wenku8Parser.parseHomeBlocks`）；被拦截或解析为空时回落到公开年度榜前 3 行（`ExploreFeed.homeFallbackRows()`）。
- **全部**：公开年度精选（当前年往前 5 年）+ 月度新书（当前月往前 3 月）+ 四类 `toplist.php` 榜单（热门/动画化/今日更新/新书一览）。
- **分类**：官方 `tags.php` 标签（登录后）与本地书目索引标签合并，最多 49 行。

每行横向滑动书卡，行标题右侧箭头进入全屏展开页（纵向列表）。年/月榜不翻页；榜单/标签行支持继续翻页与本地筛选。探索页搜索入口在顶栏，页内不画大标题与搜索按钮。

数据链路：

- 分区与行定义由 `ExploreFeed.sections()` 生成；`Wenku8BookSource.exploreSectionSource` 与 LNR `ExplorePageProvider` 共用实现。
- 公开年/月榜与首页必须走无会话的 `ExplorePublicSource` / `Wenku8HttpClient`；解析用 `parsePublicCards` / `parseHomeBlocks`。
- `toplist.php` / `tags.php` 仅在已登录时走本人会话；未登录时 top 行隐藏、分类退化为本地索引标签。
- 行 URL 在请求前经 `ExploreFeedRow.resolveUrl()` 按当前 `publicBase()` 重新生成，切换中继后立即生效；图片 CDN 仍直连。
- 进入探索页即自动抓取当前标签页，并补全缺作者/封面的书：全局预算 `EXPLORE_AUTO_FETCH_LIMIT = 20`，连续失败 `EXPLORE_PUBLIC_FAILURE_STREAK = 3` 即停止本轮；已补结果写入 `ExploreCardCache` 跨轮保留。
- 两阶段落地：页面阶段逐行请求、每行返回即写入状态；卡片阶段在全部行拿到 ID 后统一补全，补一本刷新包含它的行。
- 所有请求走 `Wenku8HttpClient`；`CatalogRepository.expandAuthor` 只在用户显式点击时调用。

标签浏览：官方标签由 `Wenku8DataSource.officialTags()` 用本人会话抓取，`Wenku8Parser.parseTagList` 按 GBK 解码 `t` 参数；本地标签由 `CatalogIndex.tagIndex` 聚合（`tagList()` / `searchTag()`），未登录时是唯一来源。已登录时每行取 `tags.php?t=X` 第 1 页，未登录时用 `tagLookup(tag)` 兜底；单行失败不阻塞其它行。

### 4.2 探索详情 ≠ 导出向导

「看一眼书」和「导出这本书」是两条互不相干的链路，不要互相调用。

| | 探索详情（含书架书详情） | 导出向导 |
| --- | --- | --- |
| 入口 | 探索页点书 / 书架「查看详情」 | 书架卡片菜单「导出 EPUB」 |
| 数据 | `ExploreDetailRepository`（`articleinfo.php` + 目录页） | `ExportJobManager.parseSource` → `resolveForExport()` |
| 节奏 | `Wenku8HttpClient.fetchTextInteractive()` | `Mode.BATCH`（默认） |
| 状态 | `StudioUiState.exploreDetail*` | `StudioUiState.exportStep` + `book` / `index` / `selectedIds` |
| 产物 | `ExploreBookDetail`（展示用） | `Book` + `BookIndex`（选章导出） |

硬约束：

- 探索详情不得调用 `resolveForExport()`，也不得改动 `book` / `index` / `exportStep`。
- 导出向导不得在解析前假定有详情数据；解析成功即默认全选并进入选章节。
- 详情页目录页失败可降级（`ExploreBookDetail.indexError` 非空、`chapters` 为空），不得整页报错。
- `HttpRateLimiter.Mode.INTERACTIVE` 只是允许突刺：120ms 间隔，6 秒滑动窗口最多 6 次，超限自动退回 1 秒/请求；不降低批量节奏。

### 4.3 阅读器：XY reader

本地阅读器来自 [TerryYu12/xy-reader](https://github.com/TerryYu12/xy-reader)（MIT），代码在 `com/xyreader/`，**保留上游包名**便于比对。它是**页面位图**阅读器：`PageSource` 只暴露 `pageCount` + `renderPage(i): ImageBitmap`；文字小说走 `NovelPageSource`，用 `StaticLayout` 预分页后画到透明底 Bitmap。

三条不能违反的边界：

1. `com.xyreader` 不得反向依赖 `com.example.hyperreader`。阅读器只认 `com.xyreader.core.ReaderRepository`（8 个成员），实现由 `reader/XyReaderBridge.kt` 提供，经 `ReaderGraph.install(...)` 在 `setContent` 前安装。
2. EPUB 解析仍走本工程管线。`ReaderViewModel.sourceOpener` 由宿主注入 `XyEpubPageSourceOpener`（内部调 `EpubReaderRepository` 的 Rust + 回退链），不要改回上游 `NovelTextExtractor.parseEpub`。
3. 不引入上游的 Room / Coil / WebDAV / GDrive / 书库管理界面；远程链路（`RemoteArchiveSources` / `RemoteGdriveSources` / `HttpRangeChannel`）已删除，本工程数据源只有 wenku8 与哔哩轻小说。

进度口径：上游是「页 / 总页数」，本工程 `ReadingProgress` 是「章 + 段」，两者不换算（分页依赖字号与边距）。页进度单独存并作为续读唯一依据，同时刷书架 `recordRead`。

在线阅读（`OnlineReaderActivity`）走同一套 xy-reader：`OnlinePageSource` 按章抓取后用同一套 `StaticLayout` 分页，并以 `growable = true` + `loadMore` 在接近末尾时追加章节。在线页进度必须同时保存页轴起始章与当前章；恢复时先按起始章重建页轴再应用页码。旧 `ReadingProgress` 只用于第一次迁移时选择起始章，不做页↔章换算。在线正文插图经 `CoverRepository.loadBytes` 下载，仍走共享 `Wenku8HttpClient` 限流链路。

旧 `reader/ReaderScreen.kt`（ReaderScreenCore）、`ReaderActions`、`ReaderImage` / `RemoteImage` / `FlatBlocks` 已移除。同文件的 `ReaderUiState` 与 `controlsShown` / `resolveBack` / `withPanel` 三个纯函数**保留**（`CoreSmokeTest` 直接测试），现在 `reader/ReaderUiState.kt`。

MiuiX 化对照（上游全是 material3，本项目禁止 material）：`Text/Icon/IconButton/Button/Slider/Switch/Surface/Card/RadioButton/CircularProgressIndicator` 签名基本兼容，只换 import；`TextButton` 改收 `text: String`；`ModalBottomSheet` → `overlay.OverlayBottomSheet(show = true, onDismissRequest = ...)`；`MaterialTheme.colorScheme` → `MiuixTheme.colorScheme`（无 `surfaceContainerLow`，用 `surfaceContainerHigh`；`onSurfaceVariant` → `onSurfaceVariantSummary`）；`MaterialTheme.typography` → `MiuixTheme.textStyles`；图标用 `MiuixIcons.Symbol` + `rememberSymbolPainter(...)` 或 `ImageVector.vectorResource(R.drawable.*_24px)`；无 `FilterChip`，用 `ReaderScreen.kt` 末尾的本地同名实现。

刘海/挖孔：两个阅读器 Activity 都调用 `reader/ReaderWindow.kt` 的 `applyReaderWindowInsets()`（edge-to-edge + `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`）。正文用 `WindowInsets.displayCutout` 缩进，工具栏/目录/Snackbar 用 `WindowInsets.safeDrawing`；不要退回只读 `statusBars`。

### 4.4 EPUB 导出引擎与 Rust 快路径

`EpubEngine` 有两个引擎，产出同样的 EPUB 3.3 结构，统一实现 `epub/EpubPackager`，由 `ExportJobManager` 按配置选择：

- `CLASSIC`：自研 `epub/EpubBuilder`，保留已 sanitize 的行内强调标签，默认。编排拆成 `EpubChapterResolver`、`EpubPackageBuilder`、`EpubDocumentWriter`、`EpubArchiveWriter`。失败时必须清理 `*.tmp`，不得留下半截成品。
- `POTATO`：LNR 的 `:epub` 模块（`io.nightfish.potatoepub`，Apache-2.0，源码 vendored），正文按段落纯文本写入。

切换入口：设置页「EPUB 导出引擎」（`SettingsRepository.EXPORT_ENGINE`）。探索详情页有两个导出小按钮（`StudioViewModel.exportExploreDetail(engine)`），各对应一个引擎，不受全局设置影响。

Rust 快路径：`EpubReaderRepository.parseArchive` 优先走 `EpubNative.parse(path, stripCjkGaps)` → `libepub_core.so`；任何一步失败（so 缺失、结构解析失败、JSON 失败、超限）都回退 `parseArchiveLegacy`（zip + Jsoup）。

- Rust 完成结构解析（container/OPF/nav/NCX + 章节 HTML）与 HTML → 内容块（`blocks.rs`，scraper/html5ever），语义与 Kotlin Jsoup `parseBlocks` 逐点对齐（容器递归、图片路径归一化、CJK 空格开关）。
- native JSON 的章节字段是 `blocks`（`paragraph` / `image` / `heading`）；旧 so 或测试夹具仍可只给 `html`，Kotlin 回退 Jsoup 解析。
- native 是加速路径，不是单点依赖；改 Rust 时必须保留 legacy 回退。
- `so` 不入库：CI 用 `cargo-ndk` 产出到 `android/app/src/main/jniLibs/`（gitignore）。Rust 依赖 `zip` / `serde` / `serde_json` / `jni` / `scraper`，均为纯 Rust。
- Rust 测试在 CI 跑（`working-directory: rust` 的 `cargo test`）；改 `rust/` 同样要过 CI。

### 4.5 封面与插图

自研 `ui/cover/CoverRepository`，**不引入 Coil/Glide**：第三方图片库会自建 OkHttp 客户端，绕过全局 1 秒限流与 429 退避。

- 内存 LruCache + 磁盘 `cacheDir/covers`；下载走共享的无 Cookie 客户端。
- `CoverImage.targetWidth` 必须是布局实际 dp（内部乘 density），禁止把 3x 像素值当 dp；按目标宽度与 2048px 长边上限取更小采样，避免 OOM。
- 封面与在线阅读插图走 `INTERACTIVE` 图片请求，导出继续 `BATCH`（1 秒/请求）。
- 瞬时网络/解码错误重试 1 次；`loadBytes` 按规范化 URL 合并并发请求。
- 缩放手势自行实现（`detectTransformGestures`），不引入 panpf。

### 4.6 书架、统计与阅读首页

- 书架支持分组、排序、更新检查、批量操作；模型与规则在 `ui/BookshelfGroups.kt`、`ui/BookshelfSort.kt`、`data/BookshelfRepository.kt`。新增排序/分组必须补对应单测。
- 书架标签规范化只在 `model/ShelfTags.kt`；界面不得自行去重/裁剪。
- 阅读首页（`ui/ReadingHomeScreen.kt`）展示继续阅读、目标与热力图；统计派生逻辑在 `data/ReadingStatsDerived.kt`，不要在 UI 里重算。
- 阅读统计只在前后台区间累计，单次 30 分钟封顶；热力图、连续天数、目标都从同一份统计快照派生。
- 书签中心（`reader/BookmarkCenterRepository.kt` + `ui/BookmarkCenterScreen.kt`）跨书聚合书签；章节搜索与卷展开在 `ui/ChapterPreview.kt` / `ChapterVolumes.kt`。

### 4.7 设置、配置迁移与更新

设置索引页采用「分类 + 分组」结构（对齐 Kazumi）：

- 分类枚举在 `ui/SettingsScreen.kt` 的 `SettingsCategory`，每个分类对应一个 `SettingsSection` 二级页；`SETTINGS_GROUPS` 决定索引页分组标题。
- 宽屏常驻左侧 rail（`SettingsRail`），窄屏用 `OverlayBottomSheet` 抽屉。
- 编辑型设置用 Sheet 轻量编辑；长内容（阅读器、外观）走二级页。网络分区里「直连入口」只决定第一次请求打哪个镜像。
- 新增分类必须在 `SettingsSection` 加枚举 + 更新 `CoreSmokeTest.settingsSectionsCoverEveryCategory` 的计数，否则测试会卡住遗漏。
- 配置导入导出在 `settings/ConfigTransfer.kt` / `BackupTransfer.kt`，必须保持旧配置可读；不要写一次性迁移代码。
- 应用更新（设置 → 关于 → 应用更新）有两个通道（`UpdateChannel`）：
  - 正式版：GitHub Releases API，选严格高于当前版本的 Release，APK 走 `gh-proxy.org`。
  - CI：读取 `releases/tags/ci-latest`，固定下载 `https://v4.gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/ci-latest/app-release.apk`；同版本允许下载，但安装包仍校验包名与版本不低。
  - 用发布说明里的 `app-release.apk` SHA-256 与已安装 APK 比对：相同即视为最新；下载后再用同一哈希校验完整性（`parseApkSha256`）。
  - 更新链路不使用 `Wenku8HttpClient`，不携带任何书源会话；下载 URL 只接受 `gh-proxy.org` / `v4.gh-proxy.org` 前缀，内嵌地址必须是本仓库的 Release 下载路径。
- 通知路由在 `ui/NotificationRoute.kt`；导出进度通知点击后进入导出记录，阅读通知进入对应阅读器。

### 4.8 书源：Wenku8 与哔哩轻小说

`BookSource` 有两个取值，设置 → 阅读 → 书源切换：

- `WENKU8`（默认）：`Wenku8BookSource` 实现 LNR `WebBookDataSource`，取数走 `Wenku8HttpClient` + `Wenku8SessionStore`。不沿用上游 `defaultplugin/wenku8`（那份硬编码作者账号 Cookie 且用 Ktor 绕过限流，理由见 `THIRD_PARTY_NOTICES.md`）。
- `Wenku8ExplorePageProvider` 同时实现 LNR `ExplorePageProvider` 与本工程 `ExploreSectionSource`；公开榜走注入的无会话 `ExplorePublicSource`，不复用书源会话客户端。
- `permits` 压到 2：节奏由 `HttpRateLimiter` 决定，放大并发只会让请求排队。
- `BILINOVEL`：`BilinovelBookSource` / `BilinovelExploreSource` / `BilinovelSearchProvider` 三轨装配，共用 `bilinovelHttp`。入口 `w.linovelib.com`；详情 `/novel/{id}.html`，目录 `/novel/{id}/catalog`，章节 `/novel/{id}/{chapterId}.html`（`_2.html` 由 `url_next` 判定续页）。全部公开，无登录墙。

哔哩轻小说硬约束：

- id 编码：原始数字 id 加 `BilinovelIds.OFFSET = 2_000_000_000L`；`BilinovelIds.isBilinovel` 是阅读器、更新检查、缓存与书架来源判断的唯一依据；`BookshelfEntry.source` 记 `BILINOVEL`。
- 搜索验证码：`/search.html` 首次返回图片验证（`search_challenge`），用户手动输入 4 位验证码后由 `BilinovelSearchProvider.verify` POST；**禁止自动识别/绕过**。通过后站点给 30 分钟免验证窗口，Cookie 由 `AndroidCookieJar` 桥接 `CookieManager`。
- 正文：静态 HTML 解析（`#acontent`），不做浏览器自动化；按 `url_next` 逐页聚合（上限 30 页），防御性检查 Cloudflare 挑战。linovelib 是明文 `<p>`，不需要字体解密映射；仍保留「加载失败」占位符清理。
- 探索：首页 `/top.html` 六个推荐块，全部 `/top/{kind}/{page}.html` 六类榜单，分类 `/wenku/` 的 `jsTag` 标签；全部匿名公开页。
- 不支持的路径：导出（`ExportJobManager` 仍只解析 wenku8 URL）、按作者聚合、第三方中继。这些入口给出明确提示，不静默失败。
- 切换书源会重建探索页骨架并重新取数；搜索页验证码状态同时清空。

### 4.9 自建 Worker 中继

`relay/worker.js` 是完整可部署的中继，用**用户自己的** Cloudflare 账号部署（`wrangler deploy`，见 `relay/README.md`），App 在「设置 → 网络」填端点。

端点必须由用户填写，**禁止内置猜测值**。MewX 官方 App 的中继地址从未公开（1.x 已移除相关常量，`wenku8.mewx.org` 只是其前端页）。

硬约束（Worker 与 App 两侧写死，契约测试锁定）：

1. 只代理匿名白名单端点：`articleinfo.php`、`authorarticle.php`、目录页、`/zt/sugoi/`、`/zt/booklist/`。
2. 拒绝登录墙内接口：`login.php`、`search.php`、`toplist.php`、`tags.php`、`articlelist.php`、`/api/*`。App 侧先由 `Wenku8Endpoint.isRelayablePath` 拒绝，Worker 侧用 `DENIED` 兜底。
3. 不转发 Cookie / Authorization，不记录访问日志，不透传客户端 IP。
4. 保留上游 GBK 原始字节（不解码/重编码）；5 分钟缓存 + 每 IP 每分钟 60 次令牌桶限流。
5. Worker 与 App 的路径白名单是同一份契约，改一边必须改另一边。

不得内置或推荐任何第三方中继端点（包括上游作者的）；它只是可选路径，不是默认路径。

## 5. 构建与验证

### 5.1 Android：只在 CI 构建

本项目**不在本地执行 Gradle 构建**，所有 Android 编译和测试通过 GitHub Actions 完成。主工作流 `.github/workflows/android-apk.yml`：

- 推送到 `main`（含 PR）：Rust `cargo test` + Kotlin 单元测试 + debug APK + 有签名 Secrets 时的 release APK + 上传 Artifact。
- 推送 `v*` 标签：额外附加 APK 到 Release。
- CI 安装 `platforms;android-37.2`、`build-tools;37.0.0`、`ndk;27.2.12479018`，用 `cargo-ndk` 生成 `libepub_core.so`。
- `gradle-wrapper.properties` 与 workflow 里 `gradle/actions/setup-gradle` 的 `gradle-version` **两处必须一致**（当前 `9.9.2`），只改一处会在 `com.android.internal.version-check` 挂掉。

其它门禁按路径分工：

| 工作流 | 触发/职责 |
| --- | --- |
| `actionlint.yml` | workflow 文件变动时校验 YAML |
| `dependency-review.yml` | PR 中拦截高危漏洞依赖 |
| `dependabot-auto-merge.yml` | Dependabot 自动合并（§5.4） |
| `pr-labeler.yml` / `release-drafter.yml` | PR 标签、Release 草稿 |

### 5.2 单元测试

测试位于 `android/app/src/test/java/com/example/hyperreader/`，覆盖 URL 白名单、书籍 ID、目录/插图/元数据解析、搜索识别、探索 URL、阅读统计序列化、EPUB 回读、哔哩轻小说解析、书架标签、阅读会话等。新增解析逻辑必须同时新增测试夹具。

改动以下区域时，至少跑对应守卫（CI 会跑全量）：

- UI 令牌 / 动效 / 页面外框：`DesignTokenTest`、`MotionLogicTest`、`PageChromeTest`。
- 网络协议 / 图片 / 中继：`NetProtocolsTest`、`ClientParityTest`、`ImageUrlTest`、`RelayEndpointTest`。
- 探索 / 详情 / 导出：`ExploreFeedTest`、`ExploreStateTest`、`ExportWizardTest`、`ExportPipelineTest`。
- 阅读器：`CoreSmokeTest`、`OnlineReaderTest`、`LnrOnlineReadingSourceTest`、`StartPositionTest`。
- 书架与统计：`ShelfTagsTest`、`ReadingSessionTest`、`ReadingStatsDerivedTest`。

### 5.3 Release 签名与 R8

release 变体开启 `isMinifyEnabled` + `isShrinkResources`，签名配置全部来自环境变量，密钥与口令**绝不进入版本库**。CI 需要 4 个仓库 Secret：

| Secret | 内容 |
| --- | --- |
| `HYPERREADER_KEYSTORE` | keystore 文件的 base64 编码 |
| `HYPERREADER_STORE_PASSWORD` | keystore 口令 |
| `HYPERREADER_KEY_ALIAS` | 密钥别名 |
| `HYPERREADER_KEY_PASSWORD` | 密钥口令 |

未配置时 CI 在脚本内跳过 release 构建（打印 notice 后 `exit 0`），不回退到 debug 签名。注意 Secret 与 env 变量名不同：workflow 把 `HYPERREADER_KEYSTORE`（base64）解码到临时文件后，以 `HYPERREADER_KEYSTORE=<文件路径>` 传给 Gradle；`build.gradle.kts` 读的是文件路径。

两个坑：

1. 不要在 step 级 `if:` 里用 `secrets` 上下文——会导致 workflow 校验失败、run 没有任何 job（`total_count = 0`）。判断放在 `run:` 脚本里。
2. AGP 9.x 默认 ProGuard 文件名是 `proguard-android-optimize.txt`；旧的 `proguard-optimize.txt` 会在配置期报 `Supplied proguard configuration file name is unsupported`。

**R8 只能在运行期证伪**：`assembleRelease` 通过不代表包能用。被裁掉的 `@Serializable` 生成器、反射读取的 DTO、Jsoup 反射都会编译期无感、运行期崩。改 `proguard-rules.pro` 或引新库后，release APK 必须真机冒烟。

### 5.4 依赖更新（Dependabot）

- `.github/dependabot.yml` 每周一 06:00（Asia/Shanghai）检查 `github-actions`、`gradle`（`/android`）、`cargo`（`/rust`）。minor + patch 按生态分组；major 单独开 PR。
- `dependabot-auto-merge.yml` 在 `pull_request_target` 下只调用 `gh` 与 `dependabot/fetch-metadata`（不 checkout、不执行 PR 代码）。先等该 PR head SHA 的 `dependency-review.yml` 通过，再按生态等对应 CI：github_actions → `actionlint.yml`，gradle/cargo → `android-apk.yml`；全部成功后 `gh pr merge --squash`。major 只打标签不合并；`do-not-merge` 可跳过。
- 不要给 `main` 加要求 PR 的 branch protection：仓库走 Git Database API 直接更新 ref，保护规则会挡推送。
- Dependabot PR 拿不到签名 Secrets，release 构建按既有逻辑跳过；Rust/Kotlin 测试与 debug APK 仍完整运行。
- 自动合并会让远端 `main` 前进；合并后先 `git fetch` 查看远端改过的文件，下一次 API 推送前把 `LOCAL_BASE` 换成与远端内容等价的新本地基准，避免用旧版本覆盖刚升级的依赖。

### 5.5 提交后必须跟踪 CI

```powershell
& 'D:\SW\gh\gh.exe' run list --repo Gan332/app-wenku8-epub --workflow android-apk.yml --limit 3 --json databaseId,status,conclusion,headSha,url
& 'D:\SW\gh\gh.exe' run watch <runId> --repo Gan332/app-wenku8-epub --exit-status
& 'D:\SW\gh\gh.exe' run view <runId> --repo Gan332/app-wenku8-epub --log-failed
```

失败修复流程：读 `--log-failed` → 只修日志中的确切错误 → 本地 commit → 用 Git Database API 推送 → 跟踪新 run → 直到 `conclusion == "success"`。

## 6. 推送方式（重要）

本机 `git push` 在 Windows Schannel 下不可靠，**必须使用 GitHub Git Database API**：

1. `gh api repos/<repo>/git/ref/heads/main` 取当前 `parent` SHA
2. `gh api repos/<repo>/git/commits/<parent>` 取 `base_tree`
3. 对每个改动文件 `POST /git/blobs`（base64 内容）
4. `POST /git/trees`（`base_tree` + 文件树）
5. `POST /git/commits`（message + tree + parents）
6. `PATCH /git/refs/heads/main`（新 SHA）

`gh` 可执行文件：`D:\SW\gh\gh.exe`。已有脚本 `scripts/push-via-api.sh` 封装了以上 6 步：

```bash
# 首次推送（LOCAL_BASE = 内容等价于远端 main 的本地提交）
LOCAL_BASE=9bce89f bash scripts/push-via-api.sh

# 之后每次增量推送，LOCAL_BASE 用「上一次推送时本地对应的那个提交」
LOCAL_BASE=eee860e bash scripts/push-via-api.sh
```

### 6.1 API 推送会让远端 SHA 与本地分叉

API 创建的 commit SHA 与本地不同（内容等价，换行可能被归一化成 CRLF）。后果：

- `git merge-base --is-ancestor <remote> <local>` 会失败，不能用它判祖先。
- 不能用「远端 SHA == 本地 SHA」判断是否需要推送。
- 必须以**远端 tree** 作 `base_tree`，并以一个「内容等价的本地提交」作 diff 基准，否则会把 CRLF 差异回冲到本地内容上。

脚本已内置这个策略（`LOCAL_BASE` 环境变量），增量推送只需改这一个值。

### 6.2 其它已知坑

- `gh api ... --input -` + stdin 管道、bash 进程替换 `<(...)` 在本机 Git Bash 下不可用（`open /proc/<pid>/fd/63: cannot find the path`）。必须先把 JSON 写进临时文件再 `--input <文件>`。
- Node `spawnSync` 调 `gh.exe` 会偶发 `EBUSY`（安全软件锁文件），改用 bash 直接调用更稳定。
- 某个 `gh api` 响应可能为空导致 `unexpected end of JSON input`；先检查远端 SHA 是否已更新，再决定是否重试，避免重复提交。

## 7. 发版流程

0. 选预发布还是正式版：`v0.x.y-alphaNN` / `-betaNN` / `-rcN` 打 prerelease 标签，`v0.x.y` 才是正式版；版本号语义化、不覆盖已发布标签。
1. 更新 `android/app/build.gradle.kts`：`versionCode` +1，`versionName` 改为新版本。
2. 更新 `CHANGELOG.md`。
3. 新增 `docs/RELEASE_NOTES_vX.Y.Z.md`。
4. 更新 `README.md` 和 `android/README.md`。
5. 推送并确认 main 构建成功。
6. 创建 Release：

```powershell
& 'D:\SW\gh\gh.exe' release create 'v0.6.0' --repo Gan332/app-wenku8-epub --target 'main' --title '文库 EPUB 工坊 v0.6.0' --notes $notes
```

7. 跟踪标签构建，确认 APK 上传。
8. 核对 Release 资产：

```powershell
& 'D:\SW\gh\gh.exe' release view v0.6.0 --repo Gan332/app-wenku8-epub --json url,assets
```

## 8. 分支与提交信息

直接在 `main` 上工作；推送 main（含 PR）即触发 CI。仓库只使用 `main`，不要切回旧的 `develop` 分支。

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
  - `app/src/main/java/com/xyreader/reader/`：阅读器界面与 ViewModel（本工程阅读器上游）
  - `app/src/main/java/com/xyreader/archive/NovelPageSource.kt`：文字分页引擎
  - 升级时对照上游 `main`，注意本工程已按 §4.3 裁剪
- [dmzz-yyhyy/LightNovelReader](https://github.com/dmzz-yyhyy/LightNovelReader)
  - `api/web/`：数据源与探索页接口
  - `defaultplugin/wenku8/`：Wenku8 数据源实现（只借鉴，不引入其账号 Cookie/Ktor）
  - `data/bookshelf/`：书架模型与排序
  - `data/statistics/`：阅读时长与连续天数统计
  - 阅读器已于 0.13.0 移除，仅数据源与探索页思路仍可参考
- [MewX/light-novel-library_Wenku8_Android](https://github.com/MewX/light-novel-library_Wenku8_Android)
  - Wenku8 页面组织方式和阅读交互

只借鉴思路，不复制其旧 View 架构（XML、AsyncTask、自建图片缓存）。

## 10. 交付前自检

- [ ] `git status` 干净（除预期改动）
- [ ] 版本号已递增（发版时）
- [ ] `CHANGELOG.md` 与 Release Notes 已更新（发版时）
- [ ] 改动区域对应的守卫测试已通过；新增解析逻辑带夹具
- [ ] main 分支 Actions 成功
- [ ] 标签构建成功（发版时）
- [ ] Release 包含 `app-debug.apk`（发版时）
- [ ] 未引入新的密钥、Cookie、本地路径或构建产物

## 附录 A. 版本与依赖踩坑（历史）

### A.1 MiuiX 0.9.x

- 0.9.0 起 Maven 坐标改为 `miuix-ui` / `miuix-core`；旧坐标 `top.yukonga.miuix.kmp:miuix` 止于 `0.8.8`。
- `kmp.extra` 包整体删除，`SuperDialog` → `top.yukonga.miuix.kmp.overlay.OverlayDialog`。
- rc04 起图标改用可变字重符号集：`miuix-icons` → `miuix-icons-symbol`，`MiuixIcons.X`（`icon.extended`）移除，改为 `MiuixIcons.Symbol.X` + `rememberSymbolPainter(...)`；`Close` 在符号集中叫 `Close1`。
- `rememberLayerBackdrop(backgroundColor = surface)` 把底色绘制并进离屏录制，不要在 block 里手写 `drawRect(surfaceColor)`。
- 0.9.4 的 `TextStyles`（14 个字段）、`ThemeController`、`ColorSchemeMode`、`MiuixTheme` 签名未变；主题层无需为升级而改。

### A.2 SDK 37 与构建链

- `platforms;android-37` 不存在。SDK 37 起平台包带小版本号：基础包 `platforms;android-37.0`（`ApiLevel=37.0`、`IsBaseSdk=true`），`build-tools;37.0.0`。
- MiuiX 0.9.5-rc02 起 AAR 要求 `minCompileMinorSdk=2`，必须装 `platforms;android-37.2`，`compileSdk` 用新 DSL：

```kotlin
compileSdk { version = release(37) { minorApiLevel = 2 } }
```

- `targetSdk` 可以保持 36（当前如此），不必跟着 compileSdk 升。
- AGP 9.5.2 起强制 Gradle >= 9.9.x；`gradle-wrapper.properties` 与 workflow 的 `gradle-version` 必须一致。
