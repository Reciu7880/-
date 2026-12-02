package com.example

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.CipherLinkViewModel
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ConversationsScreen
import com.example.ui.screens.DiscoveryScreen
import com.example.ui.screens.NetworkSyncScreen
import com.example.ui.screens.PrivacyVaultScreen
import com.example.ui.screens.SafetyNumberScreen
import com.example.ui.screens.VaultLockOverlay
import com.example.ui.theme.CipherLinkTheme
import com.example.ui.theme.EmeraldCipher
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.VaultBorder
import com.example.ui.theme.VaultCharcoal
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultTextSecondary

enum class MainTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CHATS("chats", R.string.nav_chats, Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    DISCOVERY("discovery", R.string.nav_discovery, Icons.Filled.Radar, Icons.Outlined.Radar),
    NETWORK("network", R.string.nav_network, Icons.Filled.Hub, Icons.Outlined.Hub),
    PRIVACY("privacy", R.string.nav_privacy, Icons.Filled.Security, Icons.Outlined.Security)
}

class MainActivity : ComponentActivity() {

    private val viewModel: CipherLinkViewModel by viewModels {
        val app = application as CipherLinkApp
        CipherLinkViewModel.Factory(app.repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            CipherLinkTheme {
                val settings by viewModel.settings.collectAsStateWithLifecycle()

                // Live FLAG_SECURE anti-screenshot protection synced with Privacy Vault settings
                LaunchedEffect(settings.flagSecureEnabled) {
                    if (settings.flagSecureEnabled) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                CipherLinkRootScreen(viewModel = viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }
}

@Composable
private fun CipherLinkRootScreen(viewModel: CipherLinkViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val lanStatus by viewModel.lanStatus.collectAsStateWithLifecycle()
    val discoveredPeers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
    val vpsState by viewModel.vpsState.collectAsStateWithLifecycle()
    val linkedDevices by viewModel.linkedDevices.collectAsStateWithLifecycle()
    val pendingEvents by viewModel.pendingEvents.collectAsStateWithLifecycle()
    val diagnostics by viewModel.storageDiagnostics.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val activePeer by viewModel.activePeer.collectAsStateWithLifecycle()
    val activeConversation by viewModel.activeConversation.collectAsStateWithLifecycle()
    val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val isVaultLocked by viewModel.isVaultLocked.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.CHATS) }
    var showSafetyNumberScreen by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(VaultObsidian)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp
            val inCompactChatDetail = !isExpanded && activeConversationId != null

            if (showSafetyNumberScreen && activePeer != null) {
                SafetyNumberScreen(
                    peer = activePeer,
                    onBack = { showSafetyNumberScreen = false },
                    onToggleVerified = { peerId, verified -> viewModel.verifySafetyNumber(peerId, verified) },
                    onCopiedNotice = { viewModel.showMessage(it) }
                )
            } else if (inCompactChatDetail) {
                ChatScreen(
                    peer = activePeer,
                    conversation = activeConversation,
                    messages = activeMessages,
                    transportMode = settings.transportMode,
                    showBackButton = true,
                    decryptText = { viewModel.decryptMessageText(it) },
                    decryptAttachment = { viewModel.decryptAttachmentBytes(it) },
                    onBack = { viewModel.closeConversation() },
                    onSendText = { viewModel.sendTextMessage(it) },
                    onComposerTextChanged = { viewModel.onComposerTextChanged(it) },
                    onSendAttachment = { uri, isImg -> viewModel.sendEncryptedAttachment(uri, isImg) },
                    onExportAttachment = { msg, destUri -> viewModel.exportAttachment(msg, destUri) },
                    onRecallMessage = { viewModel.recallMessage(it) },
                    onSetDisappearingTimer = { viewModel.setDisappearingTimer(it) },
                    onOpenSafetyNumber = { showSafetyNumberScreen = true }
                )
            } else {
                Scaffold(
                    containerColor = VaultObsidian,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!isExpanded) {
                            NavigationBar(
                                containerColor = VaultCharcoal,
                                tonalElevation = 0.dp
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = EmeraldGlow,
                                            selectedTextColor = EmeraldGlow,
                                            indicatorColor = EmeraldContainer,
                                            unselectedIconColor = VaultTextSecondary,
                                            unselectedTextColor = VaultTextSecondary
                                        ),
                                        modifier = Modifier.testTag("nav_tab_${tab.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (isExpanded) {
                            NavigationRail(
                                containerColor = VaultCharcoal
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = EmeraldGlow,
                                            selectedTextColor = EmeraldGlow,
                                            indicatorColor = EmeraldContainer,
                                            unselectedIconColor = VaultTextSecondary,
                                            unselectedTextColor = VaultTextSecondary
                                        ),
                                        modifier = Modifier.testTag("rail_tab_${tab.route}")
                                    )
                                }
                            }
                            VerticalDivider(color = VaultBorder)
                        }

                        when (currentTab) {
                            MainTab.CHATS -> {
                                if (isExpanded) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        ConversationsScreen(
                                            conversations = conversations,
                                            settings = settings,
                                            lanStatus = lanStatus,
                                            vpsState = vpsState,
                                            selectedConversationId = activeConversationId,
                                            searchQuery = searchQuery,
                                            searchResults = searchResults,
                                            onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                                            onSelectConversation = { viewModel.openConversation(it) },
                                            onOpenDiscovery = { currentTab = MainTab.DISCOVERY },
                                            onLockNow = { viewModel.lockVaultNow() },
                                            modifier = Modifier.width(360.dp).fillMaxHeight()
                                        )
                                        VerticalDivider(color = VaultBorder)
                                        if (activeConversationId != null) {
                                            ChatScreen(
                                                peer = activePeer,
                                                conversation = activeConversation,
                                                messages = activeMessages,
                                                transportMode = settings.transportMode,
                                                showBackButton = false,
                                                decryptText = { viewModel.decryptMessageText(it) },
                                                decryptAttachment = { viewModel.decryptAttachmentBytes(it) },
                                                onBack = {},
                                                onSendText = { viewModel.sendTextMessage(it) },
                                                onComposerTextChanged = { viewModel.onComposerTextChanged(it) },
                                                onSendAttachment = { uri, isImg -> viewModel.sendEncryptedAttachment(uri, isImg) },
                                                onExportAttachment = { msg, destUri -> viewModel.exportAttachment(msg, destUri) },
                                                onRecallMessage = { viewModel.recallMessage(it) },
                                                onSetDisappearingTimer = { viewModel.setDisappearingTimer(it) },
                                                onOpenSafetyNumber = { showSafetyNumberScreen = true },
                                                modifier = Modifier.weight(1f).fillMaxHeight()
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("请选择左侧加密会话开始通信", color = VaultTextSecondary)
                                            }
                                        }
                                    }
                                } else {
                                    ConversationsScreen(
                                        conversations = conversations,
                                        settings = settings,
                                        lanStatus = lanStatus,
                                        vpsState = vpsState,
                                        selectedConversationId = activeConversationId,
                                        searchQuery = searchQuery,
                                        searchResults = searchResults,
                                        onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                                        onSelectConversation = { viewModel.openConversation(it) },
                                        onOpenDiscovery = { currentTab = MainTab.DISCOVERY },
                                        onLockNow = { viewModel.lockVaultNow() }
                                    )
                                }
                            }

                            MainTab.DISCOVERY -> DiscoveryScreen(
                                settings = settings,
                                lanStatus = lanStatus,
                                discoveredPeers = discoveredPeers,
                                onTriggerScan = { viewModel.triggerLanScan() },
                                onConnectDiscovered = { peer ->
                                    viewModel.connectDiscoveredPeer(peer) { currentTab = MainTab.CHATS }
                                },
                                onManualConnect = { host, port, alias ->
                                    viewModel.connectManually(host, port, alias) { currentTab = MainTab.CHATS }
                                },
                                onImportInviteCard = { json ->
                                    viewModel.importInviteCard(json) { currentTab = MainTab.CHATS }
                                },
                                buildMyInviteCard = { viewModel.getMyInviteCardJson() },
                                onCopiedNotice = { viewModel.showMessage(it) }
                            )

                            MainTab.NETWORK -> NetworkSyncScreen(
                                settings = settings,
                                lanStatus = lanStatus,
                                vpsState = vpsState,
                                linkedDevices = linkedDevices,
                                pendingEvents = pendingEvents,
                                onSaveTransportConfig = { mode, port, url, token ->
                                    viewModel.saveTransportConfig(mode, port, url, token)
                                },
                                onCopiedNotice = { viewModel.showMessage(it) }
                            )

                            MainTab.PRIVACY -> PrivacyVaultScreen(
                                settings = settings,
                                diagnostics = diagnostics,
                                onUpdateDisplayName = { viewModel.updateDisplayName(it) },
                                onToggleFlagSecure = { viewModel.setFlagSecure(it) },
                                onToggleReadReceipts = { viewModel.setReadReceipts(it) },
                                onToggleTypingIndicators = { viewModel.setTypingIndicators(it) },
                                onConfigurePin = { viewModel.configurePin(it) },
                                onDisablePin = { viewModel.disablePin() },
                                onLockNow = { viewModel.lockVaultNow() },
                                onRotateIdentityKey = { viewModel.rotateIdentityKey() },
                                onPurgeLocalMessages = { viewModel.purgeLocalMessages() }
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp)
        )

        // Top Z-Layer App Lock Overlay
        if (isVaultLocked) {
            VaultLockOverlay(
                onVerifyPin = { pin, cb -> viewModel.unlockWithPin(pin, cb) }
            )
        }
    }
}
