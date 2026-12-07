package io.github.lswlc33.maibms.protocol.board

import io.github.lswlc33.maibms.data.DeviceCapabilities
import io.github.lswlc33.maibms.transport.DeviceFamily

/**
 * 国轩保护板的保守只读适配。
 *
 * 官方小程序只证明国轩业务层包含 JBD 路由与 726E/FF00 等服务发现，
 * 没有提供独立的国轩帧定义。因此暂以严格校验的 JBD DD A5/FF AA
 * 读取实现作为兼容假设，始终保留 Guoxuan 家族身份，且不发送写入命令。
 */
class GuoxuanProtocol : ReadOnlyBoardProtocol by JbdProtocol(DeviceFamily.Guoxuan) {
    override val family: DeviceFamily = DeviceFamily.Guoxuan
    override val caps: DeviceCapabilities = DeviceCapabilities.Guoxuan
}
