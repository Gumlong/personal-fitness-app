# 训练日历离线记录实施计划

> 实施范围以需求 v0.3 的第一条 Android 流程为准。数据和界面各自验证，最终在同一个 APK 中验收。

**目标**　从日历选日期，记录力量、有氧或休息，本地保存并立即更新日历及月统计。

**技术方案**　Kotlin、Jetpack Compose Material 3、Room。记录使用本地日期，Room 流驱动界面。记训练和记录组次放在同一个表单。Android 8.0 及以上。

## 任务一 · 日历与训练数据

- [x] 在 `app/src/test/java/com/personalfitness/app/data` 中验证周一开头、跨月日期和同日混合训练的去重统计。
- [x] 在 `app/src/main/java/com/personalfitness/app/data` 实现训练记录、组次、日历规则和 Room 存储。训练与休息互斥，替换休息前确认。
- [x] 编写数据库重新打开后的读取测试，覆盖实际组次顺序。

## 任务二 · Compose 界面

- [x] 在 `app/src/main/java/com/personalfitness/app/ui` 实现月历、月份切换、类别颜色、统计与当日详情。
- [x] 在当日详情加入新增、编辑和删除训练，可记时长、备注、重量和次数。保存失败时保留表单。
- [x] 编写同一天新增力量及有氧后的日期标签和统计界面测试。

## 任务三 · 应用集成和交付

- [x] 用 Room 的记录流连接 `MainActivity.kt` 和日历页面，配置应用资源和 Gradle Wrapper。
- [x] 通过 `testDebugUnitTest`、`assembleDebug`、`assembleDebugAndroidTest` 和 `lintDebug`，核对 APK 签名、启动入口和 3 个单元测试结果。
- [ ] 有可用设备时运行 `gradlew.bat connectedDebugAndroidTest`，验证新增训练、删除及重新打开数据库后的记录。
