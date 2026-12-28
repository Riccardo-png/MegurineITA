# 第三方组件许可声明（THIRD_PARTY_NOTICE）

本项目主体依据 `LICENSE` 以 **AGPL-3.0** 开源。本文件列出项目源码与构建配置中导入的、许可证**不是 GPL-3.0 / AGPL-3.0** 的全部第三方组件及其许可证信息。

- 判定口径：许可证非 `GPL-3.0` / `AGPL-3.0` 的依赖均列入，包含 Apache-2.0、MIT、EPL-1.0、Public Domain 等；`android.*` 为 Android SDK 平台接口，不属于导入的第三方组件。
- 版本依据：`app/build.gradle.kts`、`gradle/libs.versions.toml`、`settings.gradle.kts`，以及 `:app:dependencies --configuration releaseRuntimeClasspath` 的实际解析结果。
- 许可依据：各依赖在 Gradle 缓存中的 POM 许可字段、父 POM 许可字段及上游 `LICENSE` 文本。
- 核查日期：2026-12-29。

## 一、随应用分发的运行时组件（Apache-2.0）

| 组件 | 版本 | 许可证 | 引入方式与用途 | 版权 / 上游 |
| --- | --- | --- | --- | --- |
| AndroidX Core / Activity / Lifecycle / Compose / NavigationEvent / DocumentFile / Media / ProfileInstaller / SavedState / Startup / Tracing / Window / Annotation / Collection / Arch Core / CustomView / Emoji2 / ExifInterface / Graphics / Interpolator / VersionedParcelable | `1.0.0` – `1.19.0`（Compose `1.13.0`，BOM `2026.11.01`） | Apache-2.0 | `app/build.gradle.kts` 直接依赖及其传递依赖；UI、生命周期、文档访问等基础能力 | The Android Open Source Project / https://developer.android.com/jetpack/androidx |
| AndroidX Media3（common、container、database、datasource、decoder、exoplayer、extractor、session） | `1.11.0` | Apache-2.0 | 直接依赖；播放器与媒体会话 | The Android Open Source Project / https://github.com/androidx/media |
| Kotlin 标准库与 KotlinX（stdlib、coroutines、collections-immutable、serialization） | `2.5.0` / `1.9.0` / `0.5.2` / `1.13.0` | Apache-2.0 | 编译器与传递依赖；协程、不可变集合、序列化 | JetBrains / https://github.com/JetBrains/kotlin |
| JetBrains Compose Multiplatform 与 AndroidX KMP 桥接（`org.jetbrains.compose.*`、`org.jetbrains.androidx.*`） | `1.13.0` / `2.11.0` | Apache-2.0 | Miuix 传递依赖；跨端 Compose 运行时 | JetBrains / https://github.com/JetBrains/compose-multiplatform |
| Miuix（ui、material、blur、squircle、preference、glass、icons-symbol、nav、core） | `0.9.5-rc07` | Apache-2.0 | 直接依赖（`top.yukonga.miuix.kmp` 或本地 `includeBuild`）；界面组件库 | compose-miuix-ui / https://github.com/compose-miuix-ui/miuix |
| OkHttp / Okio | `3.14.9` / `1.17.2` | Apache-2.0 | 直接依赖及传递依赖；HTTP 客户端 | Square / https://github.com/square/okhttp |
| Guava（guava、listenablefuture、failureaccess） | `33.3.1-android` / `1.0` / `1.0.2` | Apache-2.0 | 传递依赖；并发与集合工具 | Google / https://github.com/google/guava |
| Reorderable | `3.1.0` | Apache-2.0 | 直接依赖；列表拖拽排序 | Calvin Liang / https://github.com/Calvin-LL/Reorderable |
| HyperNotification Focus API | `1.4` | Apache-2.0 | 直接依赖；焦点通知能力 | xzakota / https://github.com/xzakota/HyperNotification |
| Poko Annotations | `0.23.2` | Apache-2.0 | 传递依赖；编译期注解 | Drew Hamilton / https://github.com/drewhamilton/Poko |
| JSpecify / JetBrains Annotations | `1.0.0` / `23.0.0` | Apache-2.0 | 传递依赖；空安全注解 | JSpecify / JetBrains |
| Lyrico / Lyrico-Plugins | `1.8.0` / `0.8.0` | Apache-2.0 | 非 Gradle 依赖；歌词插件运行时按 Lyrico 插件 API 5 / Host API 5 规范实现：`assets/plugin.js` 的 `window.__lyricoPlatform` 兼容层、`music/lyrics/LyricoRuntime.kt`、`LyricoPlugins.kt`、`LyricoLyrics.kt`、`LyricoI18n.kt`，并兼容 Lyrico-Plugins 插件包 | Replica0110 / https://github.com/Replica0110/Lyrico |

## 二、随应用分发的运行时组件（MIT）

| 组件 | 版本 | 许可证 | 引入方式与用途 | 版权 / 上游 |
| --- | --- | --- | --- | --- |
| MaterialKolor material-color-utilities | `6.1.0` | MIT | Miuix 传递依赖；动态配色 | Jordon de Hoog / https://github.com/jordond/materialkolor |
| Shizuku API（api、aidl、provider、shared） | `13.1.5` | MIT | 直接依赖；特权服务与 AIDL 接口 | Rikka / https://github.com/RikkaApps/Shizuku-API |

## 三、仅测试环境使用（不随 release APK 分发）

| 组件 | 版本 | 许可证 | 引入方式与用途 | 版权 / 上游 |
| --- | --- | --- | --- | --- |
| JUnit | `4.13.2` | EPL-1.0 | `testImplementation`；单元测试框架 | JUnit / https://junit.org/junit4/ |
| JSON-java（`org.json:json`） | `20240303` | Public Domain（JSON-java License） | `testImplementation`；测试环境 JSON 实现 | Douglas Crockford / https://github.com/stleary/JSON-java |

## 四、仅构建期使用（不随 release APK 分发）

| 组件 | 版本 | 许可证 | 引入方式与用途 | 版权 / 上游 |
| --- | --- | --- | --- | --- |
| Android Gradle Plugin | `9.5.3` | Apache-2.0 | `settings.gradle.kts` 插件；Android 构建 | Google / https://developer.android.com/studio |
| Kotlin Compose Compiler Gradle Plugin | `2.5.0` | Apache-2.0 | `plugins` 块；Compose 编译 | JetBrains / https://github.com/JetBrains/kotlin |
| foojay-resolver-convention | `1.0.0` | 缓存 POM 未声明 `licenses` 字段 | `pluginManagement` 插件；Gradle JDK 工具链解析 | Gradle / https://github.com/gradle/foojay-toolchains |

## 五、协议兼容性与分发义务

1. **Apache-2.0、MIT、Public Domain 与 AGPL-3.0 兼容**，可作为聚合作品的一部分随本项目分发；分发时须保留各组件的版权声明、许可文本及上游 `NOTICE`（若有），并说明对原始代码所做的修改。Apache-2.0 另附专利授权及专利诉讼终止条款。
2. **EPL-1.0 与 GPL-3.0 / AGPL-3.0 不兼容**（EPL-1.0 的次级许可条款与 GPL 的整体覆盖要求冲突）。JUnit 仅通过 `testImplementation` 引入，不进入发布产物，因此不构成分发层面的协议冲突；若后续将 JUnit 打入分发物，需先行替换或调整依赖范围。
3. `app/build.gradle.kts` 的 `packaging.resources.excludes` 当前排除了 `META-INF/LICENSE*`、`META-INF/NOTICE*` 等元数据文件，发布 APK 内不逐项附带各依赖的原始许可文本。分发 APK 时应随附本文件与所列许可证全文，以履行上述保留义务。

## 六、许可证全文参考

- Apache License 2.0：https://www.apache.org/licenses/LICENSE-2.0
- MIT License：https://opensource.org/licenses/MIT
- Eclipse Public License 1.0：https://www.eclipse.org/legal/epl-v10.html
- JSON-java License：https://github.com/stleary/JSON-java/blob/master/LICENSE
- Lyrico：https://github.com/Replica0110/Lyrico
- Lyrico-Plugins：https://github.com/Replica0110/Lyrico-Plugins
