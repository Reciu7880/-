package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ConversationWithPeer
import com.example.data.local.MessageEntity
import com.example.data.local.TransportMode
import com.example.data.local.VaultSettings
import com.example.network.LanStatus
import com.example.network.VpsConnectionState
import com.example.ui.theme.AmberAlert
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConversationsScreen(
    conversations: List<ConversationWithPeer>,
    settings: VaultSettings,
    lanStatus: LanStatus,
    vpsState: VpsConnectionState,
    selectedConversationId: String?,
    searchQuery: String,
    searchResults: List<MessageEntity>,
    onSearchQueryChange: (String) -> Unit,
    onSelectConversation: (String) -> Unit,
    onOpenDiscovery: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize().background(VaultObsidian)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Atmospheric Vault Header Banner
            VaultHeaderBanner(
                settings = settings,
                lanStatus = lanStatus,
                vpsState = vpsState,
                searchExpanded = searchExpanded,
                onToggleSearch = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) onSearchQueryChange("")
                },
                onLockNow = onLockNow
            )

            AnimatedVisibility(visible = searchExpanded) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("检索 SQLite 本地加密消息记录…", color = VaultTextMuted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = EmeraldGlow) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldCipher,
                        unfocusedBorderColor = VaultBorder,
                        focusedContainerColor = VaultCharcoal,
                        unfocusedContainerColor = VaultCharcoal
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("conversation_search_input")
                )
            }

            if (searchQuery.isNotBlank()) {
                SearchResultsList(
                    results = searchResults,
                    conversations = conversations,
                    onSelectConversation = onSelectConversation
                )
            } else if (conversations.isEmpty()) {
                EmptyVaultState(onOpenDiscovery = onOpenDiscovery)
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(conversations, key = { it.conversation.conversationId }) { item ->
                        ConversationCard(
                            item = item,
                            isSelected = item.conversation.conversationId == selectedConversationId,
                            onClick = { onSelectConversation(item.conversation.conversationId) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onOpenDiscovery,
            containerColor = EmeraldCipher,
            contentColor = VaultObsidian,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("fab_new_peer")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.cd_manual_connect)
            )
        }
    }
}

@Composable
private fun VaultHeaderBanner(
    settings: VaultSettings,
    lanStatus: LanStatus,
    vpsState: VpsConnectionState,
    searchExpanded: Boolean,
    onToggleSearch: () -> Unit,
    onLockNow: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .background(VaultCharcoal)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_vault_emblem_1796220256026),
            contentDescription = stringResource(R.string.cd_vault_banner),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.32f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            VaultObsidian.copy(alpha = 0.25f),
                            VaultObsidian.copy(alpha = 0.96f)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = EmeraldContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EmeraldCipher.copy(alpha = 0.45f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = stringResource(R.string.cd_app_emblem),
                                tint = EmeraldGlow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "密信 CipherLink",
                            style = MaterialTheme.typography.titleLarge,
                            color = VaultTextPrimary
                        )
                        Text(
                            text = "ID ${settings.shortFingerprint.ifBlank { "INIT" }}",
                            style = MonoCodeStyle,
                            color = EmeraldGlow
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (settings.appLockEnabled) {
                        IconButton(
                            onClick = onLockNow,
                            modifier = Modifier.testTag("header_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(R.string.cd_lock_now),
                                tint = AmberAlert
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleSearch,
                        modifier = Modifier.testTag("header_search_button")
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(R.string.cd_search),
                            tint = VaultTextPrimary
                        )
                    }
                }
            }

            // Live Transport Telemetry Pill
            val (badgeText, badgeColor) = when (settings.transportMode) {
                TransportMode.LAN_P2P -> {
                    val state = if (lanStatus.isServerRunning) "LAN 监听中 · ${lanStatus.localIp}:${lanStatus.listeningPort}" else "LAN 初始化中…"
                    state to EmeraldGlow
                }
                TransportMode.VPS_WSS -> when (vpsState) {
                    is VpsConnectionState.Connected -> "VPS 中转已连接 (WSS)" to CyberCyan
                    is VpsConnectionState.Connecting -> "VPS 中转连接中…" to AmberAlert
                    is VpsConnectionState.Error -> "VPS 重连中 · 本地队列缓存" to AmberAlert
                    VpsConnectionState.Disconnected -> "VPS 未配置 · 请前往网络页" to VaultTextSecondary
                }
            }
            Surface(
                color = VaultSlate.copy(alpha = 0.85f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = VaultTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(
    item: ConversationWithPeer,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val peer = item.peer
    val conv = item.conversation
    val borderColor = when {
        peer.keyChangedAlert -> AmberAlert.copy(alpha = 0.7f)
        isSelected -> EmeraldCipher
        else -> VaultBorder.copy(alpha = 0.7f)
    }

    Surface(
        color = if (isSelected) VaultSlate else VaultCharcoal,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("conversation_card_${peer.peerId}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar with live status dot
            Box(modifier = Modifier.size(48.dp)) {
                Surface(
                    color = if (peer.isSelfChannel) EmeraldContainer else VaultSlate,
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (peer.isVerified) EmeraldCipher.copy(alpha = 0.6f) else VaultBorder
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = peer.displayName.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (peer.isSelfChannel) EmeraldGlow else VaultTextPrimary
                        )
                    }
                }
                if (peer.isOnline) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(VaultCharcoal)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(EmeraldGlow)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (conv.isPinned) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = EmeraldGlow,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = peer.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        when {
                            peer.keyChangedAlert -> Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = stringResource(R.string.cd_key_warning_badge),
                                tint = AmberAlert,
                                modifier = Modifier.size(16.dp)
                            )
                            peer.isVerified -> Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = stringResource(R.string.cd_verified_badge),
                                tint = EmeraldGlow,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Text(
                        text = formatChatTimestamp(conv.lastMessageTimestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = VaultTextMuted
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (conv.isTyping) "正在输入加密消息…" else conv.lastMessagePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (conv.isTyping) EmeraldGlow else VaultTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (conv.disappearingSeconds > 0L) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = stringResource(R.string.cd_disappearing_timer),
                                tint = AmberAlert,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (conv.unreadCount > 0) {
                            Surface(
                                color = EmeraldCipher,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = conv.unreadCount.coerceAtMost(99).toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VaultObsidian,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultsList(
    results: List<MessageEntity>,
    conversations: List<ConversationWithPeer>,
    onSelectConversation: (String) -> Unit
) {
    val peerNameMap = remember(conversations) {
        conversations.associate { it.conversation.conversationId to it.peer.displayName }
    }
    if (results.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("SQLite 索引中未找到匹配消息", color = VaultTextSecondary)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(results, key = { it.messageId }) { msg ->
            Surface(
                color = VaultCharcoal,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectConversation(msg.conversationId) }
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = peerNameMap[msg.conversationId] ?: msg.conversationId,
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldGlow
                        )
                        Text(
                            text = formatChatTimestamp(msg.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = VaultTextMuted
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = msg.previewText,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyVaultState(onOpenDiscovery: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Radar,
            contentDescription = null,
            tint = EmeraldGlow,
            modifier = Modifier.size(56.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text("暂无加密会话", style = MaterialTheme.typography.titleLarge, color = VaultTextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            "点击右下角按钮扫描局域网在线节点或手动直连。",
            style = MaterialTheme.typography.bodyMedium,
            color = VaultTextSecondary
        )
        Spacer(Modifier.height(16.dp))
        Surface(
            color = EmeraldContainer,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, EmeraldCipher),
            modifier = Modifier.clickable(onClick = onOpenDiscovery)
        ) {
            Text(
                text = "前往局域网发现",
                style = MaterialTheme.typography.labelLarge,
                color = EmeraldGlow,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }
}

fun formatChatTimestamp(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    return fmt.format(Date(timestamp))
}
