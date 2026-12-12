# 文库 EPUB 工坊

把 wenku8 公开轻小说整理为 EPUB 的**原生 Android 应用**：输入书籍或目录网址，选择章节后下载正文与插图，生成包含本地图片的 EPUB 3 文件，并可直接在应用内按页阅读。

应用为纯 Kotlin + Jetpack Compose + MiuiX，不需要 Node.js 服务，也不加载业务 WebView；WebView 仅用于 wenku8 登录与 Cloudflare 人机验证。

> 仅处理无需登录、付费或访问验证即可读取的公开页面。下载内容仅用于用户拥有合法使用权的个人离线阅读，并遵守源站条款。应用不绕过登录、付费墙、Cloudflare 验证或其他访问控制。

## 功能

- **阅读优先**：底部导航为阅读 / 书架 / 探索 / 设置，默认进入阅读首页
- **书架**：在线 Wenku8 书籍与本地 EPUB，卡片显示封面与书名；可折叠「置顶 / 全部」分组，支持按最近阅读 / 最近加入 / 书名 / 字数排序
- **探索**：首页 / 全部 / 分类三标签页，公开年/月榜、登录后榜单与标签行，行内横滑、全屏展开与筛选
- **搜索**：登录后搜索站内全量，未登录时自动回落到本地书目索引，断网可用
- **书籍详情**：作者、分类、连载状态、更新时间、全文字数、简介、标签与目录
- **EPUB 阅读器**（[XY reader](https://github.com/TerryYu12/xy-reader)，MIT）：按页排版、左右翻页与上下滚动、点击翻页、双击页内放大、捏合缩放
- **阅读界面**：目录抽屉（目录 / 书签双 tab）、书签增删、复制当前页文字、亮度调节、屏幕方向锁定、手势锁、沉浸式全屏
- **阅读设置**：纯黑 / 深灰 / 护眼黄 / 纯白背景，字体、字号、字重、行距、字间距、四向边距、首行缩进、章首另起一页、图片缩放与渲染质量
- **本地化**：内置 MiSans 字体，支持导入自定义 TTF / OTF / TTC
- **在线阅读**：按章抓取并分页，接近末尾自动追加章节，页进度单独保存并同步书架「上次阅读」
- **导出**：EPUB 保存到 `Download/EPUB`、系统分享，并保留历史任务以便重新阅读
- **哔哩轻小说书源**：详情、目录、正文、搜索与六类榜单 / 标签浏览；设置 → 阅读可切换书源
- **阅读统计**：总时长、今日时长、连续天数、每日时长与按书籍统计
- **应用更新**：正式版 / CI 构建双通道，CI 构建从 `ci-latest` 的 Actions 产物下载
- **分级设置**：概览、账号、网络、主题与外观、阅读器设置、阅读统计、书目缓存、配置导入导出、关于

## 下载与安装

main 上每次通过全部检查的构建都会覆盖到固定标签 `ci-latest`，地址不变：

```text
https://github.com/Gan332/app-wenku8-epub/releases/download/ci-latest/app-release.apk
https://github.com/Gan332/app-wenku8-epub/releases/download/ci-latest/app-debug.apk
```

- 只有单元测试与 Rust 测试**全部通过**的构建才会覆盖它，因此这个地址永远是能装的版本。
- 它是**预发布**（prerelease），不会顶掉 `v*` 正式版本的 Latest 标记。
- Release 说明里带当次提交号、versionName / versionCode 与两个 APK 的 SHA-256。

命令行安装（需要 `adb`）：

```powershell
Invoke-WebRequest -Uri 'https://github.com/Gan332/app-wenku8-epub/releases/download/ci-latest/app-release.apk' -OutFile "$env:TEMP\app-release.apk"
adb install -r "$env:TEMP\app-release.apk"
```

## 环境要求

构建 Android 应用需要：

- JDK 21
- Android SDK Platform 37.2（`platforms;android-37.2`）
- Android Build Tools 37.0.0
- Android NDK 27.2.12479018（编译 Rust 核心）
- Rust 工具链（仅 `rust/epub-core` 需要）

## 构建

**Android 编译、单元测试与 APK 全部由 GitHub Actions 完成**，不要在本地执行 Gradle 构建。主工作流位于 `.github/workflows/android-apk.yml`：

- 推送到 `main`（含 PR）：Rust `cargo test` + Kotlin 单元测试 + debug APK + 有签名 Secrets 时的 release APK + 上传 Artifact
- 推送 `v*` 标签：额外附加 APK 到 GitHub Release
- CI 用 `cargo-ndk` 生成 `libepub_core.so` 并打包进 APK

## 项目结构

```text
android/     原生 Kotlin、Compose、MiuiX 应用（当前主要发版对象）
rust/        EPUB 结构解析 Rust 核心，编译为 Android JNI 的 libepub_core.so
relay/       可选的自建 Cloudflare Worker 中继（供 Android 网络设置使用）
scripts/     推送与 CI 辅助脚本
docs/        发布说明与版本记录
```

## 安全与内容边界

- 只允许 wenku8 与哔哩轻小说白名单域名，阻止本机 / 内网地址，重定向后重新校验
- 会话 Cookie 使用 Android Keystore 加密保存；公开链路不携带会话 Cookie
- 不内置、不推荐任何第三方中继端点
- EPUB 解析限制解压体积与条目大小，并拒绝路径穿越

## 文档

- [`docs/RELEASE_NOTES_v0.19.0-alpha05.md`](docs/RELEASE_NOTES_v0.19.0-alpha05.md)：v0.19.0-alpha05 预发布（页面外框统一：页名单一来源、返回键不再退出 App）
- [`CHANGELOG.md`](CHANGELOG.md)：版本记录
- [`AGENTS.md`](AGENTS.md)：工程约定与构建 / 发布流程
- [`CONTRIBUTING.md`](CONTRIBUTING.md)：贡献指南
- [`SECURITY.md`](SECURITY.md)：安全策略

## 许可

代码采用 [MIT License](LICENSE)。内容权利归各自权利人所有；用户需自行确认下载和离线阅读的合法性。项目不提供访问控制绕过、账号共享、批量公开服务或云端同步。
