package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.StorageDiagnostics
import com.example.data.local.VaultSettings
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrimsonBurn
import com.example.ui.theme.CrimsonBurnContainer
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

@Composable
fun PrivacyVaultScreen(
    settings: VaultSettings,
    diagnostics: StorageDiagnostics,
    onUpdateDisplayName: (String) -> Unit,
    onToggleFlagSecure: (Boolean) -> Unit,
    onToggleReadReceipts: (Boolean) -> Unit,
    onToggleTypingIndicators: (Boolean) -> Unit,
    onConfigurePin: (String) -> Unit,
    onDisablePin: () -> Unit,
    onLockNow: () -> Unit,
    onRotateIdentityKey: () -> Unit,
    onPurgeLocalMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    var nameInput by remember(settings.displayName) { mutableStateOf(settings.displayName) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showRotateDialog by remember { mutableStateOf(false) }
    var showPurgeDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian)
    ) {
        // Identity & Hardware Keystore Card
        item(key = "identity_card") {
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
                        Icon(Icons.Default.Person, contentDescription = null, tint = EmeraldGlow)
                        Spacer(Modifier.width(8.dp))
                        Text("本机加密身份与密钥库", style = MaterialTheme.typography.titleLarge, color = VaultTextPrimary)
                    }
                    Text(
                        text = "设备 ID：${settings.deviceId}  ·  ECDH P-256 指纹：${settings.shortFingerprint}",
                        style = MonoCodeStyle,
                        color = EmeraldGlow
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("节点显示昵称") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldCipher,
                                unfocusedBorderColor = VaultBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("display_name_input")
                        )
                        Button(
                            onClick = { onUpdateDisplayName(nameInput) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldCipher,
                                contentColor = VaultObsidian
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("save_display_name_button")
                        ) {
                            Text("保存")
                        }
                    }
                    OutlinedButton(
                        onClick = { showRotateDialog = true },
                        border = BorderStroke(1.dp, AmberAlert.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("rotate_key_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = AmberAlert, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("轮换本机 ECDH 身份密钥对（触发对端安全码提醒）", color = AmberAlert)
                    }
                }
            }
        }

        // Privacy & Screen Protection Card
        item(key = "privacy_switches") {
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
                        Icon(Icons.Default.Screenshot, contentDescription = null, tint = CyberCyan)
                        Spacer(Modifier.width(8.dp))
                        Text("隐私与防截屏防护", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                    }

                    PrivacyToggleRow(
                        title = "防截屏与最近任务遮罩 (FLAG_SECURE)",
                        subtitle = "开启后阻止系统截屏、录屏及远程投屏/预览串流（实体机推荐开启，投屏或云端预览时将显示黑屏）",
                        checked = settings.flagSecureEnabled,
                        testTag = "toggle_flag_secure",
                        onCheckedChange = onToggleFlagSecure
                    )
                    HorizontalDivider(color = VaultBorder)
                    PrivacyToggleRow(
                        title = "发送已读回执（双翡翠绿勾）",
                        subtitle = "开启后阅读对方消息将回传 READ 加密回执",
                        checked = settings.readReceiptsEnabled,
                        testTag = "toggle_read_receipts",
                        onCheckedChange = onToggleReadReceipts
                    )
                    HorizontalDivider(color = VaultBorder)
                    PrivacyToggleRow(
                        title = "发送实时输入状态指示",
                        subtitle = "输入时向对端发送临时 TYPING 脉冲信号",
                        checked = settings.typingIndicatorsEnabled,
                        testTag = "toggle_typing_indicators",
                        onCheckedChange = onToggleTypingIndicators
                    )
                }
            }
        }

        // Vault App Lock Card
        item(key = "app_lock_card") {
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
                        Icon(Icons.Default.Lock, contentDescription = null, tint = AmberAlert)
                        Spacer(Modifier.width(8.dp))
                        Text("金库应用锁（6 位加盐 PBKDF2 PIN）", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                    }
                    Text(
                        text = if (settings.appLockEnabled) {
                            "状态：已启用 · 切至后台返回后将自动上锁，需验证 PIN 解锁。"
                        } else {
                            "状态：未启用 · 设置 6 位数字密码后可保护本地 SQLite 聊天界面。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (settings.appLockEnabled) EmeraldGlow else VaultTextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { showPinDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldCipher,
                                contentColor = VaultObsidian
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("setup_pin_button")
                        ) {
                            Text(if (settings.appLockEnabled) "修改 PIN" else "设置 6 位 PIN")
                        }
                        if (settings.appLockEnabled) {
                            OutlinedButton(
                                onClick = onLockNow,
                                border = BorderStroke(1.dp, AmberAlert),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("privacy_lock_now_button")
                            ) {
                                Text("立即锁定", color = AmberAlert)
                            }
                        }
                    }
                    if (settings.appLockEnabled) {
                        TextButton(
                            onClick = onDisablePin,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("关闭应用锁", color = CrimsonBurn)
                        }
                    }
                }
            }
        }

        // SQLite WAL Storage Performance Card
        item(key = "sqlite_diagnostics") {
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storage, contentDescription = null, tint = EmeraldGlow)
                        Spacer(Modifier.width(8.dp))
                        Text("SQLite 本地存储与读写性能", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                    }
                    DiagnosticRow("日志并发引擎", diagnostics.journalMode)
                    DiagnosticRow("复合索引消息数", "${diagnostics.totalMessages} 条")
                    DiagnosticRow("沙盒加密附件", "${diagnostics.encryptedAttachments} 个")
                    DiagnosticRow("已知加密节点", "${diagnostics.peerCount} 个")
                    DiagnosticRow("数据库占用（DB+WAL）", "${diagnostics.databaseSizeKb} KB")

                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showPurgeDialog = true },
                        border = BorderStroke(1.dp, CrimsonBurn.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CrimsonBurnContainer.copy(alpha = 0.4f)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("purge_local_db_button")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, tint = CrimsonBurn, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("安全销毁全部本地消息与密文附件", color = CrimsonBurn)
                    }
                }
            }
        }
    }

    // Configure PIN Dialog
    if (showPinDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            containerColor = VaultCharcoal,
            title = { Text("设置 6 位金库应用锁 PIN", color = VaultTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pin1,
                        onValueChange = { pin1 = it.filter { ch -> ch.isDigit() }.take(6); err = null },
                        label = { Text("输入 6 位数字 PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.testTag("pin_input_first")
                    )
                    OutlinedTextField(
                        value = pin2,
                        onValueChange = { pin2 = it.filter { ch -> ch.isDigit() }.take(6); err = null },
                        label = { Text("再次确认 6 位 PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.testTag("pin_input_confirm")
                    )
                    if (err != null) {
                        Text(err!!, color = CrimsonBurn, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when {
                            pin1.length != 6 -> err = "PIN 码必须为 6 位数字"
                            pin1 != pin2 -> err = "两次输入的 PIN 码不一致"
                            else -> {
                                onConfigurePin(pin1)
                                showPinDialog = false
                            }
                        }
                    }
                ) {
                    Text("确认启用", color = EmeraldGlow)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text("取消", color = VaultTextSecondary)
                }
            }
        )
    }

    if (showRotateDialog) {
        AlertDialog(
            onDismissRequest = { showRotateDialog = false },
            containerColor = VaultCharcoal,
            title = { Text("确认轮换本机身份密钥？", color = VaultTextPrimary) },
            text = {
                Text(
                    "将重新生成 ECDH P-256 身份密钥对并通过 Android Keystore 封装。对端联系人会立即收到「密钥变更安全提醒」，需重新核对 60 位安全码。",
                    color = VaultTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRotateIdentityKey()
                        showRotateDialog = false
                    }
                ) {
                    Text("确认轮换", color = AmberAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRotateDialog = false }) {
                    Text("取消", color = VaultTextSecondary)
                }
            }
        )
    }

    if (showPurgeDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeDialog = false },
            containerColor = VaultCharcoal,
            title = { Text("安全销毁所有本地记录？", color = CrimsonBurn) },
            text = {
                Text(
                    "将立即清空本地 SQLite 所有消息记录并随机覆写粉碎私有沙盒内的全部加密附件，此操作不可恢复。",
                    color = VaultTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onPurgeLocalMessages()
                        showPurgeDialog = false
                    }
                ) {
                    Text("确认销毁", color = CrimsonBurn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeDialog = false }) {
                    Text("取消", color = VaultTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun PrivacyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = VaultTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VaultTextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = VaultObsidian,
                checkedTrackColor = EmeraldCipher,
                uncheckedThumbColor = VaultTextSecondary,
                uncheckedTrackColor = VaultSlate
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = VaultTextSecondary)
        Text(value, style = MonoCodeStyle, color = EmeraldGlow)
    }
}
