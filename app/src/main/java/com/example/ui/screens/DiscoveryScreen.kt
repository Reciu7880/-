package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VaultSettings
import com.example.network.DiscoveredLanPeer
import com.example.network.LanStatus
import com.example.ui.theme.CyberCyan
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
import kotlinx.coroutines.launch

@Composable
fun DiscoveryScreen(
    settings: VaultSettings,
    lanStatus: LanStatus,
    discoveredPeers: List<DiscoveredLanPeer>,
    onTriggerScan: () -> Unit,
    onConnectDiscovered: (DiscoveredLanPeer) -> Unit,
    onManualConnect: (host: String, port: String, alias: String) -> Unit,
    onImportInviteCard: (String) -> Unit,
    buildMyInviteCard: suspend () -> String,
    onCopiedNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("42880") }
    var manualAlias by remember { mutableStateOf("") }
    var inviteJsonInput by remember { mutableStateOf("") }

    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian)
    ) {
        // Radar Card
        item(key = "lan_radar") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("局域网自动发现雷达", style = MaterialTheme.typography.titleLarge, color = VaultTextPrimary)
                            Text(
                                text = "mDNS (_cipherlink._tcp.) + UDP 42881 实时广播",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultTextSecondary
                            )
                        }
                        IconButton(
                            onClick = onTriggerScan,
                            modifier = Modifier.testTag("radar_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh_radar),
                                tint = EmeraldGlow
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    LanRadarPulse(
                        peerCount = discoveredPeers.size,
                        modifier = Modifier.size(136.dp)
                    )
                    Spacer(Modifier.height(12.dp))

                    Surface(
                        color = VaultObsidian,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EmeraldCipher.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("本机监听端点", style = MaterialTheme.typography.labelSmall, color = VaultTextMuted)
                                Text(
                                    text = "${lanStatus.localIp}:${lanStatus.listeningPort}",
                                    style = MonoCodeStyle,
                                    color = EmeraldGlow
                                )
                            }
                            Text(
                                text = "指纹 ${settings.shortFingerprint}",
                                style = MonoCodeStyle,
                                color = CyberCyan
                            )
                        }
                    }
                }
            }
        }

        // Discovered Peers Section
        item(key = "discovered_header") {
            Text(
                text = "附近在线节点（${discoveredPeers.size}）",
                style = MaterialTheme.typography.titleMedium,
                color = VaultTextPrimary
            )
        }

        if (discoveredPeers.isEmpty()) {
            item(key = "no_discovered_peers") {
                Surface(
                    color = VaultCharcoal,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, VaultBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("暂未发现同一局域网下的其他 CipherLink 设备", style = MaterialTheme.typography.titleSmall, color = VaultTextPrimary)
                        Text(
                            "请确保两台设备连接同一 Wi-Fi / 局域网，或使用下方「手动 IP 直连」跨网段建立加密握手。",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultTextSecondary
                        )
                    }
                }
            }
        } else {
            items(discoveredPeers, key = { it.deviceId }) { peer ->
                Surface(
                    color = VaultCharcoal,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, EmeraldCipher.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onConnectDiscovered(peer) }
                        .testTag("discovered_peer_${peer.deviceId}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = EmeraldContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Devices, contentDescription = null, tint = EmeraldGlow)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.displayName, style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                            Text(
                                text = "${peer.host}:${peer.port} · ${peer.platform}",
                                style = MonoCodeStyle,
                                color = CyberCyan
                            )
                            Text(
                                text = "公钥 ${peer.shortFingerprint}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VaultTextMuted
                            )
                        }
                        Surface(
                            color = EmeraldCipher,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "握手连接",
                                style = MaterialTheme.typography.labelLarge,
                                color = VaultObsidian,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        // Manual IP:Port Direct Connect
        item(key = "manual_connect_card") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Link, contentDescription = null, tint = EmeraldGlow)
                        Spacer(Modifier.width(8.dp))
                        Text("手动 IP / 端口点对点直连", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            label = { Text("局域网 IP") },
                            placeholder = { Text("192.168.1.100", color = VaultTextMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldCipher,
                                unfocusedBorderColor = VaultBorder
                            ),
                            modifier = Modifier
                                .weight(1.6f)
                                .testTag("manual_ip_input")
                        )
                        OutlinedTextField(
                            value = manualPort,
                            onValueChange = { manualPort = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("端口") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldCipher,
                                unfocusedBorderColor = VaultBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_port_input")
                        )
                    }
                    OutlinedTextField(
                        value = manualAlias,
                        onValueChange = { manualAlias = it },
                        label = { Text("备注名称（可选）") },
                        placeholder = { Text("例如：工作室电脑 / 同事手机", color = VaultTextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldCipher,
                            unfocusedBorderColor = VaultBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_alias_input")
                    )
                    Button(
                        onClick = { onManualConnect(manualIp, manualPort, manualAlias) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldCipher,
                            contentColor = VaultObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("manual_connect_button")
                    ) {
                        Text("发起 E2EE 加密握手", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Peer Invite Card Share / Import
        item(key = "invite_card") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("节点公钥邀请卡片（跨端配对）", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                    Text(
                        "复制本机含 ECDH 公钥与局域网端点的 JSON 卡片发给对端，或粘贴对端卡片一键建立加密会话。",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultTextSecondary
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val card = buildMyInviteCard()
                                clipboard.setText(AnnotatedString(card))
                                onCopiedNotice("已复制本机节点公钥邀请卡片")
                            }
                        },
                        border = BorderStroke(1.dp, EmeraldCipher.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("copy_my_invite_card_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = EmeraldGlow, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("复制我的节点邀请卡片", color = EmeraldGlow)
                    }
                    OutlinedTextField(
                        value = inviteJsonInput,
                        onValueChange = { inviteJsonInput = it },
                        label = { Text("粘贴对端节点邀请卡片 JSON") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = VaultBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_invite_input")
                    )
                    OutlinedButton(
                        onClick = {
                            onImportInviteCard(inviteJsonInput)
                            inviteJsonInput = ""
                        },
                        enabled = inviteJsonInput.isNotBlank(),
                        border = BorderStroke(1.dp, VaultBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("import_invite_button")
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("导入卡片并建立加密通道", color = VaultTextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun LanRadarPulse(
    peerCount: Int,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "radar")
    val p1 by infinite.animateFloat(0.15f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "r1")
    val p2 by infinite.animateFloat(0.15f, 1f, infiniteRepeatable(tween(2200, delayMillis = 1100, easing = LinearEasing), RepeatMode.Restart), label = "r2")

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f - 4f
            drawCircle(color = VaultBorder.copy(alpha = 0.5f), radius = maxR, center = center, style = Stroke(1.5f))
            drawCircle(color = VaultBorder.copy(alpha = 0.35f), radius = maxR * 0.62f, center = center, style = Stroke(1.2f))
            drawCircle(
                color = EmeraldGlow.copy(alpha = (1f - p1) * 0.7f),
                radius = maxR * p1,
                center = center,
                style = Stroke(2.5f)
            )
            drawCircle(
                color = CyberCyan.copy(alpha = (1f - p2) * 0.6f),
                radius = maxR * p2,
                center = center,
                style = Stroke(2f)
            )
        }
        Surface(
            color = EmeraldContainer,
            shape = CircleShape,
            border = BorderStroke(1.dp, EmeraldCipher),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Radar,
                    contentDescription = null,
                    tint = EmeraldGlow,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        if (peerCount > 0) {
            Surface(
                color = EmeraldCipher,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Text(
                    text = "+$peerCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = VaultObsidian,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
