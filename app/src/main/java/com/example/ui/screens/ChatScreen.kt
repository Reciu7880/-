package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerEntity
import com.example.data.local.TransportMode
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.AmberAlertContainer
import com.example.ui.theme.CrimsonBurn
import com.example.ui.theme.CrimsonBurnContainer
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.EmeraldBubbleBorder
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
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    peer: PeerEntity?,
    conversation: ConversationEntity?,
    messages: List<MessageEntity>,
    transportMode: TransportMode,
    showBackButton: Boolean,
    decryptText: (MessageEntity) -> String,
    decryptAttachment: suspend (MessageEntity) -> ByteArray?,
    onBack: () -> Unit,
    onSendText: (String) -> Unit,
    onComposerTextChanged: (String) -> Unit,
    onSendAttachment: (Uri, Boolean) -> Unit,
    onExportAttachment: (MessageEntity, Uri) -> Unit,
    onRecallMessage: (String) -> Unit,
    onSetDisappearingTimer: (Long) -> Unit,
    onOpenSafetyNumber: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    var inputText by remember { mutableStateOf("") }
    var showTimerSheet by remember { mutableStateOf(false) }
    var selectedMessageForActions by remember { mutableStateOf<MessageEntity?>(null) }
    var metadataInspectMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var pendingExportMessage by remember { mutableStateOf<MessageEntity?>(null) }

    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    // Lightweight 1-second ticker strictly when disappearing messages are present
    val hasActiveTimers = remember(messages) { messages.any { it.expiresAt != null } }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(hasActiveTimers) {
        while (hasActiveTimers) {
            nowTick = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // Zero-permission Android Photo Picker (Google Play compliant)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSendAttachment(uri, true)
    }

    // Zero-permission Storage Access Framework file picker
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onSendAttachment(uri, false)
    }

    // Zero-permission SAF export destination picker
    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val msg = pendingExportMessage
        if (destUri != null && msg != null) {
            onExportAttachment(msg, destUri)
        }
        pendingExportMessage = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian)
            .imePadding()
    ) {
        // Chat TopAppBar
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = VaultCharcoal,
                titleContentColor = VaultTextPrimary
            ),
            navigationIcon = {
                if (showBackButton) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = VaultTextPrimary
                        )
                    }
                }
            },
            title = {
                Column(
                    modifier = Modifier
                        .clickable(onClick = onOpenSafetyNumber)
                        .testTag("chat_header_safety_trigger")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = peer?.displayName ?: "加密会话",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        if (peer?.keyChangedAlert == true) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = stringResource(R.string.cd_key_warning_badge),
                                tint = AmberAlert,
                                modifier = Modifier.size(16.dp)
                            )
                        } else if (peer?.isVerified == true) {
                            Icon(
                                Icons.Default.VerifiedUser,
                                contentDescription = stringResource(R.string.cd_verified_badge),
                                tint = EmeraldGlow,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    val subtitle = when {
                        conversation?.isTyping == true -> "对方正在输入…"
                        peer?.isSelfChannel == true -> "E2EE 本机金库 · 多端同步基准"
                        transportMode == TransportMode.VPS_WSS -> "VPS WSS 中转 · E2EE"
                        peer?.lanHost != null -> "LAN ${peer.lanHost}:${peer.lanPort} · E2EE"
                        else -> "端到端加密通道"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (conversation?.isTyping == true) EmeraldGlow else VaultTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                IconButton(
                    onClick = { showTimerSheet = true },
                    modifier = Modifier.testTag("chat_disappearing_timer_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = stringResource(R.string.cd_disappearing_timer),
                        tint = if ((conversation?.disappearingSeconds ?: 0L) > 0L) AmberAlert else VaultTextSecondary
                    )
                }
                IconButton(
                    onClick = onOpenSafetyNumber,
                    modifier = Modifier.testTag("chat_safety_number_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = stringResource(R.string.cd_safety_number),
                        tint = if (peer?.isVerified == true) EmeraldGlow else AmberAlert
                    )
                }
            }
        )

        // Key-Change Security Warning Banner
        AnimatedVisibility(visible = peer?.keyChangedAlert == true) {
            Surface(
                color = AmberAlertContainer,
                border = BorderStroke(1.dp, AmberAlert.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSafetyNumber)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = AmberAlert)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "对方身份密钥已变更",
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberAlert
                        )
                        Text(
                            "点击立即核对 60 位安全码指纹，确认无中间人风险。",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultTextPrimary
                        )
                    }
                }
            }
        }

        // Disappearing Timer Active Bar
        val activeTimerSec = conversation?.disappearingSeconds ?: 0L
        AnimatedVisibility(visible = activeTimerSec > 0L) {
            Surface(
                color = VaultSlate,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTimerSheet = true }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.Timer,
                        contentDescription = null,
                        tint = AmberAlert,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "阅后即焚已开启：消息将在 ${formatTimerLabel(activeTimerSec)} 后自动从 SQLite 与磁盘销毁",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberAlert
                    )
                }
            }
        }

        // Message Timeline
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            items(messages, key = { it.messageId }) { msg ->
                when (msg.messageType) {
                    MessageType.SYSTEM_SECURITY, MessageType.SYSTEM_TIMER -> {
                        SystemEventChip(message = msg)
                    }
                    else -> {
                        EncryptedMessageBubble(
                            message = msg,
                            decryptedText = decryptText(msg),
                            nowTick = nowTick,
                            decryptAttachment = decryptAttachment,
                            onLongClick = { selectedMessageForActions = msg },
                            onExportFile = {
                                pendingExportMessage = msg
                                exportFileLauncher.launch(msg.attachmentName ?: "cipherlink_export")
                            }
                        )
                    }
                }
            }

            if (conversation?.isTyping == true) {
                item(key = "typing_indicator") {
                    TypingIndicatorBubble()
                }
            }
        }

        // Encrypted Composer Bar
        Surface(
            color = VaultCharcoal,
            border = BorderStroke(1.dp, VaultBorder.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(
                    onClick = {
                        imagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.testTag("attach_image_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = stringResource(R.string.cd_attach_image),
                        tint = CyberCyan
                    )
                }
                IconButton(
                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("attach_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = stringResource(R.string.cd_attach_file),
                        tint = VaultTextSecondary
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = {
                        inputText = it
                        onComposerTextChanged(it)
                    },
                    placeholder = { Text("输入端到端加密消息…", color = VaultTextMuted) },
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldCipher,
                        unfocusedBorderColor = VaultBorder,
                        focusedContainerColor = VaultObsidian,
                        unfocusedContainerColor = VaultObsidian
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = if (inputText.isNotBlank()) EmeraldCipher else VaultSlate,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(enabled = inputText.isNotBlank()) {
                            onSendText(inputText)
                            inputText = ""
                        }
                        .testTag("chat_send_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_message),
                            tint = if (inputText.isNotBlank()) VaultObsidian else VaultTextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    // Message Action Bottom Sheet (Recall, Copy, Crypto Metadata)
    selectedMessageForActions?.let { msg ->
        ModalBottomSheet(
            onDismissRequest = { selectedMessageForActions = null },
            containerColor = VaultCharcoal,
            contentColor = VaultTextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("加密消息操作", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                HorizontalDivider(color = VaultBorder)

                if (!msg.isRecalled) {
                    SheetActionItem(
                        icon = Icons.Default.ContentCopy,
                        label = "复制明文内容",
                        tint = VaultTextPrimary,
                        onClick = {
                            clipboard.setText(AnnotatedString(decryptText(msg)))
                            selectedMessageForActions = null
                        }
                    )
                }

                if (msg.isOutgoing && !msg.isRecalled) {
                    SheetActionItem(
                        icon = Icons.Default.DeleteForever,
                        label = "双向撤回（对端与关联设备同步擦除）",
                        tint = CrimsonBurn,
                        testTag = "action_recall_message",
                        onClick = {
                            onRecallMessage(msg.messageId)
                            selectedMessageForActions = null
                        }
                    )
                }

                SheetActionItem(
                    icon = Icons.Default.Info,
                    label = "查看加密信封与棘轮元数据",
                    tint = EmeraldGlow,
                    onClick = {
                        metadataInspectMessage = msg
                        selectedMessageForActions = null
                    }
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Disappearing Timer Selection Sheet
    if (showTimerSheet) {
        val options = listOf(
            0L to "关闭阅后即焚",
            10L to "10 秒（快速自毁演示）",
            60L to "1 分钟",
            3600L to "1 小时",
            86400L to "24 小时"
        )
        ModalBottomSheet(
            onDismissRequest = { showTimerSheet = false },
            containerColor = VaultCharcoal
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("设置阅后即焚自毁时长", style = MaterialTheme.typography.titleMedium, color = VaultTextPrimary)
                Text(
                    "到期后将自动从本地 SQLite 数据库清除并覆写粉碎加密附件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultTextSecondary
                )
                Spacer(Modifier.height(6.dp))
                options.forEach { (sec, label) ->
                    val selected = (conversation?.disappearingSeconds ?: 0L) == sec
                    Surface(
                        color = if (selected) EmeraldContainer else VaultSlate,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (selected) EmeraldCipher else VaultBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSetDisappearingTimer(sec)
                                showTimerSheet = false
                            }
                            .testTag("timer_option_$sec")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = if (selected) EmeraldGlow else VaultTextPrimary)
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = EmeraldGlow)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Crypto Metadata Dialog
    metadataInspectMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { metadataInspectMessage = null },
            containerColor = VaultCharcoal,
            title = { Text("端到端加密信封详情", color = VaultTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("算法套件：ECDH P-256 + HKDF-SHA256 + AES-256-GCM", style = MonoCodeStyle, color = EmeraldGlow)
                    Text("消息 UUID：${msg.messageId.take(18)}…", style = MonoCodeStyle, color = VaultTextSecondary)
                    Text("对称棘轮步进：#${msg.ratchetStep}", style = MonoCodeStyle, color = VaultTextSecondary)
                    Text("多端同步序号：syncSeq #${msg.syncSeq}", style = MonoCodeStyle, color = CyberCyan)
                    Text("本地落盘模式：SQLite WAL + Android Keystore AEAD", style = MonoCodeStyle, color = VaultTextSecondary)
                    if (!msg.attachmentSha256.isNullOrBlank()) {
                        Text("附件 SHA-256：${msg.attachmentSha256.take(24)}…", style = MonoCodeStyle, color = AmberAlert)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { metadataInspectMessage = null }) {
                    Text("关闭", color = EmeraldGlow)
                }
            }
        )
    }
}

@Composable
private fun SystemEventChip(message: MessageEntity) {
    val isTimer = message.messageType == MessageType.SYSTEM_TIMER
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = VaultCharcoal,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (isTimer) AmberAlert.copy(alpha = 0.4f) else EmeraldCipher.copy(alpha = 0.35f)),
            modifier = Modifier.widthIn(max = 340.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isTimer) Icons.Default.Timer else Icons.Default.Lock,
                    contentDescription = null,
                    tint = if (isTimer) AmberAlert else EmeraldGlow,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = message.previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultTextSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EncryptedMessageBubble(
    message: MessageEntity,
    decryptedText: String,
    nowTick: Long,
    decryptAttachment: suspend (MessageEntity) -> ByteArray?,
    onLongClick: () -> Unit,
    onExportFile: () -> Unit
) {
    val align = if (message.isOutgoing) Alignment.CenterEnd else Alignment.CenterStart
    val containerColor = when {
        message.isRecalled -> VaultCharcoal
        message.isOutgoing -> EmeraldContainer
        else -> VaultSlate
    }
    val borderColor = when {
        message.isRecalled -> VaultBorder
        message.isOutgoing -> EmeraldBubbleBorder
        else -> VaultBorder
    }
    val bubbleShape = if (message.isOutgoing) {
        RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp)
    } else {
        RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
    }

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        Surface(
            color = containerColor,
            shape = bubbleShape,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongClick
                )
                .testTag("message_bubble_${message.messageId}")
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                if (message.isRecalled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            tint = VaultTextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (message.isOutgoing) "你撤回了一条消息（已擦除密文）" else "对方撤回了一条消息",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = VaultTextMuted
                        )
                    }
                } else {
                    when (message.messageType) {
                        MessageType.IMAGE -> {
                            DecryptedImagePreview(
                                message = message,
                                decryptAttachment = decryptAttachment
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = message.attachmentName ?: "加密图片",
                                style = MaterialTheme.typography.labelSmall,
                                color = VaultTextSecondary
                            )
                        }
                        MessageType.FILE -> {
                            EncryptedFileCard(
                                message = message,
                                onExport = onExportFile
                            )
                        }
                        else -> {
                            Text(
                                text = decryptedText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = VaultTextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(5.dp))

                // Footer: Disappearing countdown + Timestamp + Delivery/Read Receipt
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val exp = message.expiresAt
                    if (exp != null && !message.isRecalled) {
                        val remainSec = ((exp - nowTick) / 1000L).coerceAtLeast(0L)
                        val burnColor = if (remainSec <= 10L) CrimsonBurn else AmberAlert
                        Surface(
                            color = if (remainSec <= 10L) CrimsonBurnContainer else AmberAlertContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Timer,
                                    contentDescription = null,
                                    tint = burnColor,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = "${remainSec}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = burnColor
                                )
                            }
                        }
                    }

                    Text(
                        text = formatChatTimestamp(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = VaultTextMuted
                    )

                    if (message.isOutgoing && !message.isRecalled) {
                        val (icon, tint) = when (message.status) {
                            MessageStatus.READ -> Icons.Default.DoneAll to EmeraldGlow
                            MessageStatus.DELIVERED -> Icons.Default.DoneAll to VaultTextSecondary
                            MessageStatus.SENT -> Icons.Default.Check to VaultTextSecondary
                            MessageStatus.FAILED -> Icons.Default.ErrorOutline to CrimsonBurn
                            else -> Icons.Default.Schedule to VaultTextMuted
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = message.status,
                            tint = tint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DecryptedImagePreview(
    message: MessageEntity,
    decryptAttachment: suspend (MessageEntity) -> ByteArray?
) {
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, message.messageId) {
        val bytes = decryptAttachment(message)
        value = if (bytes != null) {
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        } else {
            null
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = message.attachmentName ?: "解密图片",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(VaultObsidian),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = EmeraldGlow, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("正在从沙盒解密图片…", style = MaterialTheme.typography.bodySmall, color = VaultTextSecondary)
            }
        }
    }
}

@Composable
private fun EncryptedFileCard(
    message: MessageEntity,
    onExport: () -> Unit
) {
    Surface(
        color = VaultObsidian.copy(alpha = 0.7f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, VaultBorder)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = CyberCyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.attachmentName ?: "加密文件",
                    style = MaterialTheme.typography.titleSmall,
                    color = VaultTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatFileSize(message.attachmentSize)} · AES-256-GCM",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldGlow
                )
            }
            IconButton(onClick = onExport) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = stringResource(R.string.cd_export_file),
                    tint = EmeraldGlow
                )
            }
        }
    }
}

@Composable
private fun TypingIndicatorBubble() {
    val transition = rememberInfiniteTransition(label = "typing")
    val a1 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "d1")
    val a2 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(450, delayMillis = 150), RepeatMode.Reverse), label = "d2")
    val a3 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(450, delayMillis = 300), RepeatMode.Reverse), label = "d3")

    Surface(
        color = VaultSlate,
        shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
        border = BorderStroke(1.dp, VaultBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(a1, a2, a3).forEach { alpha ->
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(EmeraldGlow.copy(alpha = alpha))
                )
            }
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Surface(
        color = VaultSlate,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = tint, fontWeight = FontWeight.Medium)
        }
    }
}

private fun formatTimerLabel(seconds: Long): String = when (seconds) {
    0L -> "已关闭"
    10L -> "10 秒"
    60L -> "1 分钟"
    3600L -> "1 小时"
    86400L -> "24 小时"
    else -> "${seconds} 秒"
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
