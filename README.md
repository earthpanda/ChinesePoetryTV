# 诗词 TV

面向 Android TV 的中华诗词应用。

Android Studio 工程使用 Kotlin、Android View/XML、ConstraintLayout、ViewBinding、Leanback RecyclerView、ViewModel、StateFlow 和 Room。

首页提供今天与明天的诗词日历，以及飞花、学习、主题、作者四个分区。学习含诗词接龙、小学、初中、高中和课外名篇。作者使用姓名书签，完整目录覆盖全部作品署名。顶部为发现、我的、搜索和设置，获焦即在当前页面切换内容；我的包含收藏与阅读记录，设置可选择阅读字号。详情页居中排版，长篇可滚动。具体布局与配图待办见 [首页说明](docs/home-layout.md)。

飞花令提供 60 个题字、1619 个完整诗联填字关卡，按空缺数量递增，支持随机挖空、提示与答案倒计时。诗词接龙直接开始每轮 20 题，按原诗整联混合挖空上句或下句；答对直接继续、答错显示红绿反馈后自动继续。阅读页支持本地收藏和固定页脚。详细规则见 [阅读与练习说明](docs/interactive-practice.md)。首尾相接与多人对战尚未实现。

## 内容

采用 JSON 维护源数据、预置 SQLite 供应用按需读取的方式，完整说明见 [数据说明](data/README.md)。当前收录443篇，提供26位诗人选篇及17类题材和情怀主题，全部作品署名与古籍出处均可从作者目录进入。

按“人教版教材 > 有明确出版信息的底本 > 权威文本”复核全部443篇：309篇采用人教版教材、41篇采用具名出版底本、93篇采用原典或权威完整录文。198篇既有正文涉及字句、选文范围或标点调整，另补入教材《晚春》；原作品ID保留。变更数量包含版本统一，不等于错字数量。逐篇来源、修改前后与证据范围见[全库校对记录](docs/text-review-2026-12-23.md)。

## 构建

安装 JDK 17、Android SDK 35、Python 3.10+，在 Android Studio 打开本目录。通过 IDE 配置 SDK 或在不提交的 `local.properties` 中设置 `sdk.dir`。

```text
python tools/build_content_database.py
gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest --no-daemon
```

Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`，正式包位于 `app/build/outputs/apk/release/app-release.apk`。Debug 与 Release 沿用同一正式签名，本机签名配置不提交。正式安装包及 `update.json` 从[最新 Release](https://github.com/earthpanda/ChinesePoetryTV/releases/latest)获取，发布与更新流程见[应用更新说明](docs/app-updates.md)。

构建、数据校验及指定设备实测结果见 [2026-12-21 验证记录](docs/validation-2026-12-21.md)。

搜索、收藏、最近阅读及学习、主题、作者下的正文列表共用三列诗词卡片，横排文字单行、超长省略，文字区域固定；分类目录与正文列表按每页 20 条加载并缓存。最新文本修订和待核范围见 [文本续校记录](docs/text-review-2026-12-23.md)，列表验证见 [资料分页记录](docs/validation-library-pagination-2026-12-21.md) 和 [首次滚动分析](docs/validation-first-scroll-2026-12-21.md)。各日期记录描述对应构建，早期原型的功能边界不代表当前版本。
