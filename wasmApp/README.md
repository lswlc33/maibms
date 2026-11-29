# Compose/Wasm 独立验证入口

此模块直接编译 Android / Desktop / iOS 使用的 commonMain 页面与 COUI 2.1.0 组件，验证同一套界面在浏览器上的表现。现有 webApp 数据引擎和 docs/web DOM 页面继续保留。默认 Gradle 配置不包含本模块，只有传入 `-PenableWasmPreview=true` 时启用。

## 构建与运行

使用项目要求的 JDK 21，在仓库根目录运行：

```bash
./gradlew :wasmApp:wasmPreviewArchive -PenableWasmPreview=true
# 或启动开发服务器
./gradlew :wasmApp:wasmJsBrowserDevelopmentRun -PenableWasmPreview=true
```

Windows 使用 `gradlew.bat`。首次构建需要下载 Kotlin/JS 的 Node、Yarn、Webpack 等工具。Gradle 的 `--offline` 本身不会让 Yarn 离线安装；它仍需要完整的 npm 缓存。缓存齐全时可加 `-PwasmToolingOffline=true`，只对 Wasm tooling 任务追加 Yarn 离线参数。生产构建任务为 `:wasmApp:wasmJsBrowserProductionWebpack`，还需要 Binaryen 130。

`wasmPreviewArchive` 先执行 `wasmPreviewDist`，将运行时、入口、Compose 资源与字体汇总到 `wasmApp/build/dist/preview/`，再生成 `wasmApp/build/distributions/maibms-compose-wasm-preview.zip`。解压后用任意静态 HTTP 服务打开即可，无需 Kotlin 工具链。Webpack 的中间目录只有 JS/Wasm，不是完整站点。构建后可在仓库根目录运行：

```bash
python -m http.server 8127 --bind 127.0.0.1 --directory wasmApp/build/dist/preview
```

打开 `http://127.0.0.1:8127/`；不能直接双击 HTML。浏览器需支持 WasmGC；官方兼容范围包括 Chromium 119+、Firefox 120+、Safari 18.2+。本轮浏览器实测范围记录在验证报告中，不能据此推定其他浏览器均已测试。

## 验证范围

- 使用品牌样例选择器切换真实能力范围内的离线样例，例如蚂蚁 72117 / 67% 和陆行 6045 / 85%。参数为 `?preset=ant`、`?preset=luxing` 等。
- 首页、设置、诊断、卡片、滚动数字、原生 COUI 对话框与底部面板来自共享代码。浏览器适配只处理剪贴板、日志下载、返回、主题及存储等平台差异。
- Compose 1.11.1 的浏览器端需要额外注册中文字体。本模块在构建时下载固定 google/fonts 提交 `a85815a42757630ce188fdad368c2dfc444d4773` 的 Noto Sans SC，校验字体与 SIL OFL 1.1 许可证的 SHA-256，生成到 build 目录；共享 App 在 fallback 注册完成后才显示。17,772,300 字节字体不加入源码，许可证随站点复制到 `licenses/NotoSansSC-OFL.txt`。首次构建需联网，后续 `--offline` 只复用已校验缓存。官方源连接缓慢时，可在首次资源任务追加 `-PwasmCjkResourceBaseUrl=https://cdn.jsdelivr.net/gh/google/fonts@a85815a42757630ce188fdad368c2dfc444d4773/ofl/notosanssc/` 使用同一固定提交的镜像；两份资源的 SHA-256 校验保持不变。
- 文本输入、滚动和透明材质需要浏览器实测。自动插入中文不等价于操作系统输入法的组合输入测试。
- 本地存储使用独立前缀 `maibms.wasm.preview.`，不会读取现有 DOM 网页的设置。浏览器不支持原生系统 Monet、系统栏、锁定横屏和任意磁盘路径。
- BLE 按钮仅检测 API 并允许用户主动打开系统设备选择器。本入口没有注入 GATT 传输，也不会连接或写入 BMS。HTTPS 或 localhost 安全上下文以及用户手势是设备选择器的前提；各浏览器支持不同。

## 浏览器检查

静态服务启动后，执行 `node wasmApp/tests/browser-smoke.cjs`，默认地址 `http://127.0.0.1:8127`。可通过 `BASE_URL`、`PLAYWRIGHT_CORE_PATH`、`CHROMIUM_PATH` 和 `READY_TIMEOUT_MS` 指定环境。脚本只使用实际共享页面的语义节点或带路由结果确认的坐标，不伪造输入框。退出码 1 代表失败，2 代表缺少证据或仍需人工检查中文字体，0 代表所有自动项通过。操作系统 IME、蓝牙硬件和文件实际落盘仍需人工验证。

## 官方参考

- [Kotlin/Wasm](https://kotlinlang.org/docs/wasm-overview.html)
- [Wasm 浏览器配置](https://kotlinlang.org/docs/wasm-configuration.html)
- [Kotlin/Wasm 与 JavaScript 互操作](https://kotlinlang.org/docs/wasm-js-interop.html)
- [COUI 2.1.0](https://github.com/suqi8/coui/tree/v2.1.0)
