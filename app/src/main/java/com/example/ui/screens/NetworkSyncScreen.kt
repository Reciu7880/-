package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.LinkedDeviceEntity
import com.example.data.local.PendingSyncEventEntity
import com.example.data.local.TransportMode
import com.example.data.local.VaultSettings
import com.example.network.LanStatus
import com.example.network.VpsConnectionState
import com.example.network.WireJsonCodec
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberCyanContainer
import com.example.ui.theme.EmeraldCipher
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.VaultBorder
import com.example.ui.theme.VaultCharcoal
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultSlate
import com.example.ui.theme.VaultTextMuted
import com.example.ui.theme.VaultTextPrimary
import com.example.ui.theme.VaultTextSecondary

@Composable
fun NetworkSyncScreen(
    settings: VaultSettings,
    lanStatus: LanStatus,
    vpsState: VpsConnectionState,
    linkedDevices: List<LinkedDeviceEntity>,
    pendingEvents: List<PendingSyncEventEntity>,
    onSaveTransportConfig: (TransportMode, String, String, String) -> Unit,
    onCopiedNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedMode by remember { mutableStateOf(settings.transportMode) }
    var lanPortText by remember { mutableStateOf(settings.lanListenPort.toString()) }
    var vpsUrlText by remember { mutableStateOf(settings.vpsRelayUrl) }
    var vpsTokenText by remember { mutableStateOf(settings.vpsRelayToken) }
    var showSpec by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current

    LaunchedEffect(settings.transportMode, settings.lanListenPort, settings.vpsRelayUrl) {
        selectedMode = settings.transportMode
        lanPortText = settings.lanListenPort.toString()
        if (vpsUrlText.isEmpty() && settings.vpsRelayUrl.isNotEmpty()) {
            vpsUrlText = settings.vpsRelayUrl
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian)
    ) {
        // Transport Architecture Switcher
        item(key = "transport_switcher") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("可插拔传输通道（LAN / VPS 中转）", style = MaterialTheme.typography.titleLarge, color = VaultTextPrimary)
                    Text(
                        "加密信封协议在局域网直连与自建 VPS 中转间完全一致，未来上线 VPS 仅需一键切换，无需重构业务与数据库。",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultTextSecondary
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TransportModeOption(
                            title = "局域网直连",
                            subtitle = "LAN P2P · 零服务器",
                            icon = Icons.Default.Lan,
                            selected = selectedMode == TransportMode.LAN_P2P,
                            accent = EmeraldGlow,
                            bgSelected = EmeraldContainer,
                            testTag = "mode_lan_p2p",
                            onClick = { selectedMode = TransportMode.LAN_P2P },
                            modifier = Modifier.weight(1f)
                        )
                        TransportModeOption(
                            title = "VPS 中转",
                            subtitle = "WSS 长连接 · 跨网",
                            icon = Icons.Default.CloudQueue,
                            selected = selectedMode == TransportMode.VPS_WSS,
                            accent = CyberCyan,
                            bgSelected = CyberCyanContainer,
                            testTag = "mode_vps_wss",
                            onClick = { selectedMode = TransportMode.VPS_WSS },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // LAN Port Field
                    OutlinedTextField(
                        value = lanPortText,
                        onValueChange = { lanPortText = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("局域网 TCP 监听端口（当前：${lanStatus.localIp}:${lanStatus.listeningPort}）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldCipher,
                            unfocusedBorderColor = VaultBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // VPS Config Fields
                    AnimatedVisibility(visible = selectedMode == TransportMode.VPS_WSS) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = vpsUrlText,
                                onValueChange = { vpsUrlText = it },
                                label = { Text("自建 VPS WebSocket 地址（强制 wss://）") },
                                placeholder = { Text("wss://relay.yourdomain.com/ws", color = VaultTextMuted) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyberCyan,
                                    unfocusedBorderColor = VaultBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vps_url_input")
                            )
                            OutlinedTextField(
                                value = vpsTokenText,
                                onValueChange = { vpsTokenText = it },
                                label = { Text("VPS 接入令牌 Token（可选）") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyberCyan,
                                    unfocusedBorderColor = VaultBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vps_token_input")
                            )
                            val vpsLabel = when (vpsState) {
                                is VpsConnectionState.Connected -> "状态：已连接到 ${vpsState.endpoint}"
                                is VpsConnectionState.Connecting -> "状态：正在建立 TLS/WSS 握手…"
                                is VpsConnectionState.Error -> "状态：${vpsState.message}"
                                VpsConnectionState.Disconnected -> "状态：未连接（保存后立即发起连接）"
                            }
                            Text(
                                text = vpsLabel,
                                style = MonoCodeStyle,
                                color = when (vpsState) {
                                    is VpsConnectionState.Connected -> EmeraldGlow
                                    is VpsConnectionState.Error -> AmberAlert
                                    else -> VaultTextSecondary
                                }
                            )
                        }
                    }

                    Button(
                        onClick = { onSaveTransportConfig(selectedMode, lanPortText, vpsUrlText, vpsTokenText) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedMode == TransportMode.VPS_WSS) CyberCyan else EmeraldCipher,
                            contentColor = VaultObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_transport_button")
                    ) {
                        Text("保存并应用传输模式", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Sync Outbox Queue Telemetry
        item(key = "sync_outbox") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Sync, contentDescription = null, tint = EmeraldGlow)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("跨端离线同步出站队列", style = MaterialTheme.typography.titleSmall, color = VaultTextPrimary)
                            Text(
                                text = "全局单调序号 syncSeq #${settings.syncSeq} · 断网自动缓存重放",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultTextSecondary
                            )
                        }
                    }
                    Surface(
                        color = if (pendingEvents.isEmpty()) EmeraldContainer else VaultSlate,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "${pendingEvents.size} 待发",
                            style = MonoCodeStyle,
                            color = if (pendingEvents.isEmpty()) EmeraldGlow else AmberAlert,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Linked Devices Header
        item(key = "linked_devices_header") {
            Text(
                text = "已关联多端设备（${linkedDevices.size}）",
                style = MaterialTheme.typography.titleMedium,
                color = VaultTextPrimary
            )
        }

        items(linkedDevices, key = { it.deviceId }) { dev ->
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Devices, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dev.deviceName, style = MaterialTheme.typography.titleSmall, color = VaultTextPrimary)
                        Text(
                            text = "${dev.platform} · ${dev.lanAddress}",
                            style = MonoCodeStyle,
                            color = VaultTextSecondary
                        )
                        Text(
                            text = "同步位点 #${dev.lastSyncedSeq} · 指纹 ${dev.publicKeyFingerprint}",
                            style = MaterialTheme.typography.labelSmall,
                            color = VaultTextMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (dev.isConnected) EmeraldGlow else VaultTextMuted)
                    )
                }
            }
        }

        // Cross-Platform Open Protocol Spec Inspector
        item(key = "protocol_spec") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSpec = !showSpec },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Code, contentDescription = null, tint = CyberCyan)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("CipherLink v1 跨平台信封协议", style = MaterialTheme.typography.titleSmall, color = VaultTextPrimary)
                                Text("供未来 VPS 转发服务 / 桌面 / Web 端对接", style = MaterialTheme.typography.bodySmall, color = VaultTextSecondary)
                            }
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(WireJsonCodec.sampleProtocolSpecJson()))
                                onCopiedNotice("已复制 CipherLink v1 协议 JSON 示例")
                            }
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "复制协议", tint = EmeraldGlow)
                        }
                    }
                    AnimatedVisibility(visible = showSpec) {
                        Surface(
                            color = VaultObsidian,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, VaultBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Text(
                                text = WireJsonCodec.sampleProtocolSpecJson(),
                                style = MonoCodeStyle,
                                color = EmeraldGlow,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportModeOption(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    bgSelected: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) bgSelected else VaultSlate,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (selected) accent else VaultBorder),
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = if (selected) accent else VaultTextSecondary)
            Text(title, style = MaterialTheme.typography.titleSmall, color = VaultTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = if (selected) accent else VaultTextMuted)
        }
    }
}
