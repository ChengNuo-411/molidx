# molidx 发行指南

本文档记录从改代码到在 GitHub 发布一个新版本 APK 的完整流程。照着做即可，不需要记命令。

> 仓库：<https://github.com/Symphony-Dio/molidx>  
> 当前发布方式：GitHub Releases + APK 附件（源码通过 Git tag 对应版本）

---

## 0. 一次性准备

如果已经做过，可以跳过本节。

1. 安装 **Git for Windows**，PowerShell 里执行一次：

   ```powershell
   git config --global user.name "Symphony-Dio"
   git config --global user.email "你的 GitHub 邮箱"
   ```

2. 确认本地仓库已经连到 GitHub：

   ```powershell
   cd E:\moli\molidx-handoff\android
   git remote -v
   ```

   应该能看到 `origin https://github.com/Symphony-Dio/molidx.git`。如果看不到，执行：

   ```powershell
   git remote add origin https://github.com/Symphony-Dio/molidx.git
   ```

3. 确认 `.gitignore` 已忽略 `local.properties`、`*.keystore`、`*.jks`、`build/`、`.gradle/`，避免泄露签名和本机路径。

---

## 1. 升级版本号

打开 `app/build.gradle.kts`，修改：

```kotlin
defaultConfig {
    versionCode = 28          // 每次发布 +1，不能重复
    versionName = "1.8.1"     // 面向用户的版本号
}
```

规则：`versionName` 用 `主版本.次版本.修复版本`；`versionCode` 必须是比上次大的整数。

---

## 2. 写更新说明

在 `output/README-<版本号>.md` 写一份简短说明，并在 `README.md` 的「状态 → 最近更新」补一条。

GitHub Release 正文建议模板：

```markdown
## 更新内容
- 修复浮窗内选中文字后没有「复制」菜单的问题
- 浮窗对话 / 结果 / 候选 / 人格面板均支持长按选中后复制

## 安装
- 下载 `molidx-1.8.1.apk` 覆盖安装即可，数据保留
- Android 8.0 及以上

## 说明
- 当前 APK 使用 debug 签名构建，方便侧载体验
- 源码见本仓库，许可证 GPL-3.0
```

---

## 3. 本地构建与验证

### 3.1 通用命令（macOS / Linux / 已配置好 Gradle 的 Windows）

```bash
cd android

./gradlew assembleRelease
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

构建产物：

- `app/build/outputs/apk/release/app-release.apk`
- `app/build/outputs/apk/debug/app-debug.apk`

### 3.2 本项目当前 Windows 环境的命令

本机没有生成 Gradle wrapper，直接使用本机 Gradle 与 Android SDK：

```powershell
cd E:\moli\molidx-handoff\android
source /e/moli/.toolchain/env.sh   # 如果是 Git Bash
export ANDROID_USER_HOME='E:\moli\.android'

cmd /c "E:\moli\.toolchain\gradle-8.9\bin\gradle.bat --offline --no-daemon -x lintVitalRelease assembleRelease assembleDebug testDebugUnitTest"
```

看到 `BUILD SUCCESSFUL` 才算通过；如果失败，先修复错误，不要跳过测试发版。

### 3.3 发布前检查清单

- [ ] `testDebugUnitTest` 全部通过
- [ ] `assembleRelease` 成功
- [ ] `versionCode` 比上一版大
- [ ] `versionName` 与计划发布的一致
- [ ] 没有把 `local.properties` / keystore / API Key 提交进 Git
- [ ] 在真机上覆盖安装一次，验证升级后数据仍在
- [ ] 验证本次改动：查词、解题、浮窗手势、复制、授权、深色模式

### 3.4 验证 APK

```bash
# 查看版本号、包名
aapt2 dump badging app/build/outputs/apk/release/app-release.apk | findstr "package application-label"

# 记录 SHA-256，方便发版时核对
certutil -hashfile app\build\outputs\apk\release\app-release.apk SHA256
```

可选：把构造好的 APK 复制成发布文件名：

```powershell
copy app\build\outputs\apk\release\app-release.apk ..\output\molidx-1.8.1.apk
copy app\build\outputs\apk\debug\app-debug.apk ..\output\molidx-1.8.1-debug.apk
```

---

## 4. 提交代码

在 `android` 目录执行：

```powershell
git status
git diff --stat
git add -A
git commit -m "Release 1.8.1: fix overlay text selection copy"
git push origin main
```

检查：`git status` 应显示 `nothing to commit, working tree clean`。

---

## 5. 打标签（Tag）

Git tag 用来标记版本源码，**必须在推送 Release 前打 tag**：

```powershell
git tag -a v1.8.1 -m "molidx 1.8.1"
git push origin v1.8.1
```

确认已有标签：

```powershell
git tag --list
git ls-remote --tags origin
```

---

## 6. 在 GitHub 网页发布 Release

1. 打开 <https://github.com/Symphony-Dio/molidx/releases>，点击 **Draft a new release**。
2. **Choose a tag（标签）**：
   - 选择刚推上去的 `v1.8.1`；
   - 如果下拉里没有，就在输入框里输入 `v1.8.1`，点「Create new tag on publish」。  
     ⚠️ 不要选旧标签（如 `v1.8.0`），否则源码标签和 APK 版本会对不上。
3. **Release title**：填 `molidx 1.8.1`（或 `Molidx 1.8.1`）。
4. **Describe this release**：粘贴第 2 步的更新说明。
5. **Attach binaries**：把 `molidx-1.8.1.apk` 拖进附件框。
   - 建议同时上传 `molidx-1.8.1.apk` 的 SHA-256 到说明里；
   - debug 包不必上传，Release 只放正式包即可。
6. 确认：
   - [ ] 标签是新建的 `v1.8.1`
   - [ ] 附件是本次构建的 APK（版本号一致）
   - [ ] 没有勾选错成旧标签
   - [ ] 说明里没有本机路径 / API Key
7. 点击 **Publish release**。

> 小坑：如果先发布了一个 tag 写错的 Release，可以点该 Release 右上角编辑，改成正确的 tag 和标题，再保存；tag 本身在标签页里也可以删除重建。

---

## 7. 发布后检查

- 打开 <https://github.com/Symphony-Dio/molidx/releases/latest>，确认：
  - 标题、tag、APK 都能看到；
  - 下载 APK 后安装，版本号显示正确；
  - README 顶部 Release 徽章指向最新版；
- 通知用户更新时写清楚：**升级方式（覆盖安装）、数据是否保留、是否需要重新授权**。

---

## 8. 本次 v1.8.1 发布记录

- 版本：1.8.1（versionCode 28）
- 构建：release / debug / 单元测试均通过（21 项）
- 主要修复：浮窗窗口（Service 窗口）中没有系统文本选择菜单，改为浮窗自绘「复制 / 全选 / 剪切 / 粘贴」操作条，覆盖对话、结果、候选、人格四个面板。
- APK：`output/molidx-1.8.1.apk`
- 建议 tag：`v1.8.1`
- Release 标题：`molidx 1.8.1`

---

## 9. 常见问题

**Q：`./gradlew` 不存在？**  
本仓库没有提交 Gradle wrapper，使用本机 Gradle 或按 3.2 的命令执行；也可以执行 `gradle wrapper` 生成后再提交（需要网络）。

**Q：构建报 `SDK location not found`？**  
设置 `ANDROID_HOME`，或在 `android/local.properties` 写入 `sdk.dir=...`。不要提交这个文件。

**Q：上传 APK 提示过大？**  
Release 单个附件上限很高，一般 APK 25MB 左右没问题。不要把整个仓库或 `build/` 目录拖进附件。

**Q：想发 1.8.0 旧版怎么办？**  
不需要发旧版；只发最新可用版。旧 APK 留在本地备份即可。如果一定要留档，在同一 Release 的说明里注明「旧版，不推荐」，不要单独发布成推荐版本。

**Q：签名问题？**  
当前 release 复用 debug 签名，方便直接安装；不要把它当正式商店签名。以后要上架应用商店时，再配置自己的 release keystore，并避免泄露到仓库。
