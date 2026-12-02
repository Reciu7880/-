package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PeerEntity
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.AmberAlertContainer
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldCipher
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoSafetyNumberStyle
import com.example.ui.theme.VaultBorder
import com.example.ui.theme.VaultCharcoal
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultSlate
import com.example.ui.theme.VaultTextPrimary
import com.example.ui.theme.VaultTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafetyNumberScreen(
    peer: PeerEntity?,
    onBack: () -> Unit,
    onToggleVerified: (String, Boolean) -> Unit,
    onCopiedNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian)
            .navigationBarsPadding()
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = VaultCharcoal,
                titleContentColor = VaultTextPrimary
            ),
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("safety_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = VaultTextPrimary
                    )
                }
            },
            title = { Text("校验安全码指纹") }
        )

        if (peer == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("未选择联系人", color = VaultTextSecondary)
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Status Pill
            val statusColor = when {
                peer.keyChangedAlert -> AmberAlert
                peer.isVerified -> EmeraldGlow
                else -> CyberCyan
            }
            val statusBg = when {
                peer.keyChangedAlert -> AmberAlertContainer
                peer.isVerified -> EmeraldContainer
                else -> VaultSlate
            }
            val statusText = when {
                peer.keyChangedAlert -> "检测到对方身份密钥变更，请重新核对"
                peer.isVerified -> "安全码已校验 · 端到端加密受信"
                else -> "待线下核对 60 位安全码"
            }

            Surface(
                color = statusBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            peer.keyChangedAlert -> Icons.Default.Warning
                            peer.isVerified -> Icons.Default.VerifiedUser
                            else -> Icons.Default.Shield
                        },
                        contentDescription = null,
                        tint = statusColor
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(peer.displayName, style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                        Text(statusText, style = MaterialTheme.typography.bodySmall, color = statusColor)
                    }
                }
            }

            // Symmetric Cryptographic Visual Identicon Canvas
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.size(164.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(18.dp)
                ) {
                    SafetyIdenticonMatrix(
                        seedText = peer.safetyNumber,
                        verified = peer.isVerified,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 60-Digit Signal-Style Safety Number Grid (4 rows x 3 groups of 5 digits)
            val groups = peer.safetyNumber.split(" ").filter { it.isNotBlank() }
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "60 位安全码指纹（SHA-256 × 5200 轮）",
                        style = MaterialTheme.typography.labelMedium,
                        color = VaultTextSecondary
                    )
                    groups.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { block ->
                                Text(
                                    text = block,
                                    style = MonoSafetyNumberStyle,
                                    color = if (peer.isVerified) EmeraldGlow else VaultTextPrimary
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "公钥摘要：${peer.shortFingerprint}",
                        style = MonoCodeStyle,
                        color = VaultTextSecondary
                    )
                }
            }

            Text(
                text = "若双方设备上的 60 位数字与对称矩阵完全一致，即可确认你们之间的 ECDH P-256 加密链路未被任何局域网或中转节点劫持。",
                style = MaterialTheme.typography.bodySmall,
                color = VaultTextSecondary,
                textAlign = TextAlign.Center
            )

            Button(
                onClick = { onToggleVerified(peer.peerId, !peer.isVerified) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (peer.isVerified) VaultSlate else EmeraldCipher,
                    contentColor = if (peer.isVerified) VaultTextPrimary else VaultObsidian
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("verify_safety_number_button")
            ) {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (peer.isVerified) "取消已验证标记" else "确认安全码一致并标记为已验证",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(peer.safetyNumber))
                    onCopiedNotice("已复制 60 位安全码指纹")
                },
                border = BorderStroke(1.dp, VaultBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("copy_safety_number_button")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = EmeraldGlow, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("复制安全码用于跨设备核对", color = VaultTextPrimary)
            }
        }
    }
}

@Composable
private fun SafetyIdenticonMatrix(
    seedText: String,
    verified: Boolean,
    modifier: Modifier = Modifier
) {
    val digits = seedText.filter { it.isDigit() }.ifEmpty { "01234567890123456789" }
    Canvas(modifier = modifier) {
        val grid = 7
        val gap = size.width * 0.04f
        val cell = (size.width - gap * (grid - 1)) / grid
        val primary = if (verified) EmeraldGlow else CyberCyan
        val secondary = if (verified) EmeraldCipher.copy(alpha = 0.45f) else VaultBorder

        for (r in 0 until grid) {
            for (c in 0 until (grid + 1) / 2) {
                val idx = (r * 4 + c) % digits.length
                val v = digits[idx].digitToInt()
                val active = v % 2 == 0 || (r == 3 && c == 3)
                val color = when {
                    r == 3 && c == 3 -> primary
                    active && v >= 5 -> primary
                    active -> secondary
                    else -> VaultSlate.copy(alpha = 0.45f)
                }
                val xLeft = c * (cell + gap)
                val xRight = (grid - 1 - c) * (cell + gap)
                val y = r * (cell + gap)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(xLeft, y),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(cell * 0.22f, cell * 0.22f)
                )
                if (xRight != xLeft) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(xRight, y),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(cell * 0.22f, cell * 0.22f)
                    )
                }
            }
        }
    }
}
