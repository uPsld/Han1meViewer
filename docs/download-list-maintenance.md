# 下载清单的跨版本维护

[手机使用方法和 JSON 示例](download-list.md) · [1.7.6 清单版代码差异](https://github.com/uPsld/Han1meViewer/compare/72360031242785e2c0e7539911d35c665748f984...74ed2117822ba15823274b953abf71903afede32)

本功能在 Android 客户端内实现。用户在详情页选片，手机记录待导出和已导出两种状态。电脑接收片名、详情页链接和网页编号。手机不向电脑同步播放进度、下载结果或登录信息。

## 下一次跟进上游

- **继续维护这个 fork** 时，优先把新版上游合入已有功能分支，在临时分支解决冲突并验证。已有清单代码的分支无需重复打补丁。
- **从干净的新版本重新移植** 时，基线为上游 1.7.6 正式版 `7236003`，清单版为 `74ed211`。移植要取两点间的完整差异，包含应用、测试、构建配置与工作流。
- **先检查存储兼容性**。核对新版的 `MiscellanyDatabase` 版本、站点映射和备份格式，再检查详情页、导航和 Compose 回调。上游若已改名，按下面的职责和函数名定位新位置。

在干净的目标版本检出目录中，可用以下命令生成并预检补丁。已有 `download-list.patch` 时可直接从 `git apply --check` 开始。请在独立工作分支操作。

```bash
git fetch https://github.com/uPsld/Han1meViewer.git feature/download-list
git diff --binary --full-index 72360031242785e2c0e7539911d35c665748f984 74ed2117822ba15823274b953abf71903afede32 -- app buildSrc .github/workflows/download-list.yml .gitignore > download-list.patch
git apply --check download-list.patch
```

预检通过后执行 `git apply download-list.patch`，再运行 `git diff --check` 和 `git status --short`，同时检查新增文件。如果预检失败，在独立分支按下表合并冲突，保留新版原有逻辑。补丁仅包含应用、测试和构建流程。说明文档单独存放。

## 代码接入点

下表中的 Kotlin 路径相对于 `app/src/main/java/com/yenaly/han1meviewer/`。

| 位置 | 应保留的行为 |
| --- | --- |
| `ui/video/screen/VideoIntroductionScreen.kt` 与 `VideoTabScreens.kt` | 在收藏旁插入 `downloadListAction`。仅在线详情加载成功且编号有效时展示。切换影片或版本后重新观察对应条目。长按进入清单。 |
| `ui/video/screen/VideoRouteContent.kt`、`VideoRouteHostScreen.kt`、`ui/video/viewmodel/VideoViewModel.kt` | 传递 `onOpenDownloadList`，按编号与当前版本增删或移回待导出。保持原有手机本地下载、收藏与播放列表逻辑独立。 |
| `ui/navigation/MainRoutes.kt`、`MainNavHost.kt` 和 `ui/library/screen/ContentLibrary{Entry,Screen}.kt` | 同时接入长按打开的独立路由与内容库的免登录入口。内容库适配单双栏。两处点击条目都传 `VideoRoute(code, version = version)`，第二个位置参数是 `localUri`。 |
| `logic/model/HanimeVideo.kt` | `withVersion` 同时更新版本键和播放地址。版本下架时回退到当前页面的默认版本。 |
| `ui/downloadlist/` | `DownloadListScreen` 管理分栏、搜索、多选、保存和分享。`DownloadListViewModel` 在后台整理搜索文本，启动系统文件选择器前固定本次选择。 |
| `logic/downloadlist/` | `DownloadListItem` 和 `DownloadListDao` 负责本地记录，`DownloadListStore` 负责站点过滤与事务，`DownloadListExport.kt` 定义文件的三个字段。 |
| `logic/dao/MiscellanyDatabase.kt`、`logic/BackupManager.kt` | 注册实体、DAO、迁移和完整备份中的 `downloadList`。 |
| `app/src/main/res/` | 保留两枚 `ic_download_list_*` 图标。默认繁中、简中、英文和日文均需合入 `download_list.xml`、`download_list_action.xml` 和 `strings.xml` 里的入口描述。 |

## 数据库与升级

1. 清单与原有关键帧共用 `miscellany.db`。`Migration1To2` 只新增 `download_list` 表，保留旧表。主键是 `(sourceUrl, version)`，重复加入使用 `IGNORE`，避免冲掉已导出状态。单版本的键为 `main`。
2. 如果上游也已使用版本 2 且表结构不同，选择更高的共同目标版本。检查旧库中实际存在的表、列和主键，为每种历史结构补齐迁移并注册迁移链。不要清库，也不要用 `CREATE TABLE IF NOT EXISTS` 掩盖已存在表的主键差异。尤其要核对早期试验版以 `(videoId, version)` 为主键的情况。
3. 当前 `watchUrl` 使用 `HanimeConstants.ANIME_URL.first()` 统一主站和镜像，并单独识别 `HANIME_URL[3]`。站点数组重排时核对这两处。若规范域名变化，应迁移旧地址或保留等价映射，防止清单被站点过滤隐藏。
4. 完整备份缺少 `downloadList` 或其值为 `null` 时保留现有清单，空数组才表示清空。精简导出沿用现有数据库结构。新记录不再采集作者、简介、标签和上传日期，旧记录可继续读取，旧资料不进入交换文件。

## 交换格式和保存语义

文件顶层是非空数组，每项只有三个字符串。导出器显式构造 `DownloadListExportEntry`，请勿直接序列化数据库实体。旧版带 `schemaVersion` 和 `items` 的文件可在手机上重新导出。若以后电脑端需要兼容旧文件，可取 `items[].title` 作为 `fileName`，并保留 `sourceUrl` 与 `videoId`。

以下 JSON Schema 用于检查文件结构。还需逐项确认链接中 `v` 的值与 `videoId` 字符串完全一致。

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "type": "array",
  "minItems": 1,
  "uniqueItems": true,
  "items": {
    "type": "object",
    "additionalProperties": false,
    "required": ["fileName", "sourceUrl", "videoId"],
    "properties": {
      "fileName": { "type": "string", "minLength": 1 },
      "sourceUrl": { "type": "string", "pattern": "^https://(hanime1[.]me|javchu[.]com)/watch[?]v=[0-9]+$" },
      "videoId": { "type": "string", "pattern": "^[0-9]+$" }
    }
  }
}
```

- 文件选择器使用 `CreateDocument("application/json")`。选中项优先，其次是当前标签下的搜索结果。保存过程中不要改用实时列表。
- 以三个输出字段的组合去重，保留首次出现的顺序。文件保存提示显示实际写出的条数。手机仍按版本分别跟踪，因此选中两个版本且三项内容一样时会写出一条，两个已选版本都标为已导出。
- 输出流成功关闭后，事务才按原始选择回写 `exportedAt`。更新与删除同时匹配原有 `addedAt` 和旧的 `exportedAt`，防止旧操作影响删除后重加的记录。取消选择、打开失败、写入失败或关闭失败均不标记。文件与数据库无法共同提交，文件写完但数据库更新失败时应允许重导。
- 电脑端可按 `videoId/文件名.视频扩展名` 与 `videoId/文件名.nfo` 同目录保存。落盘前处理 Windows 路径字符、保留名和重名。若需要额外资料，由电脑端在下载时获取并本地保存。精简文件不能区分同一详情页的不同版本。

## 固定签名

清单版由 `HA1_VERSION_SOURCE=list` 选中。沿用 debug 构建任务，关闭调试，使用独立包名 `com.yenaly.han1meviewer.list` 和 `src/list/res` 的启动器名称。版本名形如 `1.7.6-list+5`，版本号取工作流的 `GITHUB_RUN_NUMBER`。同一运行重试不增加版本号。迁移工作流或仓库时需要延续版本号，以免回退。普通调试包和上游正式包保持原配置。清单版跳过上游安装提示，手动检查更新会打开本 fork 的构建记录。

1. 在仓库的 [Settings → Secrets and variables → Actions](https://github.com/uPsld/Han1meViewer/settings/secrets/actions) 中，用 **New repository secret** 分别保存下表两项。只粘贴文件内容，勿把私钥、密码或备份文件放入 Git、工作流代码、日志、聊天或构建产物。

   | Secret 名称 | 内容 |
   | --- | --- |
   | `LIST_KEYSTORE_BASE64` | 清单版专用 PKCS#12 密钥库的 Base64 全文，别名 `download-list` |
   | `LIST_KEYSTORE_PASSWORD` | 该密钥库和私钥的密码 |

2. 维护者应另行安全备份两项内容。GitHub 无法回显已存的 Secret。旧的临时调试签名不能代替这把密钥。丢失后新密钥签出的 APK 无法直接覆盖现有安装。只允许可信人员修改 Actions 和推送代码。
3. 日常更新推送至 `feature/download-list`。首次添加密钥后如需立即生成安装包，打开最新运行，选择 **Re-run all jobs**。独立签名任务只下载本轮已测试的构建输入，不检出代码。缺少两项时只保留待签名输入，缺少其中一项、密码错误或指纹不符都无法发布安装包。
4. 仅安装 `Han1meViewer-list-数字-signed.apk`。使用 Android SDK 的 `apksigner verify --verbose --print-certs 文件名.apk` 验证。清单版公开证书 SHA-256 为 `f48a88e9074da224952fc784c81a069a8f8e19996aa2fea5e5027f96573588bc`。证书指纹应保持不变，每次构建的 APK 文件校验值可变化。

## 发布前验证

[GitHub Actions 工作流](../.github/workflows/download-list.yml) 使用 JDK 21。默认监听 `feature/download-list` 的代码推送，纯 Markdown 改动会跳过构建。迁移到其他分支时同步修改触发条件。APK 上传与模拟器测试是独立步骤，确认两项各自的结果。

| 检查 | 预期结果 |
| --- | --- |
| `DownloadListTest` | 校验三个字段的精确集合、前导零、Unicode、旧记录、跨站点、去重顺序、写入及关闭异常。 |
| `DownloadListDeviceTest` | 旧库升级后能读取原关键帧。用合成的旧版完整备份检查待导出、已导出和版本键。取消保存不改状态，系统内容 URI 可写，重导与移回有效。 |
| `DownloadListScreenTest` | 从已导出页点回保存的版本，勾选移回待导出，再次看到对应条目。 |
| 手动回归 | 两个入口均能打开。检查切站、搜索后部分导出、分享、重启持久化、旧备份恢复，以及同签名覆盖安装后的两类状态。 |

在已配置 Android SDK、调试版 Google Services 文件及模拟器的环境中可复现以下检查。

```bash
bash gradlew :app:testDebugUnitTest :app:assembleDebug
bash gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.yenaly.han1meviewer.logic.downloadlist
```

以上两条命令默认验证普通调试包。复现清单版还需按工作流设置 Firebase 占位包名、`HA1_VERSION_SOURCE` 和 `GITHUB_RUN_NUMBER`。签名前的临时 APK 只用于测试。旧版迁移与覆盖安装见[首次安装说明](download-list.md#第一次安装hani-清单)。
