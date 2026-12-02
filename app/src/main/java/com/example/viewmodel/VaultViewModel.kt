package com.example.viewmodel

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.VaultDatabase
import com.example.data.repository.ThemePreferencesRepository
import com.example.data.repository.VaultRepository
import com.example.domain.AuditActionType
import com.example.domain.AuditLogEntry
import com.example.domain.AuthPreference
import com.example.domain.PaymentCard
import com.example.domain.ScannedCardDraft
import com.example.domain.ThemeMode
import com.example.security.BiometricAuthManager
import com.example.security.KeystoreCryptoManager
import com.example.security.SecureClipboardManager
import com.example.security.VaultPasscodeManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VaultTab { VAULT, AUDIT_LOG }

enum class VaultSubScreen { NONE, SCANNER, EDITOR }

data class PendingFallbackPinRequest(
    val title: String,
    val subtitle: String,
    val isFirstTimeSetup: Boolean,
    val errorMessage: String? = null,
    val onVerified: (authMethod: String) -> Unit
)

data class VaultUiState(
    val isLocked: Boolean = true,
    val isAuthPromptActive: Boolean = false,
    val activeTab: VaultTab = VaultTab.VAULT,
    val subScreen: VaultSubScreen = VaultSubScreen.NONE,
    val cards: List<PaymentCard> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val revealedCardId: Long? = null,
    val revealCountdownSeconds: Int? = null,
    val cardSearchQuery: String = "",
    val auditSearchQuery: String = "",
    val auditFilterAction: AuditActionType? = null,
    val editingCard: PaymentCard? = null,
    val scannedDraft: ScannedCardDraft? = null,
    val lastAuthMethod: String = "Biometric",
    val clipboardCountdownSeconds: Int? = null,
    val clipboardFieldLabel: String? = null,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val authPreference: AuthPreference = AuthPreference.BIOMETRIC_OR_PIN,
    val hasVaultPinConfigured: Boolean = false,
    val onboardingLoaded: Boolean = false,
    val hasSeenOnboarding: Boolean = true,
    val showHowToUseGuide: Boolean = false,
    val snackbarMessage: String? = null,
    val pendingPinRequest: PendingFallbackPinRequest? = null
)

class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val cryptoManager = KeystoreCryptoManager()
    private val database = VaultDatabase.getInstance(application)
    private val repository = VaultRepository(
        cardDao = database.cardDao(),
        auditLogDao = database.auditLogDao(),
        cryptoManager = cryptoManager
    )
    private val themeRepository = ThemePreferencesRepository(application)
    private val biometricAuthManager = BiometricAuthManager(application)
    private val passcodeManager = VaultPasscodeManager(application, cryptoManager)
    private val clipboardManager = SecureClipboardManager(application, viewModelScope)

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private var revealTimerJob: Job? = null

    init {
        _uiState.update { it.copy(hasVaultPinConfigured = passcodeManager.hasPasscodeConfigured()) }
        viewModelScope.launch {
            themeRepository.hasSeenOnboarding.collect { seen ->
                _uiState.update { state ->
                    state.copy(
                        onboardingLoaded = true,
                        hasSeenOnboarding = seen
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(
                repository.cards,
                repository.auditLogs,
                themeRepository.themeMode,
                themeRepository.authPreference,
                combine(
                    clipboardManager.remainingSeconds,
                    clipboardManager.copiedFieldLabel
                ) { sec, label -> sec to label }
            ) { cards, logs, theme, authPref, clipPair ->
                FiveTuple(cards, logs, theme, authPref, clipPair)
            }.collect { (cards, logs, theme, authPref, clipPair) ->
                _uiState.update { state ->
                    state.copy(
                        cards = cards,
                        auditLogs = logs,
                        themeMode = theme,
                        authPreference = authPref,
                        clipboardCountdownSeconds = clipPair.first,
                        clipboardFieldLabel = clipPair.second
                    )
                }
            }
        }
    }

    /**
     * Automatically hides all revealed card details and locks the vault on ON_PAUSE.
     * Preserves an active BiometricPrompt / Device Credential system dialog transition cleanly.
     */
    fun onAppPaused() {
        hideRevealedDetails()
        val currentlyAuthenticating = _uiState.value.isAuthPromptActive
        if (!currentlyAuthenticating) {
            _uiState.update {
                it.copy(
                    isLocked = true,
                    subScreen = VaultSubScreen.NONE,
                    pendingPinRequest = null
                )
            }
        }
    }

    fun lockVaultNow() {
        hideRevealedDetails()
        clipboardManager.clearClipboardNow()
        _uiState.update {
            it.copy(
                isLocked = true,
                subScreen = VaultSubScreen.NONE,
                pendingPinRequest = null
            )
        }
    }

    fun unlockVault(activity: FragmentActivity) {
        authenticateAction(
            activity = activity,
            title = "Unlock VaultCard",
            subtitle = "Authenticate to access your encrypted card vault"
        ) { authMethod ->
            _uiState.update {
                it.copy(
                    isLocked = false,
                    lastAuthMethod = authMethod
                )
            }
        }
    }

    fun toggleRevealCard(activity: FragmentActivity, card: PaymentCard) {
        if (_uiState.value.revealedCardId == card.id) {
            hideRevealedDetails()
            return
        }
        authenticateAction(
            activity = activity,
            title = "Reveal Card Details",
            subtitle = "Verify identity to reveal ${card.auditLabel}"
        ) { authMethod ->
            revealCardWithAutoHide(card.id)
            _uiState.update { it.copy(lastAuthMethod = authMethod) }
            viewModelScope.launch {
                repository.recordAuditEvent(
                    cardLabel = card.auditLabel,
                    actionType = AuditActionType.DETAILS_VIEWED,
                    authMethod = authMethod
                )
            }
        }
    }

    fun copyCardNumber(activity: FragmentActivity, card: PaymentCard) {
        authenticateAction(
            activity = activity,
            title = "Copy Card Number",
            subtitle = "Verify identity to copy number for ${card.displayTitle}"
        ) { authMethod ->
            clipboardManager.copySensitive(
                label = "Card Number",
                value = card.digits,
                autoClearSeconds = SecureClipboardManager.DEFAULT_CLEAR_SECONDS
            )
            _uiState.update {
                it.copy(
                    lastAuthMethod = authMethod,
                    snackbarMessage = "Card number copied · Auto-clears in 30s"
                )
            }
            viewModelScope.launch {
                repository.recordAuditEvent(
                    cardLabel = card.auditLabel,
                    actionType = AuditActionType.NUMBER_COPIED,
                    authMethod = authMethod
                )
            }
        }
    }

    fun copyCardCvv(activity: FragmentActivity, card: PaymentCard) {
        authenticateAction(
            activity = activity,
            title = "Copy Security Code (CVV)",
            subtitle = "Verify identity to copy CVV for ${card.displayTitle}"
        ) { authMethod ->
            clipboardManager.copySensitive(
                label = "CVV",
                value = card.cvv,
                autoClearSeconds = SecureClipboardManager.DEFAULT_CLEAR_SECONDS
            )
            _uiState.update {
                it.copy(
                    lastAuthMethod = authMethod,
                    snackbarMessage = "CVV copied · Auto-clears in 30s"
                )
            }
            viewModelScope.launch {
                repository.recordAuditEvent(
                    cardLabel = card.auditLabel,
                    actionType = AuditActionType.CVV_COPIED,
                    authMethod = authMethod
                )
            }
        }
    }

    fun requestEditCard(activity: FragmentActivity, card: PaymentCard) {
        authenticateAction(
            activity = activity,
            title = "Edit Card Details",
            subtitle = "Verify identity to edit ${card.auditLabel}"
        ) { authMethod ->
            hideRevealedDetails()
            _uiState.update {
                it.copy(
                    lastAuthMethod = authMethod,
                    editingCard = card,
                    scannedDraft = null,
                    subScreen = VaultSubScreen.EDITOR
                )
            }
        }
    }

    fun requestDeleteCard(activity: FragmentActivity, card: PaymentCard) {
        authenticateAction(
            activity = activity,
            title = "Delete Card",
            subtitle = "Verify identity to permanently remove ${card.auditLabel}"
        ) { authMethod ->
            hideRevealedDetails()
            viewModelScope.launch {
                repository.deleteCard(card, authMethod)
                _uiState.update {
                    it.copy(snackbarMessage = "${card.displayTitle} removed from vault")
                }
            }
        }
    }

    fun openScanner() {
        hideRevealedDetails()
        _uiState.update {
            it.copy(
                editingCard = null,
                scannedDraft = null,
                subScreen = VaultSubScreen.SCANNER
            )
        }
    }

    fun openManualEditor() {
        hideRevealedDetails()
        _uiState.update {
            it.copy(
                editingCard = null,
                scannedDraft = null,
                subScreen = VaultSubScreen.EDITOR
            )
        }
    }

    fun onScanCompleted(draft: ScannedCardDraft) {
        _uiState.update {
            it.copy(
                editingCard = null,
                scannedDraft = draft,
                subScreen = VaultSubScreen.EDITOR
            )
        }
    }

    fun closeSubScreen() {
        _uiState.update {
            it.copy(
                editingCard = null,
                scannedDraft = null,
                subScreen = VaultSubScreen.NONE
            )
        }
    }

    fun saveCard(card: PaymentCard, isEdit: Boolean) {
        val authMethod = _uiState.value.lastAuthMethod
        viewModelScope.launch {
            repository.saveCard(card = card, isEdit = isEdit, authMethod = authMethod)
            _uiState.update {
                it.copy(
                    editingCard = null,
                    scannedDraft = null,
                    subScreen = VaultSubScreen.NONE,
                    snackbarMessage = if (isEdit) {
                        "${card.displayTitle} updated & encrypted"
                    } else {
                        "${card.displayTitle} encrypted & saved"
                    }
                )
            }
        }
    }

    fun clearClipboardNow() {
        clipboardManager.clearClipboardNow()
        _uiState.update { it.copy(snackbarMessage = "Clipboard cleared") }
    }

    fun selectTab(tab: VaultTab) {
        hideRevealedDetails()
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun updateCardSearchQuery(query: String) {
        _uiState.update { it.copy(cardSearchQuery = query) }
    }

    fun updateAuditSearchQuery(query: String) {
        _uiState.update { it.copy(auditSearchQuery = query) }
    }

    fun updateAuditFilter(actionType: AuditActionType?) {
        _uiState.update { it.copy(auditFilterAction = actionType) }
    }

    fun cycleThemeMode() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        viewModelScope.launch {
            themeRepository.setThemeMode(next)
            _uiState.update { it.copy(snackbarMessage = "Theme: ${next.label}") }
        }
    }

    fun selectAuthPreference(preference: AuthPreference) {
        if (preference == AuthPreference.VAULT_PIN && !passcodeManager.hasPasscodeConfigured()) {
            _uiState.update {
                it.copy(
                    pendingPinRequest = PendingFallbackPinRequest(
                        title = "Set Vault 6-Digit PIN",
                        subtitle = "Create a hardware-encrypted 6-digit PIN to unlock VaultCard.",
                        isFirstTimeSetup = true,
                        onVerified = {
                            viewModelScope.launch {
                                themeRepository.setAuthPreference(AuthPreference.VAULT_PIN)
                                _uiState.update { state ->
                                    state.copy(
                                        hasVaultPinConfigured = true,
                                        snackbarMessage = "Unlock method: ${AuthPreference.VAULT_PIN.title}"
                                    )
                                }
                            }
                        }
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            themeRepository.setAuthPreference(preference)
            _uiState.update {
                it.copy(snackbarMessage = "Unlock method: ${preference.title}")
            }
        }
    }

    fun openSetOrChangeVaultPin() {
        _uiState.update {
            it.copy(
                pendingPinRequest = PendingFallbackPinRequest(
                    title = if (passcodeManager.hasPasscodeConfigured()) {
                        "Change Vault 6-Digit PIN"
                    } else {
                        "Set Vault 6-Digit PIN"
                    },
                    subtitle = "Choose a new 6-digit hardware-encrypted Vault PIN.",
                    isFirstTimeSetup = true,
                    onVerified = {
                        _uiState.update { state ->
                            state.copy(
                                hasVaultPinConfigured = true,
                                snackbarMessage = "Vault 6-digit PIN updated"
                            )
                        }
                    }
                )
            )
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun completeFirstTimeOnboarding() {
        viewModelScope.launch {
            themeRepository.markOnboardingSeen()
            _uiState.update { it.copy(hasSeenOnboarding = true) }
        }
    }

    fun openHowToUseGuide() {
        _uiState.update { it.copy(showHowToUseGuide = true) }
    }

    fun closeHowToUseGuide() {
        _uiState.update { it.copy(showHowToUseGuide = false) }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun submitFallbackPin(pin: String) {
        val request = _uiState.value.pendingPinRequest ?: return
        if (pin.length != 6 || !pin.all { it.isDigit() }) {
            _uiState.update {
                it.copy(pendingPinRequest = request.copy(errorMessage = "Enter all 6 digits"))
            }
            return
        }

        if (request.isFirstTimeSetup) {
            passcodeManager.setPasscode(pin)
            _uiState.update {
                it.copy(
                    pendingPinRequest = null,
                    isAuthPromptActive = false,
                    hasVaultPinConfigured = true
                )
            }
            request.onVerified("Vault PIN")
        } else {
            if (passcodeManager.verifyPasscode(pin)) {
                _uiState.update { it.copy(pendingPinRequest = null, isAuthPromptActive = false) }
                request.onVerified("Vault PIN")
            } else {
                _uiState.update {
                    it.copy(pendingPinRequest = request.copy(errorMessage = "Incorrect passcode. Try again."))
                }
            }
        }
    }

    fun cancelFallbackPin() {
        _uiState.update { it.copy(pendingPinRequest = null, isAuthPromptActive = false) }
    }

    private fun authenticateAction(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onAuthenticated: (authMethod: String) -> Unit
    ) {
        val selectedPreference = _uiState.value.authPreference
        biometricAuthManager.authenticate(
            activity = activity,
            title = title,
            subtitle = subtitle,
            preference = selectedPreference,
            onPromptLaunched = {
                _uiState.update { it.copy(isAuthPromptActive = true) }
            },
            onSuccess = { authMethod ->
                _uiState.update { it.copy(isAuthPromptActive = false) }
                onAuthenticated(authMethod)
            },
            onCancelledOrError = { errorMsg ->
                _uiState.update {
                    it.copy(
                        isAuthPromptActive = false,
                        snackbarMessage = errorMsg
                    )
                }
            },
            onFallbackPinRequired = {
                _uiState.update {
                    it.copy(
                        isAuthPromptActive = false,
                        pendingPinRequest = PendingFallbackPinRequest(
                            title = title,
                            subtitle = subtitle,
                            isFirstTimeSetup = !passcodeManager.hasPasscodeConfigured(),
                            onVerified = onAuthenticated
                        )
                    )
                }
            }
        )
    }

    private fun revealCardWithAutoHide(cardId: Long) {
        revealTimerJob?.cancel()
        revealTimerJob = viewModelScope.launch {
            _uiState.update { it.copy(revealedCardId = cardId) }
            for (sec in REVEAL_AUTO_HIDE_SECONDS downTo 1) {
                _uiState.update { it.copy(revealCountdownSeconds = sec) }
                delay(1_000L)
            }
            hideRevealedDetails()
        }
    }

    private fun hideRevealedDetails() {
        revealTimerJob?.cancel()
        revealTimerJob = null
        _uiState.update {
            it.copy(revealedCardId = null, revealCountdownSeconds = null)
        }
    }

    private data class FiveTuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    companion object {
        private const val REVEAL_AUTO_HIDE_SECONDS = 45
    }
}
