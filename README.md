<p align="center"><img src="docs/images/app-icon-512.png" width="96" alt="麻衣 BMS 应用图标"></p>

# 麻衣 BMS

通过蓝牙查看电池电量、单体电压、温度与保护状态的非官方开源客户端。以蚂蚁 ANT 保护板为主要适配对象，同时支持部分其他保护板和电量计。

[官网](https://lswlc33.github.io/maibms/) · [下载正式版](https://github.com/lswlc33/maibms/releases/latest) · [下载测试版](https://github.com/lswlc33/maibms/releases) · [反馈问题](https://github.com/lswlc33/maibms/issues)

## 下载与安装

| 平台 | 使用方式 |
| --- | --- |
| **Android 8.0 及以上** | 从 Releases 下载 `.apk` 安装。正式版适合日常使用；测试版可体验近期更新。 |
| **iOS** | 从 Releases 下载 `-unsigned.ipa`，需自行签名后安装，不能像 APK 一样直接安装。 |
| **网页版** | [打开网页版](https://lswlc33.github.io/maibms/web/)。建议使用 Android Chrome 或桌面 Chrome / Edge，蓝牙连接需浏览器支持 Web Bluetooth。 |

> iPhone / iPad 的常用浏览器无法通过本网页版连接蓝牙，请使用 iOS 客户端。网页版适合前台临时查看，不提供 Android 应用的后台监控与告警通知。

## 可以做什么

- **查看电池状态**：电量、总压、电流、功率、单体电压、温度、保护与告警；按设备实际提供的字段展示。
- **记录与排查**：保存和查看快照，读取支持设备的历史事件，复制或导出诊断日志。
- **管理支持的设备**：蚂蚁 ANT 可读取和修改参数、校验权限及执行控制；其他品牌的功能范围见下表。
- **调整显示**：浅色 / 深色主题、五档界面大小、横屏仪表视图。没有设备时，也可在「设置 → UI 预览」查看离线样例。

## 支持哪些设备

**同一品牌不代表所有型号都兼容。** 以下是当前实现范围，新增协议仍有待实物验证。

| 设备 | 当前支持范围 |
| --- | --- |
| 蚂蚁 ANT | 实时数据、参数读写、权限、控制与设备历史事件。 |
| 蓝宝 / 陆行电量计 | 只读电量计数据与已接入的中继信息；不等同于中继品牌的保护板直连。 |
| 彦阳 YYBMS、嘉佰达 JBD、极空 JK | 部分协议 / 型号的只读接入，不提供参数修改或控制。 |
| 亚迪智电、明唐 | 实验性只读接入，字段与型号兼容范围仍需真机核对。 |
| 小哈锂电 | 识别特定广播格式并显示广播电量，尚不支持 GATT 直连。 |
| 星恒星蓝、智霸锂电、闪充智行 | 扫描识别与支持范围提示，尚不支持保护板直连。 |

具体型号、协议与验证边界见 [按品牌查阅兼容说明](docs/communication/README.md)。

## 第一次使用

1. 打开手机蓝牙，允许应用请求的蓝牙 / 附近设备权限。
2. 点击首页右上角「＋」，确认品牌和设备后连接。若连接失败，可先关闭可能占用蓝牙的厂商应用再试。
3. 等待设备返回数据。`--` 表示尚未取得或设备未提供该项数据；查看缓存或快照时，以页面提示的数据来源为准。
4. 如需修改 ANT 参数，先在「权限与密码」中使用已有密码校验权限；只查看数据时，无需尝试修改参数。

## 使用前请了解

- 本项目与设备厂商无关联，不代表厂商认证。连接与字段支持取决于硬件、固件和蓝牙模块。
- 修改保护参数或执行控制可能影响电池运行。请先确认含义，不确定时保持只读。
- 后台监控与系统通知目前由 Android 版提供，仍受通知权限、系统省电策略等影响；iOS 与网页版不提供同等后台能力。

## 文档与反馈

- [各品牌兼容与通信说明](docs/communication/README.md)
- [完整协议文档目录](docs/README.md)
- [提交问题或建议](https://github.com/lswlc33/maibms/issues)：请附应用版本、设备品牌 / 型号、复现步骤和必要日志，提交前遮盖密码等敏感信息。

<details>
<summary>开发者：从源码运行</summary>

项目使用 Kotlin Multiplatform、Compose Multiplatform 与 COUI。Android 构建需要 JDK 21 和 Android SDK 37。

```bash
./gradlew :composeApp:desktopTest    # 单元测试
./gradlew :composeApp:assembleDebug  # Android 调试包
./gradlew :composeApp:run            # 桌面界面与调试入口
```

Windows 使用 `gradlew.bat`。桌面原生入口用于界面和协议调试，尚未接入真实蓝牙。iOS 构建请参考 [iOS 工程](iosApp/) 和 [CI 工作流](.github/workflows/ios-test.yml)，需要 macOS 与相应 Xcode 工具链。

另有 [Compose/Wasm 实验入口](wasmApp/README.md)，用于验证共享界面；目前仅离线预览，尚未接入 GATT，不替代上面的在线网页版。

</details>

## 许可证

[MIT](LICENSE)
