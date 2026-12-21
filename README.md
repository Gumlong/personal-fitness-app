# 个人健身 App

一个用于记录训练、管理训练计划和追踪身体变化的中文 Android 应用。日历、计划、体重和健身相册可离线使用。需要复盘或分析照片时，可以用自己的火山方舟 API Key 连接豆包。

**[下载 Android 安装包 · v0.8.4](https://github.com/Gumlong/personal-fitness-app/releases/download/v0.8.4/personal-fitness-0.8.4.apk)**　·　[更新说明和 SHA-256 校验文件](https://github.com/Gumlong/personal-fitness-app/releases/tag/v0.8.4)

支持 Android 8.0（API 26）及以上。体验版已关闭调试，沿用项目原有的调试签名。若提示签名冲突，请先保留旧应用，卸载可能导致本地数据丢失。

## 界面预览

下图为交互原型，使用示例数据。点击图片可放大，实际界面以安装包为准。

| 训练日历 | 逐组记录 | 我的进度 |
| :---: | :---: | :---: |
| [![训练日历，区分力量、有氧和休息日](previews/calendar.png)](previews/calendar.png) | [![同一动作逐组记录不同重量和次数](previews/record.png)](previews/record.png) | [![训练统计、体重曲线和健身相册入口](previews/progress.png)](previews/progress.png) |

<details>
<summary>查看计划编辑、完训汇总和 AI 助手</summary>

| 编辑训练计划 | 按重量汇总 | AI 助手 |
| :---: | :---: | :---: |
| [![练肩计划里的动作清单](previews/plan.png)](previews/plan.png) | [![同一重量的两组动作共完成 18 次](previews/history.png)](previews/history.png) | [![餐食照片问答与训练复盘示例](previews/ai.png)](previews/ai.png) |

</details>

## 第一次记录训练

在「我的进度」里新建练肩计划，选好动作后，回到「日历」点「记录训练」。第一组做了 15 kg × 8 次，第二组做了 15 kg × 10 次，最后降到 12 kg × 12 次。完训后可以看到 **15 kg 共 2 组、18 次，12 kg 共 1 组、12 次**，每一组的明细也能回看。

如果这个项目对你有帮助，欢迎在仓库右上角点个 **Star ⭐**。有想改进的训练场景，也欢迎[提个 Issue](https://github.com/Gumlong/personal-fitness-app/issues)。

## 功能

- **日历与训练记录**。按天记录力量、有氧或休息。力量训练可记录重量、组数和次数。有氧计划可逐段记录坡度和速度，直接填写跑步机显示的数值（如 4.5 km/h）。旧版配速会自动换算为速度显示。支持计时与手动补录时长，授权通知后可在通知栏查看计时。
- **训练计划与历史**。从离线动作库选择动作或添加自定义动作，保存常用计划，并从日历按计划训练。按本周、本月、本年或自定义日期范围查看训练记录、时长分布和单个动作的历史组次。
- **体重与健身相册**。记录体重、设定目标并查看趋势，按拍摄日期整理体态照。
- **AI 助手**。支持中文对话、餐食和动作照片分析、跨日期体态照对比，以及选定日期范围的训练复盘。复盘时可按需附带体重趋势，训练摘要和照片均可在发送前预览。

## 配置 AI 助手

1. 在火山方舟创建自己的 API Key，并开通所需的豆包视觉模型。 [获取 API Key](https://console.volcengine.com/ark/region:cn-beijing/docs/api-key)
2. 在 App 中打开 **AI 助手 → 模型设置**，填入 API Key。点击 **获取模型列表** 和 **选择模型**，也可以手动输入模型 ID 或推理接入点 ID。
3. 点击 **测试连接** 检查图文调用权限，然后点 **保存**。目录中出现的模型仍需账号开通和密钥授权。

训练、体重、相册和聊天记录保存在设备上。API Key 使用 Android Keystore 管理的密钥加密保存。AI 聊天会向火山方舟发送当前消息及所需的近期对话文字，训练摘要和照片由你选定并确认后发送。照片发送副本会压缩并移除位置等原始元数据。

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

在训练计划中点「添加动作」进入动作库，使用「有演示」筛选能查看预览图或动图的动作。从计划编辑和正在记录的训练中，也可打开「动作演示」。应用内置 7 个动作的预览和 GIF，包括卧推、硬拉、杠铃深蹲、高位下拉、器械腿屈伸、引体向上和俯卧撑。内置和导入的演示都可以离线播放。 [内置媒体署名与许可](app/src/main/assets/exercise-media/LICENSES.md)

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
