# 麻衣 BMS 界面规范 v1（COUI 2.1.0）

依据：COUI 官方 `coui-app` skill（`SKILL.md` + `references/scaffold.md` / `components.md` / `pitfalls.md`）与库源码 2.1.0。
本文是**改造判据**，不是建议。与库 KDoc/源码冲突时以源码为准。

## 1. 一个页面怎么搭

1. **一页一个 `CouiPageScaffold`**。窄屏折叠大标题，宽屏 `wide = isWideWindow()` 固定小标题；二级页传 `onBack` 显示返回。
   顶层首页（设置）用 `CouiTopBarStyle.SettingsHome`：116dp 高、40sp 标题、24dp 侧距、18dp 底距，标题下挂搜索胶囊。
2. **内容 = 分类标题 + 卡片 + 卡片列表组 + 偏好行**：
   `PreferenceCategory(title)` → `Card(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp))` → `CardListGroup { item { … } }`。
   **卡片圆角（24dp）、行高、行内距、分隔线、分隔线缩进全部是库默认值，一行都不许自己画。**
3. **行用对应控件**：开关 `SwitchPreference` / 跳转 `ArrowPreference`（自带箭头，删手绘 `›`）/ 执行动作 `BasicComponent`（值放 `endActions`，无箭头）/ 几选一 `OverlayDropdownPreference` / 数值 `SliderPreference` / 文本 `InputPreference` / 勾选 `MarkPreference`。分类标题 `PreferenceCategory`，普通小标题 `SmallTitle`。
4. **弹窗/底部表/菜单一律 `Overlay*` 变体**，挂在 `CouiPage(overlays = { … })` 里；**不要放进 lazy item**（滚出视野会跟着销毁）。危险操作放 `DialogButtonBar` 的 `neutral` 槽（COUI 自动画成错误色），确认主操作 `recommended = true`。
5. **COUI 17 材质模糊是接线活**：页面内容先录进 backdrop，再交给顶栏 `TopAppBarGlow`、弹窗 `panelBlur`、菜单 `LocalPopupMaterialBlur`、按钮/FAB/悬浮栏 `LocalMaterialBackdrop`。
   `isRuntimeShaderSupported()` 为假必须回退不透明。**只装 `coui-blur` 不接 backdrop 等于没装。**
6. **只用主题 token**：颜色 `COUITheme.colorScheme.*`，字号 `COUITheme.textStyles.*`。UI 里不出现十六进制颜色。
7. **文案**：用户界面只显示业务名称与可理解状态；协议地址、寄存器号、bit 位、裸权限等级进「高级信息」，不进主界面。

## 2. 麻衣现状与差距（2026-11-28 静态核对）

| 位置 | 现状 | 应改为 |
| --- | --- | --- |
| `App.kt:462` `ScreenScaffold` | 9 个页面共用 `SmallTopAppBar` 固定小标题 | `CouiPage`/`CouiPageScaffold` 折叠大标题 + 顶栏辉光（S5） |
| `Components.kt:125` `SectionCard` | `CouiCard` + `Column(padding)` 手搓内距 | `Card` + `CardListGroup { item {} }`，16dp 由调用方加 |
| `Components.kt:144` `SectionHeader` | 11.5sp 加粗主色 + 尾部队尾等宽字 | `PreferenceCategory(title)`；尾部数值挪到卡内首行 `endActions` |
| `Components.kt:156` `SettingRow` | 手搓行高与内距 | `BasicComponent`，`inlineValue` → `endActions` |
| `Components.kt:227` `SwitchSettingRow` | 自定义三态（`triStateToggleable` + 「未知」+ 读屏 Indeterminate） | **保留自定义行**（见 §4 拍板 1），仅包进 `CardListGroup` 拿卡片几何 |
| `App.kt:492-495` | 页面横向 12dp、卡片间距 7dp | 卡片横 16dp、卡片间距 16dp |
| `build.gradle.kts:65-67` | 只有 coui-ui / preference / icons | 已补 `coui-blur:2.1.0`（S0 完成） |
| 内联十六进制 | `Components.kt` 9 处、`SettingsScreens.kt` 6 处 | 换 `colorScheme.*`；**`Theme.kt:17-49` 的 `BmsColors` 是本项目事实 token 层，不许当违规扫掉** |

## 3. 改造顺序（一次一族，先验后铺）

- **S0 基础设施**：装 `coui-blur`；拷 `CouiBlur.kt` / `CouiPage.kt`；`LocalCouiBlurEnabled` 默认 true。 ✅ 已完成
- **S1 设置族**（`SettingsScreens.kt`）：`PreferenceCategory` + `Card` + `CardListGroup`；大号 `RadioButtonPreference` 改 `OverlayDropdownPreference`。 ✅ 已完成（待渲染验证）
- **S2 只读类页**：`DeviceScreens.kt`、`ReadOnlyBoardSettingsScreen.kt`、`EventLogScreen.kt`、`ChannelScreen.kt`、`SnapshotScreens.kt`——标题层替换，零逻辑风险。
- **S3 配置族**（`ConfigScreens.kt`）：动三态开关与参数行（依赖 §4 拍板 1）。
- **S4 仪表盘族**：`Components.kt` 5 张卡 + `DashboardScreen.kt` + `DashboardConnectionGuide.kt`，按「行/图分离」重排（§4 拍板 3）。
- **S5 全局顶栏**：`App.kt` `ScreenScaffold` 一刀切 9 页，风险最高，必须先在 S1 跑通再铺。
- **S6 双语资源**：`compose.resources` 插件已启用但 `values/`、`values-zh/` 一份没有，59 处 `title = "中文"` 硬编码。独立机械活，单独派。

## 4. 三条拍板（2026-11-28）

1. **三态开关不换 `SwitchPreference`**。BMS 未取到数据时「未知 ≠ OFF」是已修语义，不许退步。保留自定义三态行，整行包进 `CardListGroup` 拿卡片位置与分隔线，「未知」给禁用 + 减号态 + 读屏 Indeterminate；不许用 `checked = false` 冒充 OFF。
2. **装 `coui-blur`，默认开、自动降级**。模糊效果 Android 需 minSdk 33，本工程 minSdk 26，必须 `isRuntimeShaderSupported()` 判假回退不透明。
3. **仪表盘不算设置页**。图表/指标卡保留 `Card`，只对齐 16dp 页面边距、16dp 卡片间距与文本层级；不硬套 `PreferenceCategory`，不许为了统一把图表挤成行。

## 5. 已知坑（照抄官方 pitfalls，本项目已踩或易踩）

- 卡片没有外边距，每个 `Card` 都要自己加 `padding(horizontal = 16.dp).padding(bottom = 16.dp)`。
- `CardListGroup` 已画分隔线，别再加 `HorizontalDivider`（会画第二条，缩进还不对）。
- `startAction` 图标只给 `Modifier.size(24.dp)`，再加 `padding(end = 16.dp)` 会把间距翻倍。
- `OverlayListPopup` 必须和开它的按钮包在同一个 `Box` 里，别直接放进顶栏 `actions` 的行内，否则弹出期间把按钮顶歪、锚点错到整行。
- 每页自己的 scaffold 都要录自己的 backdrop，否则二级页的弹窗丢模糊。
- 被录进 backdrop 的按钮不能用该页 backdrop 当材质（会自采样）。
- `stringResource` 不能出现在 `LazyListScope` builder 或协程里：builder 放 `item {}` 内，协程用 `getString()`。

## 6. 验收边界

截图与离线夹具**不是**真机验收。真机 BLE / BMS 链路、系统安全区、minSdk 26 老机模糊降级，均需真机取证后才能在报告里写「已验」。当前一律标「未验」。
