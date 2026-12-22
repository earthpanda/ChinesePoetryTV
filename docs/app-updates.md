# 应用更新

应用进入前台时静默检查更新，设置页提供“检查更新”。检查只读取本仓库最新正式 Release 的 `update.json`；没有更新文件视为暂时没有更新。

更新文件地址：`https://github.com/earthpanda/ChinesePoetryTV/releases/latest/download/update.json`。

安装包使用 OkDownload 从同一仓库的 GitHub Release 官方地址下载。失败或取消后重新下载，不复用断点。安装前校验文件大小、SHA-256、包名、版本及签名，安装由系统确认。安装成功后新版本启动时清理下载文件。

## 发布准备

本机使用仓库外保管的签名材料，通过已忽略的 `keystore.properties` 配置 `storeFile`、`storePassword`、`keyAlias` 和 `keyPassword`。配置后 Debug 与 Release 使用同一证书；Release 构建缺少此配置时直接报错。签名材料、密码和本机来源路径不提交到仓库。

正式发布须沿用已核对的签名证书，递增 `versionCode` 和 `versionName`；版本名与标签、Release 标题、更新清单一致。先保留可用于升级验证的同包名、同签名低版本 APK，再构建正式包。

从实际签名 APK 生成更新文件：

```text
python tools/create_update_manifest.py --repository earthpanda/ChinesePoetryTV --tag v<版本名> --apk <签名APK> --aapt <aapt路径> --output <update.json路径>
```

将 APK 和生成的 `update.json` 放在同一正式 Release。代码提交或推送本身不会发布更新。没有正式 Release 和更新文件时，无法完成实际下载、安装升级验收。
