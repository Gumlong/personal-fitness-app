# 个人健身 App

一个用于记录训练、管理训练计划和追踪身体变化的中文 Android 应用。日历、计划、体重和健身相册可离线使用。需要复盘或分析照片时，可以用自己的火山方舟 API Key 连接豆包。

当前版本 **0.8.3**，支持 **Android 8.0（API 26）及以上**。

## 功能

- **日历与训练记录**。按天记录力量、有氧或休息。力量训练可记录重量、组数和次数。有氧计划可逐段记录坡度和配速。支持计时与手动补录时长，授权通知后可在通知栏查看计时。
- **训练计划与历史**。从离线动作库选择动作或添加自定义动作，保存常用计划，并从日历按计划训练。按本周、本月、本年或自定义日期范围查看训练记录、时长分布和单个动作的历史组次。
- **体重与健身相册**。记录体重、设定目标并查看趋势，按拍摄日期整理体态照。
- **AI 助手**。支持中文对话、餐食和动作照片分析、跨日期体态照对比，以及选定日期范围的训练复盘。复盘时可按需附带体重趋势，训练摘要和照片均可在发送前预览。

## 配置 AI 助手

1. 在火山方舟创建自己的 API Key，并开通所需的豆包视觉模型。 [获取 API Key](https://console.volcengine.com/ark/region:cn-beijing/docs/api-key)
2. 在 App 中打开 **AI 助手 → 模型设置**，填入 API Key。点击 **获取模型列表** 和 **选择模型**，也可以手动输入模型 ID 或推理接入点 ID。
3. 点击 **测试连接** 检查图文调用权限，然后点 **保存**。目录中出现的模型仍需账号开通和密钥授权。

训练、体重、相册和聊天记录保存在设备上。API Key 使用 Android Keystore 管理的密钥加密保存。AI 聊天会向火山方舟发送当前消息及所需的近期对话文字，训练摘要和照片由你选定并确认后发送。照片发送副本会压缩并移除位置等原始元数据。

## 配置 训练动图
把Exercises Dataset里的 images 和 videos 两个文件夹一起压成 ZIP，再到「动作库 → 导入素材 ZIP」选择它。也可以直接把数据集zip一起压进去，让 App 读取原库的素材署名。

## 从源码运行

项目使用 Kotlin、Jetpack Compose、Material 3 和 Room。用 Android Studio 打开项目根目录，安装 Android SDK Platform 36 和 Build-Tools 35.0.0，将 Gradle JDK 设为 17 或 21。连接 Android 手机或启动模拟器，在 Android Studio 里运行 `app`。

也可以在项目根目录使用自带的 Gradle Wrapper。

```powershell
# Windows
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

```bash
# macOS / Linux
sh ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。连接设备或模拟器后，可用同一 Wrapper 执行 `:app:connectedDebugAndroidTest`。

## 动作演示

在训练计划中点「添加动作」进入动作库，使用「有演示」筛选能查看预览图或动图的动作。从计划编辑和正在记录的训练中，也可打开「动作演示」。版本 0.7.0 内置 7 个动作的预览和 GIF，包括卧推、硬拉、杠铃深蹲、高位下拉、器械腿屈伸、引体向上和俯卧撑。内置和导入的演示都可以离线播放。 [内置媒体署名与许可](app/src/main/assets/exercise-media/LICENSES.md)

在动作库点「导入素材 ZIP」，从手机选择你有权使用的素材包。导入的素材保存在手机上。

示例素材包。杠铃平板卧推的动作 ID 是 0025，可以在动作详情里查其他动作的 ID。

```text
动作素材.zip
├── images/
│   └── 0025.jpg
└── videos/
    └── 0025.gif
```

压缩包可有外层目录，预览图和 GIF 任选其一也能导入。预览支持 .jpg 或 .jpeg，文件名也可用 0025-demo.jpg 和 0025-demo.gif。用素材原有的四位动作 ID，保留前导零。

## 动作库来源

离线动作库收录 1,324 个动作，资料来自 Hasan Emir Yıldırım 的 Exercises Dataset，随项目保留原始许可。 [上游项目](https://github.com/hasaneyldrm/exercises-dataset) · [动作数据许可](app/src/main/assets/exercises-data-LICENSE.txt)
