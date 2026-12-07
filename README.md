# 个人健身 Android App

App 提供离线训练日历。点日期后可以记录力量、有氧或休息，给力量训练添加组次并点选常用重量或填写自己的重量。今天的新训练可开始、暂停或继续计时，保存时填入已计时长。允许通知后，后台计时可在通知栏查看，点通知返回记录页。旧训练可以手动补录分钟和秒。

## 运行

用 Android Studio 打开本目录，选择 JDK 17 或 21 作为 Gradle JDK，安装 Android SDK Platform 36 和 Android SDK Build-Tools 35.0.0。连接 Android 8.0 或更新版本的手机，选中 `app` 运行配置后运行。

Windows 终端可以使用项目自带的 Gradle Wrapper。有 Android 设备或模拟器时可运行最后一条命令。

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat connectedDebugAndroidTest
```

调试 APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。

本机已准备好项目内的 SDK 和 Gradle 缓存。现有电脑可从项目目录离线重建。

```powershell
$fitnessTools = Join-Path $PWD '.toolchain'
$env:JAVA_HOME = Join-Path $env:USERPROFILE '.jdks/graalvm-jdk-21.0.7'
$env:ANDROID_HOME = Join-Path $fitnessTools 'android-sdk'
$env:ANDROID_USER_HOME = Join-Path $fitnessTools 'android-user-home'
$env:GRADLE_USER_HOME = Join-Path $fitnessTools 'gradle-user-home'
$fitnessGradle = Join-Path $fitnessTools 'gradle-8.13/bin/gradle.bat'
$fitnessInit = Join-Path $fitnessTools 'google-maven-mirror.init.gradle'
& $fitnessGradle --init-script $fitnessInit --offline :app:testDebugUnitTest :app:assembleDebug
```

## 从哪段代码开始看

1. `WorkoutCalendarScreen.kt` 根据选中日期展示当日训练。
2. `WorkoutEditor.kt` 用 Compose 状态保存正在填写的表单，再提交一条训练记录。
3. `WorkoutRepository.kt` 在 Room 事务里保存记录和组次。Room 的数据流变化后，日历和统计会随之更新。
4. `WorkoutCalendarTest.kt` 用实际日期验证月历边界和混合训练的计数。

## 试用验收

同一天保存一场力量训练和一场跑步。有氧和力量应各计 1 天，训练总天数应为 1 天。关闭 App 后重新打开，所填记录仍应可查。休息日可以独立标记，改成训练前会提示确认。
