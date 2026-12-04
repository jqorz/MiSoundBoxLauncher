# MiSoundBoxLauncher

小爱触屏音箱 **LX04**（`mi_lx04`，Android 8.1）上的"应用列表"：接在原版桌面
"技能 → 英语绘本"磁贴上的第三方应用列表，**不修改原版桌面**。

标准的 Gradle Android 工程（Kotlin DSL、AGP 8.9.3、Gradle 8.13），可以直接用 Android Studio 打开。

## 功能

- 技能 → 英语绘本 → 应用列表；点列表项启动对应 App。
- 长按列表项：普通应用 → 直接打开系统的卸载确认；
  预装应用（`/vendor/app` 下的 bilibili、爱奇艺等）系统不允许卸载，只弹一条 toast 提示。
- 隐藏名单在 `app/src/main/res/values/arrays.xml`，默认隐藏桌面本身和 **小寻**（`com.xiaoxun.xun`）。
- 列表范围：所有带桌面图标的应用，但不包括 `/system` 下的系统自带应用。
- 应用安装、卸载后列表自动刷新，列表停在屏幕上时也一样（比如用 adb 安装）。

已在设备上实测：磁贴打开列表、启动应用、长按卸载普通应用后列表自动刷新、adb 安装和卸载应用时列表自动刷新。

## 开发

用 Android Studio 打开项目根目录即可。需要 JDK 17+（`JAVA_HOME`）。

```bash
./gradlew assembleRelease    # app/build/outputs/apk/release/app-release.apk，正式包
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
```

- **debug 和 release 是同一个包名、同一把签名**：Android Studio 里直接点 Run 就会覆盖音箱上正在用的那份，
  改完代码马上能看到效果。前提是音箱上已经用 `install.sh` 装过一次——在那之前包名还属于
  vendor 里的英语绘本，签名不同，装不上。
  如果想要一个和正式版并存的测试版，给 debug 加上 `applicationIdSuffix` 并改用 debug 签名即可。
- 包名、版本、签名、lint 配置都在 `app/build.gradle.kts`。
- **隐藏更多应用**：把包名加进 `app/src/main/res/values/arrays.xml`
  （包名用 `adb shell pm list packages -f` 查），然后 `bash install.sh --no-reboot`。

## 安装 / 更新 / 卸载

需要 adb（`D:\Coding\SDK\platform-tools`，或用 `ADB=` 指定），adbd 以 root 运行
（`adb shell id` 显示 `uid=0`），根分区可以重挂为读写。

```bash
bash install.sh              # 构建 + 安装 + 重启（首次安装用这个）
bash install.sh --no-reboot  # 构建 + 安装，立即生效（已经装过时用这个）
bash install.sh --no-build   # 直接安装已经构建好的 APK
bash uninstall.sh            # 移除并重启，原来的英语绘本恢复
```

首次安装必须重启：包管理器只在开机时扫描 `/system/app`。

## 原理

1. 原版桌面的磁贴目标是写死在代码里的常量（`SkillPath`、`HomeVM` 静态初始化），
   没有配置文件可改。
2. "英语绘本"磁贴的实际行为是**启动包名为 `com.gkid.gkidshow` 的应用**：
   `thirdparty://gkid/home/auto_mode_false` → `ThirdPartySchemaHandler` →
   `AppStoreApi.handleAppWithPkgName()` → `ThirdPartyAppProxy.startApp()` →
   `getLaunchIntentForPackage("com.gkid.gkidshow")`。
3. 所以这个应用的包名故意就叫 `com.gkid.gkidshow`。原来的英语绘本应用预装在只读的
   `/vendor/app/gkid`；开机时包管理器先扫 `/system/app` 再扫 `/vendor/app`，同名包后者被
   当作重复跳过（日志 `Application package com.gkid.gkidshow already installed. Skipping duplicate.`）。
4. `versionCode` 设为 int 最大值，保证通过桌面的应用商店版本检查
   （已安装版本 ≥ 商店版本才会启动，否则进入已失效的下载流程）。

## 注意事项

- **签名**：`keystore/misoundbox-launcher.jks`（PKCS12，别名 `misoundbox`，库口令和密钥口令都是
  `misoundbox`；RSA 2048 位，有效期到 2056-11-26）。这是本项目自签名的密钥，不是小米的签名。
  构建时从 `keystore.properties` 读取口令，debug 和 release 两个构建都用它。
  升级必须继续用这把钥匙，否则系统拒绝覆盖安装；
  请把 `keystore/` 和 `keystore.properties` 一起备份。
- `targetSdk` 保持 27（只装在 Android 8.1 的音箱上，不上架），所以关掉了 lint 的
  `ExpiredTargetSdkVersion` 检查，否则发布构建会失败。
- 系统更新（OTA）会覆盖 `/system`，应用列表会随之消失，桌面恢复为原样。
- 原来的英语绘本应用已被同名接管，无法再打开。
- bilibili / 爱奇艺磁贴保持原样：它们在原版桌面里是打开桌面内置的视频页，不是启动 App。
- 如果预装应用通过其它方式（比如 adb）被卸载，可以这样恢复：`adb shell cmd package install-existing <包名>`。
- 按桌面代码，启动这个包名时会走原英语绘本（GKID）的处理器并发一个"释放摄像头"事件，
  这是该磁贴原本就有的行为，实测未发现影响。

## 目录

```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/    Gradle 工程文件
app/                                  应用模块
  build.gradle.kts                    包名、版本、签名、lint 配置
  src/main/AndroidManifest.xml
  src/main/java/com/gkid/gkidshow/MainActivity.java
  src/main/res/                       布局、文字、隐藏名单（values/arrays.xml）
keystore/                             签名密钥和证书
keystore.properties                   密钥口令，构建时读取
install.sh, uninstall.sh              安装到音箱
```

## 为什么不改桌面

直接修改桌面 APK 的方案试过并放弃了：重新签名后不再是平台签名，桌面启动时崩溃
（丢失一个不能进白名单的系统权限），而且看不到设备上的小米账号。没有配置文件可以改磁贴目标。
