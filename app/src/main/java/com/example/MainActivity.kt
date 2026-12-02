package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.ThemeMode
import com.example.ui.components.CurrencyMandanaBackground
import com.example.ui.components.SecuritySettingsSheet
import com.example.ui.scanner.CardScannerScreen
import com.example.ui.screens.AuditLogScreen
import com.example.ui.screens.CardEditorScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.VaultPasscodeDialog
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.WelcomeGuideScreen
import com.example.ui.theme.VaultCardTheme
import com.example.viewmodel.VaultSubScreen
import com.example.viewmodel.VaultTab
import com.example.viewmodel.VaultViewModel

/**
 * Single-activity entry point for VaultCard.
 * - Enforces FLAG_SECURE on the Activity window to block screenshots, screen recording, and recents previews.
 * - Extends FragmentActivity to support AndroidX BiometricPrompt (Fingerprint, Face Lock, Device PIN).
 * - Automatically locks the vault and hides revealed card details on ON_PAUSE.
 */
class MainActivity : FragmentActivity() {

    private val viewModel: VaultViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Block screenshots, screen recordings, and Recent Apps thumbnail previews
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            VaultCardTheme(themeMode = uiState.themeMode) {
                VaultCardApp(
                    activity = this,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Immediately hide any revealed card details and lock when leaving foreground
        viewModel.onAppPaused()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultCardApp(
    activity: FragmentActivity,
    viewModel: VaultViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var hasAutoPromptedOnce by rememberSaveable { mutableStateOf(false) }
    var showSecuritySheet by remember { mutableStateOf(false) }

    val showFirstTimeWelcome = uiState.onboardingLoaded && !uiState.hasSeenOnboarding

    // Dismiss sheet automatically whenever vault locks
    LaunchedEffect(uiState.isLocked) {
        if (uiState.isLocked) {
            showSecuritySheet = false
        }
    }

    // Prompt biometric/PIN unlock once on launch after first-time welcome has been seen
    LaunchedEffect(uiState.isLocked, uiState.onboardingLoaded, uiState.hasSeenOnboarding) {
        if (uiState.onboardingLoaded && uiState.hasSeenOnboarding && uiState.isLocked && !hasAutoPromptedOnce) {
            hasAutoPromptedOnce = true
            viewModel.unlockVault(activity)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.dismissSnackbar()
        }
    }

    when {
        showFirstTimeWelcome -> {
            WelcomeGuideScreen(
                isFirstLaunch = true,
                onFinish = {
                    viewModel.completeFirstTimeOnboarding()
                }
            )
        }

        uiState.isLocked -> {
            LockScreen(
                onUnlockClick = { viewModel.unlockVault(activity) }
            )
        }

        uiState.showHowToUseGuide -> {
            WelcomeGuideScreen(
                isFirstLaunch = false,
                onFinish = { viewModel.closeHowToUseGuide() }
            )
        }

        uiState.subScreen == VaultSubScreen.SCANNER -> {
            CardScannerScreen(
                onClose = { viewModel.closeSubScreen() },
                onManualEntry = { viewModel.openManualEditor() },
                onScanComplete = { draft -> viewModel.onScanCompleted(draft) }
            )
        }

        uiState.subScreen == VaultSubScreen.EDITOR -> {
            CardEditorScreen(
                existingCard = uiState.editingCard,
                scannedDraft = uiState.scannedDraft,
                onBack = { viewModel.closeSubScreen() },
                onRescanClick = { viewModel.openScanner() },
                onSave = { card, isEdit -> viewModel.saveCard(card, isEdit) }
            )
        }

        else -> {
            CurrencyMandanaBackground {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.app_name),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Hardware Encrypted · Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { viewModel.cycleThemeMode() },
                                    modifier = Modifier.testTag("theme_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = when (uiState.themeMode) {
                                            ThemeMode.DARK -> Icons.Default.DarkMode
                                            ThemeMode.LIGHT -> Icons.Default.LightMode
                                            ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
                                        },
                                        contentDescription = stringResource(R.string.action_toggle_theme)
                                    )
                                }
                                IconButton(
                                    onClick = { showSecuritySheet = true },
                                    modifier = Modifier.testTag("lock_now_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = stringResource(R.string.sheet_security_title),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.82f)
                            )
                        )
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        ) {
                            NavigationBarItem(
                                selected = uiState.activeTab == VaultTab.VAULT,
                                onClick = { viewModel.selectTab(VaultTab.VAULT) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.activeTab == VaultTab.VAULT) {
                                            Icons.Filled.CreditCard
                                        } else {
                                            Icons.Outlined.CreditCard
                                        },
                                        contentDescription = stringResource(R.string.nav_vault)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_vault)) },
                                modifier = Modifier.testTag("nav_tab_vault")
                            )
                            NavigationBarItem(
                                selected = uiState.activeTab == VaultTab.AUDIT_LOG,
                                onClick = { viewModel.selectTab(VaultTab.AUDIT_LOG) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.activeTab == VaultTab.AUDIT_LOG) {
                                            Icons.Filled.History
                                        } else {
                                            Icons.Outlined.History
                                        },
                                        contentDescription = stringResource(R.string.nav_access_log)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_access_log)) },
                                modifier = Modifier.testTag("nav_tab_audit_log")
                            )
                        }
                    }
                ) { innerPadding ->
                    when (uiState.activeTab) {
                        VaultTab.VAULT -> {
                            VaultScreen(
                                cards = uiState.cards,
                                searchQuery = uiState.cardSearchQuery,
                                revealedCardId = uiState.revealedCardId,
                                revealCountdownSeconds = uiState.revealCountdownSeconds,
                                clipboardCountdownSeconds = uiState.clipboardCountdownSeconds,
                                clipboardFieldLabel = uiState.clipboardFieldLabel,
                                onSearchQueryChange = viewModel::updateCardSearchQuery,
                                onScanCardClick = viewModel::openScanner,
                                onAddManualClick = viewModel::openManualEditor,
                                onToggleReveal = { card -> viewModel.toggleRevealCard(activity, card) },
                                onCopyNumber = { card -> viewModel.copyCardNumber(activity, card) },
                                onCopyCvv = { card -> viewModel.copyCardCvv(activity, card) },
                                onEditCard = { card -> viewModel.requestEditCard(activity, card) },
                                onDeleteCard = { card -> viewModel.requestDeleteCard(activity, card) },
                                onClearClipboardNow = viewModel::clearClipboardNow,
                                modifier = Modifier.padding(innerPadding)
                            )
                        }

                        VaultTab.AUDIT_LOG -> {
                            AuditLogScreen(
                                logs = uiState.auditLogs,
                                searchQuery = uiState.auditSearchQuery,
                                selectedFilter = uiState.auditFilterAction,
                                onSearchQueryChange = viewModel::updateAuditSearchQuery,
                                onFilterChange = viewModel::updateAuditFilter,
                                modifier = Modifier.padding(innerPadding)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSecuritySheet && !uiState.isLocked) {
        SecuritySettingsSheet(
            selectedAuthPreference = uiState.authPreference,
            hasVaultPinConfigured = uiState.hasVaultPinConfigured,
            onSelectAuthPreference = viewModel::selectAuthPreference,
            onChangeVaultPinClick = viewModel::openSetOrChangeVaultPin,
            onHowToUseClick = viewModel::openHowToUseGuide,
            onLockNowClick = viewModel::lockVaultNow,
            onFeedbackMessage = viewModel::showMessage,
            onDismiss = { showSecuritySheet = false }
        )
    }

    // Fallback Vault Passcode modal (only shown if device has no biometrics/screen lock or Vault PIN is selected)
    uiState.pendingPinRequest?.let { request ->
        VaultPasscodeDialog(
            request = request,
            onSubmit = viewModel::submitFallbackPin,
            onDismiss = viewModel::cancelFallbackPin
        )
    }
}
