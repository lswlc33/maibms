package io.github.lswlc33.maibms.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.lswlc33.maibms.data.MockBms
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.Scaffold as CouiScaffold
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.suqi8.coui.kmp.basic.Surface
import io.github.suqi8.coui.kmp.basic.HorizontalDivider

/* ---------- 简易导航：三底栏 + push 栈 ---------- */

sealed class Route(val key: String) {
    data object Dashboard : Route("dashboard")
    data object Config : Route("config")
    data object ReadOnlyBoardSettings : Route("readonly-board-settings")
    data object Settings : Route("settings")
    data class ParamGroup(val index: Int) : Route("param")   // S06（下标 → ParamTable.groups）
    data object ControlTools : Route("control")      // S08
    data object Password : Route("password")         // S13
    data object Developer : Route("developer")       // S15
    data object Snapshots : Route("snapshots")       // S16 快照管理与预览
    data object Devices : Route("devices")           // S17 历史设备（档案/密码/自动重连目标）
    data object Channels : Route("channels")         // 通信通道（默认 / 备用 A / 备用 B，docs/02 §2.2）
    data object EventLogs : Route("eventlog")        // 设备历史事件日志 + 保护动作计数（0x13 / 0x15）
}

/** 弹窗种类 */
sealed class DialogKind {
    data object Scan : DialogKind()          // S01
    data object ProtectDetail : DialogKind() // S03
    /** 控制命令确认：直接带命令号，显示名从 ControlCmd.name 取（不再按中文名反查命令号） */
    data class ControlConfirm(val cmd: Int) : DialogKind()
    /**
     * S07 参数编辑；readOnly=true 时降级为预览。
     * 只读的两种来源：运行权限不足（note 说明需要几级），或参数本身是设备状态量。
     */
    data class ParamEdit(
        val item: io.github.lswlc33.maibms.data.ParamItem,
        val readOnly: Boolean = false,
        val readOnlyNote: String? = null,
    ) : DialogKind()
    data object PermLevels : DialogKind()          // 权限换级
}

/** 深链直达：底栏三根页占 tab，其余页压栈 */
private fun Route.isTabRoot(): Boolean =
    this is Route.Dashboard || this == Route.Config || this == Route.Settings

/** 底栏标签的左右顺序（只有三个根页有值），标签切换方向按它算 */
private fun Route.tabIndex(): Int? = when (this) {
    Route.Dashboard -> 0
    Route.Config -> 1
    Route.Settings -> 2
    else -> null
}

/**
 * @param deepLink 直达指定页面（截图工具用）
 * @param deepDialog 直达指定弹窗
 * @param forceDark 强制主题，null = 跟随系统/用户设置
 */
@Composable
fun App(
    deepLink: Route? = null,
    deepDialog: DialogKind? = null,
    forceDark: Boolean? = null,
    onRoutePresented: ((Route) -> Unit)? = null,
) {
    // 兜底启动数据管线：Android 那边已经在 MaibmsApp.onCreate 里启动过了（与界面首帧并行，
    // 不再是"等组合完才开始连"）；这里保证桌面端与离屏截图工具也能挂上收集器。
    // start() 幂等：重复调用直接返回，不会双挂收集器
    LaunchedEffect(Unit) { io.github.lswlc33.maibms.data.Bms.repository.start() }
    BmsTheme(
        colorMode = io.github.lswlc33.maibms.data.AppStore.colorMode,
        keyColor = Color(io.github.lswlc33.maibms.data.AppStore.keyColorArgb.toInt()),
    ) {
        val initial = deepLink ?: Route.Dashboard
        val currentTab = remember { mutableStateOf<Route>(if (initial.isTabRoot()) initial else Route.Dashboard) }
        val backStack = remember {
            mutableStateListOf<Route>().apply { if (!initial.isTabRoot()) add(initial) }
        }   // push 页
        val dialog = remember { mutableStateOf<DialogKind?>(deepDialog) }
        // ---- 过渡动画方向：压栈=新页从右进，出栈=原路退回（标签切换按底栏顺序另算） ----
        var navForward by remember { mutableStateOf(true) }
        val push: (Route) -> Unit = { r -> navForward = true; backStack.add(r) }
        val popBack: () -> Unit = { navForward = false; backStack.pop() }
        // 外观设置落盘（原先只存在内存里，重启就回到跟随系统）
        var themeMode by remember { mutableStateOf(io.github.lswlc33.maibms.data.AppStore.themeMode) }
        var colorMode by remember { mutableStateOf(io.github.lswlc33.maibms.data.AppStore.colorMode) }
        var keyColorArgb by remember { mutableStateOf(io.github.lswlc33.maibms.data.AppStore.keyColorArgb) }
        val keyColor = Color(keyColorArgb.toInt())
        val darkOverride: Boolean? = when (themeMode) {
            "light" -> false; "dark" -> true; else -> null
        }
        // 外观设置与设置页共用同一个写入口，改动即落盘
        val setDarkOverride: (Boolean?) -> Unit = { v ->
            themeMode = when (v) { null -> "system"; false -> "light"; true -> "dark" }
            io.github.lswlc33.maibms.data.AppStore.themeMode = themeMode
        }
        val setColorMode: (String) -> Unit = { mode ->
            colorMode = mode
            io.github.lswlc33.maibms.data.AppStore.colorMode = mode
        }
        val setKeyColorArgb: (Long) -> Unit = { argb ->
            keyColorArgb = argb
            io.github.lswlc33.maibms.data.AppStore.keyColorArgb = argb
        }

        val dark = forceDark ?: darkOverride ?: androidx.compose.foundation.isSystemInDarkTheme()
        // 系统栏文字配色跟应用主题（不是系统主题）：外观设置里能强制浅色/深色，深色系统 +
        // 浅色应用时状态栏会给出一排白字，压在浅色顶栏上读不出来。
        // 只在明确选了浅/深色（或 deepLink 工具强制）时才报具体外观；「跟随系统」报 System，
        // 平台就不覆盖颜色方案——覆盖会把 isSystemInDarkTheme() 钉住，之后切回跟随系统会失效。
        LaunchedEffect(themeMode, forceDark) {
            systemBarsAppearance(
                when {
                    forceDark == true -> AppAppearance.Dark
                    forceDark == false -> AppAppearance.Light
                    themeMode == "dark" -> AppAppearance.Dark
                    themeMode == "light" -> AppAppearance.Light
                    else -> AppAppearance.System
                }
            )
        }
        BmsTheme(darkTheme = dark, colorMode = colorMode, keyColor = keyColor) {
            val route = backStack.lastOrNull() ?: currentTab.value
            if (onRoutePresented != null) SideEffect { onRoutePresented(route) }
            val isRoot = backStack.isEmpty()
            // 页面内的异步动作（写参数/控制命令）与弹窗共用一个 scope
            val scope = rememberCoroutineScope()
            // 运行权限与链路：参数编辑的只读判定、控制命令拦截都用这两个（判据集中在 Perm）
            // 根组合只收权限/是否出数等标量：收整份 status 会让整个界面每拍重组。
            val permissionLevel by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
            val bmsLink by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
            val connected = bmsLink == io.github.lswlc33.maibms.transport.LinkState.Connected
            val hasDashboardData by remember { MockBms.status.map { it.hasData }.distinctUntilChanged() }
                .collectAsState(initial = MockBms.status.value.hasData)
            val dashboardPreviewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
            val showConnectionGuide = shouldShowConnectionGuide(bmsLink, hasDashboardData, dashboardPreviewing)
            val modifying by MockBms.modifying.collectAsState()
            val unsaved by MockBms.unsavedWriteError.collectAsState()
            val caps by MockBms.caps.collectAsState()
            // 当前家族同时来自仓库与 MockBms（快照也会回填它）；新板能力位是最终安全边界。
            val family by io.github.lswlc33.maibms.data.Bms.repository.currentFamily.collectAsState()
            val meterMode = family.isMeter
            val readOnlyBoard = family.isReadOnlyBoard || caps.readOnly
            val canWrite = io.github.lswlc33.maibms.protocol.Perm.canWrite(permissionLevel) &&
                connected && !modifying && !caps.readOnly
            // 电量计（中继器）模式隐藏配置标签；只读保护板保留配置标签，但内容改为只读参数。
            LaunchedEffect(meterMode, readOnlyBoard, family) {
                val blocked = { r: Route ->
                    when {
                        meterMode -> r is Route.ParamGroup || r == Route.ControlTools ||
                            r == Route.Password || r == Route.Channels || r == Route.EventLogs
                        readOnlyBoard -> r is Route.ParamGroup || r == Route.ControlTools ||
                            r == Route.Password || r == Route.EventLogs
                        else -> false
                    }
                }
                backStack.removeAll(blocked)
                if (meterMode && currentTab.value == Route.Config) currentTab.value = Route.Dashboard
                if ((meterMode || readOnlyBoard) && (dialog.value is DialogKind.PermLevels ||
                    dialog.value is DialogKind.ControlConfirm || dialog.value is DialogKind.ParamEdit)
                ) dialog.value = null
            }
            // 底栏在三个主标签（含仪表盘变体状态）显示
            val isTabRoot = backStack.isEmpty() && route.isTabRoot()

            // 根层只录制页面，底栏和全局弹窗在录制区域外采样。
            val appBackdrop = rememberPageBackdrop()
            val appMaterial = rememberMaterialBackdropProvider(appBackdrop)
            val appPopupBlur = rememberPopupMaterialBlur(appBackdrop)
            CompositionLocalProvider(
                LocalPageBackdrop provides appBackdrop,
                LocalPopupMaterialBlur provides appPopupBlur,
            ) {
            // 根 Scaffold 只承载 Overlay 宿主；各页面独立管理内容安全区。
            CouiScaffold(Modifier.fillMaxSize()) { _ ->
                Surface(color = COUITheme.colorScheme.backgroundWithCard, modifier = Modifier.fillMaxSize()) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
            // 横屏表盘（仪表视图）不显示底栏，表盘自己的底条取而代之。
            // 判据是宽高比（不是绝对宽度），见 ClusterMode：正方形屏/大竖屏不进表盘，
            // 手动「仪表视图」进、表盘内「退出仪表」出（三端都可用）
            val onCluster = useClusterLayout(maxWidth, maxHeight) && route == Route.Dashboard && !showConnectionGuide
            PlatformBackHandler(
                enabled = dialog.value != null || backStack.isNotEmpty() ||
                        currentTab.value != Route.Dashboard || onCluster
            ) {
                when {
                    dialog.value != null -> {
                        if (dialog.value == DialogKind.Scan) io.github.lswlc33.maibms.data.Bms.repository.stopScan()
                        dialog.value = null
                    }
                    backStack.isNotEmpty() -> { navForward = false; backStack.pop() }
                    onCluster -> exitCluster()
                    else -> currentTab.value = Route.Dashboard
                }
            }
            // 滚动内容末尾预留浮动底栏与系统手势区；根容器保持铺满，避免重复压缩造成大块留白。
            val navBarPad = if (isTabRoot && !onCluster) BottomNavHeight + 16.dp else 20.dp
            // 非表盘态给内容限宽并居中：平板/横屏手机上不再把手机布局拉成"宽扁脸"
            // （卡片铺满 900dp 时标签与取值被推到屏幕两端、单行卡片拉满全宽）。表盘态铺满整屏
            val contentModifier = if (onCluster) Modifier.fillMaxSize()
                else Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).align(Alignment.TopCenter)
                    // 窗口过渡：压栈/出栈横向滑动，底栏标签之间按左右顺序横移 + 淡入淡出
                    AnimatedContent(
                        modifier = contentModifier.then(
                            if (appBackdrop != null) Modifier.layerBackdrop(appBackdrop) else Modifier
                        ),
                        targetState = route,
                        transitionSpec = {
                            val fromTab = initialState.tabIndex()
                            val toTab = targetState.tabIndex()
                            if (fromTab != null && toTab != null) {
                                val rightward = toTab > fromTab
                                (slideInHorizontally(tween(240)) { if (rightward) it / 2 else -it / 2 } + fadeIn(tween(200)))
                                    .togetherWith(
                                        slideOutHorizontally(tween(240)) { if (rightward) -it / 3 else it / 3 } + fadeOut(tween(160))
                                    )
                            } else if (navForward) {
                                // 压栈：新页从右滑入，旧页小幅左移淡出（避免整屏横飞）
                                (slideInHorizontally(tween(280)) { it } + fadeIn(tween(200)))
                                    .togetherWith(
                                        slideOutHorizontally(tween(280)) { -it / 4 } + fadeOut(tween(160))
                                    )
                            } else {
                                // 出栈：反向原路退回
                                (slideInHorizontally(tween(280)) { -it / 4 } + fadeIn(tween(200)))
                                    .togetherWith(
                                        slideOutHorizontally(tween(280)) { it } + fadeOut(tween(160))
                                    )
                            }
                        },
                        label = "screen",
                    ) { r ->
                        Column(Modifier.fillMaxSize()) {
                            when (r) {
                                Route.Dashboard -> DashboardScreen(
                                    showScanEntry = isRoot,
                                    bottomPadding = navBarPad,
                                    onOpenScan = { dialog.value = DialogKind.Scan },
                                    onOpenProtect = { dialog.value = DialogKind.ProtectDetail },
                                    onOpenPerm = { dialog.value = DialogKind.PermLevels },
                                    canWrite = canWrite,
                                    permissionLevel = permissionLevel,
                                    onControlConfirm = { cmd -> dialog.value = DialogKind.ControlConfirm(cmd) },
                                    onForceCharge = { dialog.value = DialogKind.ControlConfirm(io.github.lswlc33.maibms.protocol.ControlCmd.FORCE_CHARGE) },
                                )
                                Route.Config -> if (family.isReadOnlyBoard) ReadOnlyBoardSettingsScreen(
                                    bottomPadding = navBarPad,
                                    onConnect = { dialog.value = DialogKind.Scan },
                                ) else ConfigHomeScreen(
                                    bottomPadding = navBarPad,
                                    onOpenGroup = { i -> push(Route.ParamGroup(i)) },
                                    onOpenTools = { push(Route.ControlTools) },
                                    onOpenPerm = { dialog.value = DialogKind.PermLevels },
                                    onConnect = { dialog.value = DialogKind.Scan },
                                )
                                Route.ReadOnlyBoardSettings -> ReadOnlyBoardSettingsScreen(onBack = popBack)
                                Route.Settings -> SettingsHomeScreen(
                                    bottomPadding = navBarPad,
                                    onOpen = { r2 -> push(r2) },
                                    onOpenScan = { dialog.value = DialogKind.Scan },
                                    darkOverride = darkOverride,
                                    onDarkOverrideChange = setDarkOverride,
                                    colorMode = colorMode,
                                    onColorModeChange = setColorMode,
                                    keyColorArgb = keyColorArgb,
                                    onKeyColorChange = setKeyColorArgb,
                                    onPreviewUi = { currentTab.value = Route.Dashboard; backStack.clear() },
                                )
                                is Route.ParamGroup -> ParamGroupScreen(
                                    groupIndex = r.index,
                                    onBack = popBack,
                                    // 只读判定：权限不够 → 预览并说明需要几级；参数本身是状态量 → 预览并说明怎么改
                                    onEdit = { item ->
                                        val def = io.github.lswlc33.maibms.protocol.ParamTable
                                            .byAddr(item.addr.removePrefix("0x").toIntOrNull(16) ?: 0)
                                        dialog.value = when {
                                            !canWrite -> DialogKind.ParamEdit(
                                                item, readOnly = true,
                                                readOnlyNote = when {
                                                    !connected -> "未连接保护板：连接后才能修改参数"
                                                    modifying -> "正在保存修改，请等待设备确认后再操作"
                                                    else -> "当前运行权限 $permissionLevel 级只读：修改需 ${io.github.lswlc33.maibms.protocol.Perm.WRITE_MIN_LEVEL} 级及以上，点「去校验」升权"
                                                },
                                            )
                                            def?.readOnly == true -> DialogKind.ParamEdit(
                                                item, readOnly = true,
                                                readOnlyNote = def.note ?: "该参数由设备自行维护，不可直接写入",
                                            )
                                            else -> DialogKind.ParamEdit(item)
                                        }
                                    },
                                    onOpenPerm = { dialog.value = DialogKind.PermLevels },
                                    onSave = { if (canWrite && unsaved == null) scope.launch { io.github.lswlc33.maibms.data.Bms.repository.saveAllParams() } },
                                    onConnect = { dialog.value = DialogKind.Scan },
                                )
                                Route.ControlTools -> ControlToolsScreen(
                                    onBack = popBack,
                                    onCommand = { cmd -> dialog.value = DialogKind.ControlConfirm(cmd) },
                                    onOpenPerm = { dialog.value = DialogKind.PermLevels },
                                    onConnect = { dialog.value = DialogKind.Scan },
                                )
                                Route.Password -> PasswordScreen(onBack = popBack)
                                Route.Developer -> DeveloperScreen(onBack = popBack)
                                Route.Devices -> DeviceScreen(onBack = popBack)
                                Route.Channels -> ChannelScreen(onBack = popBack)
                                Route.EventLogs -> EventLogScreen(
                                    onBack = popBack,
                                    onOpenPerm = { dialog.value = DialogKind.PermLevels },
                                )
                                Route.Snapshots -> SnapshotScreen(
                                    onBack = popBack,
                                    onPreviewed = { currentTab.value = Route.Dashboard; backStack.clear() },
                                )
                            }
                        }
                    }
                    // 底栏在三个主标签显示；横屏表盘态随之隐藏；压栈时随动画收起，返回时升起
                    AnimatedVisibility(
                        visible = isTabRoot && !onCluster,
                        enter = slideInVertically(tween(220)) { it } + fadeIn(tween(180)),
                        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(140)),
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
                    ) {
                        CompositionLocalProvider(LocalMaterialBackdrop provides appMaterial) {
                            BottomNav(
                                current = currentTab.value,
                                onSelect = { currentTab.value = it; backStack.clear() },
                                showConfig = !meterMode,
                            )
                        }
                    }
                }
                }
            dialog.value?.let { d ->
                when (d) {
                    DialogKind.Scan -> ScanDialog(
                        onDismiss = {
                            io.github.lswlc33.maibms.data.Bms.repository.stopScan()
                            dialog.value = null
                        },
                        onConnect = { addr, chosenFamily ->
                            io.github.lswlc33.maibms.data.Bms.repository.stopScan()
                            dialog.value = null
                            scope.launch { io.github.lswlc33.maibms.data.Bms.repository.connectTo(addr, chosenFamily) }
                        },
                    )
                    DialogKind.ProtectDetail -> ProtectDetailDialog(
                        onDismiss = { dialog.value = null },
                        // 「为什么跳保护」的下一步就是查设备里存的历史事件
                        onOpenLog = if (caps.antDetails) ({ dialog.value = null; push(Route.EventLogs) }) else null,
                    )
                    is DialogKind.ControlConfirm -> ControlConfirmDialog(
                        d.cmd,
                        onDismiss = { dialog.value = null },
                        onConfirm = { cmd ->
                            io.github.lswlc33.maibms.data.BmsLog.i("UI", "用户确认执行：${io.github.lswlc33.maibms.protocol.ControlCmd.name(cmd)}")
                            scope.launch {
                                io.github.lswlc33.maibms.data.Bms.repository.control(cmd)
                            }
                        })
                    is DialogKind.ParamEdit -> ParamEditDialog(
                        d.item,
                        readOnly = d.readOnly,
                        readOnlyNote = d.readOnlyNote,
                        onOpenPerm = if (d.readOnly && canWrite.not() && connected)
                            ({ dialog.value = DialogKind.PermLevels }) else null,
                        onDismiss = { dialog.value = null },
                        onWrite = { raw ->
                            io.github.lswlc33.maibms.data.BmsLog.i("UI", "用户提交参数写入：${d.item.name} = $raw ${d.item.unit}")
                            scope.launch {
                                val addr = d.item.addr.removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: 0
                                io.github.lswlc33.maibms.data.Bms.repository.writeParam(addr, raw)
                            }
                        })
                    DialogKind.PermLevels -> PermLevelsDialog(onDismiss = { dialog.value = null })
                }
            }
            }
            }
        }
    }
}

private fun androidx.compose.runtime.snapshots.SnapshotStateList<Route>.pop() {
    if (isNotEmpty()) removeAt(lastIndex)
}

/** 给 COUI 悬浮栏本体、垂直外边距和系统导航条留空间。 */
val BottomNavHeight: Dp
    @Composable get() = FloatingNavigationBarDefaults.Height + FloatingNavigationBarDefaults.VerticalOutSidePadding * 2 +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * 非表盘态的内容最大宽度：手机列布局是按 ~400dp 宽设计的，平板/横屏手机上铺满整屏会被拉扁。
 * 限宽后居中显示（两侧是主题底色），与桌面/平板应用的常规做法一致；表盘态不受此限。
 */
val ContentMaxWidth: Dp = 600.dp

/**
 * 悬浮大圆角底栏：左右留 16dp 边、底部让开系统导航条，白卡浮在页面上（带阴影）。
 * 栏体和选中指示器使用 COUI 17 FloatingNavigationBar 的默认几何与材质。
 */
@Composable
fun BottomNav(
    current: Route,
    onSelect: (Route) -> Unit,
    modifier: Modifier = Modifier,
    /** 电量计模式隐藏"配置"标签 */
    showConfig: Boolean = true,
) {
    FloatingNavigationBar(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        listOfNotNull(
            Triple(Route.Dashboard, "麻衣 BMS", BmsIcons.Gauge),
            Triple(Route.Config, "配置", BmsIcons.Tune).takeIf { showConfig },
            Triple(Route.Settings, "设置", BmsIcons.Gear),
        ).forEach { (route, label, icon) ->
            FloatingNavigationBarItem(
                selected = current::class == route::class,
                onClick = { onSelect(route) },
                icon = icon,
                label = label,
            )
        }
    }
}

/* ---------- 通用屏骨架：大标题 + 返回 + 滚动 ---------- */

@Composable
fun ScreenScaffold(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    bottomPadding: Dp = 20.dp,
    /** 卡片之间的间距；条目少的稀疏页面可以调大 */
    contentSpacing: Dp = 16.dp,
    /** 顶栏右侧插槽（权限等级标识等） */
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    CouiPageScaffold(
        title = title,
        subtitle = subtitle.orEmpty(),
        onBack = onBack,
        wide = isWideWindow(),
        actions = { trailing?.invoke() },
    ) { page ->
        Column(
            Modifier.fillMaxSize().couiPageScroll(page).verticalScroll(scrollState)
                .padding(page.contentPadding).padding(horizontal = 16.dp)
                .padding(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
            content = content,
        )
    }
}

/* ---------- 危险确认弹窗（S04） ---------- */

@Composable
internal fun AppDialog(
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    AppBottomSheet(
        show = true,
        onDismissRequest = onDismiss,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        materialStroke = blur != null,
        content = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = maxHeight)
                        .padding(horizontal = 18.dp),
                ) {
                    // 键盘弹出时只压缩正文的滚动区，底部操作栏优先占位。
                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()).padding(top = 18.dp, bottom = 6.dp),
                        content = content,
                    )
                    actions()
                }
            }
        },
    )
}

@Composable
fun ControlConfirmDialog(cmd: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit = {}) {
    val name = io.github.lswlc33.maibms.protocol.ControlCmd.name(cmd)
    val dangerous = io.github.lswlc33.maibms.protocol.ControlCmd.isDangerous(cmd)
    val warning = io.github.lswlc33.maibms.protocol.ControlCmd.warning(cmd)
    // 最高危的四个要手输「确认」：误触一次就会关机或抹掉配置，普通点一下不够
    val typed = io.github.lswlc33.maibms.protocol.ControlCmd.requiresTypedConfirm(cmd)
    var input by remember(cmd) { mutableStateOf("") }
    val confirmed = !typed || input.trim().let { it == "确认" || it.equals("ok", ignoreCase = true) }
    val level by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val modifying by MockBms.modifying.collectAsState()
    val allowed = link == io.github.lswlc33.maibms.transport.LinkState.Connected &&
            io.github.lswlc33.maibms.protocol.Perm.canWrite(level) && !modifying
    AppDialog(
        onDismiss = onDismiss,
        actions = {
            DialogButtonBar(
                negative = DialogButtonBarAction("取消", onClick = onDismiss),
                positive = if (dangerous) null else DialogButtonBarAction(
                    "执行",
                    enabled = confirmed && allowed,
                    recommended = true,
                    onClick = { onConfirm(cmd); onDismiss() },
                ),
                neutral = if (dangerous) DialogButtonBarAction(
                    "执行",
                    enabled = confirmed && allowed,
                    onClick = { onConfirm(cmd); onDismiss() },
                ) else null,
            )
        },
    ) {
        CouiText(name + "？", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold,
            color = if (dangerous) BmsColors.BadRed else COUITheme.colorScheme.labelPrimary)
        CouiText(
            when {
                link != io.github.lswlc33.maibms.transport.LinkState.Connected -> "设备未连接，请连接后再操作。"
                modifying -> "正在保存修改，请等待设备确认。"
                !io.github.lswlc33.maibms.protocol.Perm.canWrite(level) -> "当前权限不足，请先校验密码。"
                else -> "确认后向设备发送控制命令，请阅读下方提示。"
            },
            fontSize = 12.sp, color = COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
        )
        warning?.let {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(COUITheme.colorScheme.errorTextBg.copy(alpha = .55f)).padding(10.dp)
            ) {
                CouiText(it, fontSize = 11.5.sp, color = COUITheme.colorScheme.labelPrimary)
            }
            Spacer(Modifier.height(6.dp))
        }
        if (typed) {
            CouiTextField(
                value = input, onValueChange = { input = it },
                label = "输入「确认」以执行", singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

/* ---------- 权限换级弹窗（卡1 徽章入口） ---------- */

@Composable
fun PermLevelsDialog(onDismiss: () -> Unit) {
    val passwords by MockBms.passwords.collectAsState()
    val plain by MockBms.plainPasswords.collectAsState()
    val level by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val modifying by MockBms.modifying.collectAsState()
    val canAuth = link == io.github.lswlc33.maibms.transport.LinkState.Connected && !modifying
    var editingLevel by remember { mutableStateOf<Int?>(null) }
    var input by remember { mutableStateOf("") }
    var pwError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun authenticate(target: Int, password: String) {
        if (!canAuth || busy) return
        val bad = io.github.lswlc33.maibms.protocol.PasswordCodec.validate(target, password)
        if (bad != null) { pwError = bad; return }
        val address = MockBms.savedAddress
        busy = true
        pwError = null
        scope.launch {
            try {
                val result = io.github.lswlc33.maibms.data.Bms.repository.auth(target, password)
                if (address != MockBms.savedAddress) {
                    pwError = "设备已切换，请重新校验"
                } else if (result >= target) {
                    onDismiss()
                } else {
                    pwError = "校验未通过或设备未应答，请检查密码与连接后重试"
                }
            } catch (e: CancellationException) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                pwError = "连接已结束，请重新连接后校验"
            } catch (e: Exception) {
                pwError = "校验未完成，请检查连接后重试"
            } finally {
                busy = false
            }
        }
    }

    AppDialog(
        onDismiss = onDismiss,
        actions = {
            DialogButtonBar(
                negative = null,
                positive = DialogButtonBarAction("关闭", onClick = onDismiss),
            )
        },
    ) {
        CouiText("切换权限等级", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold,
            color = COUITheme.colorScheme.labelPrimary)
        CouiText("当前 $level 级 · 设备 ${MockBms.deviceLabel}", fontSize = 11.sp,
            color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(top = 4.dp))
        if (editingLevel == 9) {
            CouiText("管理员密码与部分新版固件的参数地址冲突；请先确认设备支持，不要试用未知密码。",
                fontSize = 10.sp, color = COUITheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
        }
        CouiText(
            when {
                busy -> "正在校验，请等待设备确认"
                modifying -> "正在保存修改，请稍后校验"
                canAuth -> "点已记住的等级校验；未设置的等级可输入密码"
                else -> "未连接保护板，连接后才能校验"
            },
            fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        pwError?.let { CouiText(it, color = COUITheme.colorScheme.error, fontSize = 11.sp) }
        passwords.forEach { pw ->
            key("perm-${pw.level}") {
                RadioButtonPreference(
                    title = if (pw.level == 9) "9 级厂家" else "${pw.level} 级",
                    summary = if (plain.containsKey(pw.level)) "已记住" else "未设置",
                    selected = pw.isCurrent,
                    enabled = canAuth && !busy,
                    onClick = {
                        val saved = plain[pw.level]
                        if (saved != null) authenticate(pw.level, saved)
                        else {
                            editingLevel = pw.level
                            input = ""
                            visible = false
                            pwError = null
                        }
                    },
                )
            }
            if (editingLevel == pw.level) {
                CouiTextField(
                    value = input, onValueChange = { input = it; pwError = null },
                    label = if (pw.level == 9) "点分十进制（12 段）" else "输入 ${pw.level} 级密码",
                    singleLine = true, isError = pwError != null, enabled = !busy,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    CouiTextButton(text = if (visible) "隐藏密码" else "显示密码", onClick = { visible = !visible })
                    CouiButton(
                        enabled = canAuth && !busy,
                        onClick = { authenticate(pw.level, input.trim()) },
                    ) { CouiText(if (busy) "校验中" else "校验") }
                }
            }
            HorizontalDivider(color = COUITheme.colorScheme.divider)
        }
    }
}
