package com.jagapathi.slidekick.ui.auth

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jagapathi.slidekick.R
import com.jagapathi.slidekick.data.ProfileSessionManager
import com.jagapathi.slidekick.data.WrongResetAccountException
import com.jagapathi.slidekick.model.AuthMethod
import com.jagapathi.slidekick.model.CustomHeader
import com.jagapathi.slidekick.network.CustomHeaderError
import com.jagapathi.slidekick.network.NoLocalNetworkException
import com.jagapathi.slidekick.network.PairingServerFactory
import com.jagapathi.slidekick.network.PairingSession
import com.jagapathi.slidekick.network.PairingSessionInfo
import com.jagapathi.slidekick.network.PairingSubmission
import com.jagapathi.slidekick.network.isPotentialLocalNetworkBlock
import com.jagapathi.slidekick.network.isValidHeaderValue
import com.jagapathi.slidekick.network.normalizeServerUrl
import com.jagapathi.slidekick.network.sanitizeCustomHeaders
import com.jagapathi.slidekick.network.toUserMessage
import com.jagapathi.slidekick.network.validateCustomHeader
import com.jagapathi.slidekick.ui.components.UiText
import com.jagapathi.slidekick.ui.navigation.Auth
import com.jagapathi.slidekick.util.MonotonicClock
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface PairingUiState {
    data object Idle : PairingUiState
    data object Starting : PairingUiState
    data class Active(val info: PairingSessionInfo) : PairingUiState
    data class Error(val message: UiText) : PairingUiState
}

@HiltViewModel(assistedFactory = AuthViewModel.Factory::class)
class AuthViewModel @AssistedInject constructor(
    @Assisted route: Auth,
    private val sessionManager: ProfileSessionManager,
    private val pairingServerFactory: PairingServerFactory,
    private val clock: MonotonicClock
) : ViewModel() {

    /** Convenience constructor for unit tests that supply only a subset of collaborators. */
    internal constructor(
        route: Auth,
        sessionManager: ProfileSessionManager,
        pairingServerFactory: PairingServerFactory = object : PairingServerFactory {
            override fun start(
                prefillServerUrl: String,
                defaultAuthMethod: AuthMethod,
                onSubmitted: (PairingSubmission) -> Unit,
                onLockedOut: () -> Unit
            ): PairingSession = throw NoLocalNetworkException()
        }
    ) : this(
        route = route,
        sessionManager = sessionManager,
        pairingServerFactory = pairingServerFactory,
        clock = MonotonicClock { System.nanoTime() / 1_000_000L }
    )

    @AssistedFactory
    interface Factory {
        fun create(route: Auth): AuthViewModel
    }

    val isAddingProfile: Boolean = sessionManager.profiles.value.isNotEmpty()
    val resetPinProfileId: String? = route.resetPinProfileId
    val resetPinForName: String? = route.resetPinForName
    val isReauthenticating: Boolean = route.isReauthenticating
    val reauthForName: String? = route.reauthForName

    private val _authMethod = MutableStateFlow(route.prefillAuthMethod)
    val authMethod: StateFlow<AuthMethod> = _authMethod.asStateFlow()

    private val _serverUrl = MutableStateFlow(route.prefillServerUrl.orEmpty())
    val serverUrl: StateFlow<String> = _serverUrl.asStateFlow()

    private val _email = MutableStateFlow(route.prefillEmail.orEmpty())
    val email: StateFlow<String> = _email.asStateFlow()

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    // Only pre-populate saved custom headers when re-authenticating an already-unlocked profile;
    // never expose stored header values during a locked "Forgot PIN?" flow, and scope preloaded
    // headers strictly to the original server origin so changing servers cannot leak proxy secrets.
    private val initialCustomHeaders: List<CustomHeader> =
        if (route.isReauthenticating && route.resetPinProfileId == null && route.reauthProfileId != null) {
            sessionManager.profiles.value
                .find { it.id == route.reauthProfileId }
                ?.credentials
                ?.customHeaders
                .orEmpty()
        } else {
            emptyList()
        }
    private val preloadedHeadersOrigin: String? =
        if (initialCustomHeaders.isNotEmpty()) originKeyOf(route.prefillServerUrl) else null
    private var customHeadersEditedByUser: Boolean = false

    private val _customHeaders = MutableStateFlow(initialCustomHeaders)
    val customHeaders: StateFlow<List<CustomHeader>> = _customHeaders.asStateFlow()

    private val _errorMessage = MutableStateFlow<UiText?>(null)
    val errorMessage: StateFlow<UiText?> = _errorMessage.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** The saved profile's ID once sign-in succeeds. */
    private val _loginSuccessProfileId = MutableStateFlow<String?>(null)
    val loginSuccessProfileId: StateFlow<String?> = _loginSuccessProfileId.asStateFlow()

    private val _pairingState = MutableStateFlow<PairingUiState>(PairingUiState.Idle)
    val pairingState: StateFlow<PairingUiState> = _pairingState.asStateFlow()

    /**
     * Incremented when a login attempt fails with a connection/socket error that on Android 17+
     * could be caused by missing `ACCESS_LOCAL_NETWORK` (e.g. split-horizon DNS resolving to LAN).
     */
    private val _localNetworkRetryTick = MutableStateFlow(0)
    val localNetworkRetryTick: StateFlow<Int> = _localNetworkRetryTick.asStateFlow()

    private var pairingStartJob: Job? = null
    private var activePairingSession: PairingSession? = null
    private var activePairingSessionId: Long = 0L

    fun remainingPairingMillis(info: PairingSessionInfo): Long =
        (info.expiresAtElapsedMillis - clock.elapsedRealtimeMillis()).coerceAtLeast(0L)

    fun resetLoginSuccessEvent() {
        _loginSuccessProfileId.value = null
    }

    fun onLocalNetworkPermissionDenied(forPairing: Boolean) {
        _errorMessage.value = UiText(
            if (forPairing) {
                R.string.auth_local_network_denied_pairing
            } else {
                R.string.auth_local_network_denied_login
            }
        )
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun onAuthMethodChange(method: AuthMethod) {
        if (_authMethod.value == method) return
        _authMethod.value = method
        _errorMessage.value = null
    }

    fun onServerUrlChange(url: String) {
        _serverUrl.value = url
        syncPreloadedHeadersForUrl(url)
        _errorMessage.value = null
    }

    fun onEmailChange(email: String) {
        _email.value = email
        _errorMessage.value = null
    }

    fun onPasswordChange(password: String) {
        _password.value = password
        _errorMessage.value = null
    }

    fun onApiKeyChange(apiKey: String) {
        _apiKey.value = apiKey
        _errorMessage.value = null
    }

    fun addCustomHeader(name: String, value: String): CustomHeaderError? {
        val current = _customHeaders.value
        val error = validateCustomHeader(name, value, current.map { it.name })
        if (error != null) return error
        customHeadersEditedByUser = true
        _customHeaders.value = current + CustomHeader(name = name.trim(), value = value.trim())
        _errorMessage.value = null
        return null
    }

    fun removeCustomHeader(name: String) {
        val updated = _customHeaders.value.filterNot { it.name.equals(name, ignoreCase = true) }
        if (updated.size != _customHeaders.value.size) {
            customHeadersEditedByUser = true
            _customHeaders.value = updated
        }
        _errorMessage.value = null
    }

    fun startPhonePairing() {
        cancelActivePairingSession()
        val sessionId = ++activePairingSessionId
        _pairingState.value = PairingUiState.Starting
        val prefillUrl = _serverUrl.value.trim()
        val defaultMethod = _authMethod.value
        pairingStartJob = viewModelScope.launch {
            var started: PairingSession? = null
            try {
                val session = withContext(Dispatchers.IO) {
                    pairingServerFactory.start(
                        prefillServerUrl = prefillUrl,
                        defaultAuthMethod = defaultMethod,
                        onSubmitted = { submission ->
                            viewModelScope.launch {
                                applyPairingSubmission(sessionId, submission)
                            }
                        },
                        onLockedOut = {
                            viewModelScope.launch {
                                onPairingLockedOut(sessionId)
                            }
                        }
                    ).also { started = it }
                }
                if (activePairingSessionId != sessionId) {
                    withContext(NonCancellable + Dispatchers.IO) { session.close() }
                    return@launch
                }
                activePairingSession = session
                started = null
                _pairingState.value = PairingUiState.Active(session.info)
            } catch (e: CancellationException) {
                started?.let { leaked ->
                    withContext(NonCancellable + Dispatchers.IO) { leaked.close() }
                }
                throw e
            } catch (_: NoLocalNetworkException) {
                if (activePairingSessionId == sessionId) {
                    _pairingState.value = PairingUiState.Error(UiText(R.string.pairing_error_no_lan))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't start local pairing server", e)
                if (activePairingSessionId == sessionId) {
                    _pairingState.value = PairingUiState.Error(UiText(R.string.pairing_error_start))
                }
            }
        }
    }

    fun stopPhonePairing() {
        activePairingSessionId++
        cancelActivePairingSession()
        _pairingState.value = PairingUiState.Idle
    }

    fun onPairingExpired() {
        activePairingSessionId++
        cancelActivePairingSession()
        _pairingState.value = PairingUiState.Error(UiText(R.string.pairing_expired))
    }

    private fun onPairingLockedOut(sessionId: Long) {
        if (activePairingSessionId != sessionId) return
        activePairingSessionId++
        cancelActivePairingSession()
        _pairingState.value = PairingUiState.Error(UiText(R.string.pairing_locked_out))
    }

    private fun cancelActivePairingSession() {
        pairingStartJob?.cancel()
        pairingStartJob = null
        activePairingSession?.close()
        activePairingSession = null
    }

    private fun applyPairingSubmission(sessionId: Long, submission: PairingSubmission) {
        if (activePairingSessionId != sessionId || _isLoading.value) return
        stopPhonePairing()
        _serverUrl.value = submission.serverUrl
        _authMethod.value = submission.authMethod
        if (submission.authMethod == AuthMethod.ApiKey) {
            _apiKey.value = submission.apiKey
            _password.value = ""
        } else {
            _email.value = submission.email
            _password.value = submission.password
            _apiKey.value = ""
        }
        val samePreloadedOrigin = preloadedHeadersOrigin != null &&
            originKeyOf(submission.serverUrl) == preloadedHeadersOrigin
        if (submission.customHeaders.isNotEmpty()) {
            customHeadersEditedByUser = true
            _customHeaders.value = sanitizeCustomHeaders(submission.customHeaders)
        } else if (isReauthenticating && samePreloadedOrigin) {
            // Preserve preloaded (or user-edited) headers when pairing back to the same origin.
            if (!customHeadersEditedByUser) {
                _customHeaders.value = initialCustomHeaders
            }
        } else {
            customHeadersEditedByUser = false
            _customHeaders.value = emptyList()
        }
        _errorMessage.value = null
        login()
    }

    private fun syncPreloadedHeadersForUrl(url: String) {
        if (customHeadersEditedByUser || preloadedHeadersOrigin == null) return
        _customHeaders.value = if (originKeyOf(url) == preloadedHeadersOrigin) {
            initialCustomHeaders
        } else {
            emptyList()
        }
    }

    private fun originKeyOf(rawUrl: String?): String? {
        val parsed = rawUrl?.trim()?.toHttpUrlOrNull() ?: return null
        return "${parsed.scheme}://${parsed.host.lowercase()}:${parsed.port}"
    }

    fun login(hasRetriedLocalNetwork: Boolean = false) {
        viewModelScope.launch {
            val serverUrl = normalizeServerUrl(_serverUrl.value)
                ?: return@launch showError(UiText(R.string.auth_error_invalid_server_url))
            val method = _authMethod.value
            val headers = if (!customHeadersEditedByUser &&
                preloadedHeadersOrigin != null &&
                originKeyOf(serverUrl) != preloadedHeadersOrigin
            ) {
                emptyList()
            } else {
                sanitizeCustomHeaders(_customHeaders.value)
            }

            val email: String
            val password: String
            val apiKey: String
            when (method) {
                AuthMethod.SessionToken -> {
                    email = _email.value.trim()
                    if (email.isEmpty() || '@' !in email) {
                        return@launch showError(UiText(R.string.auth_error_invalid_email))
                    }
                    password = _password.value
                    if (password.isEmpty()) {
                        return@launch showError(UiText(R.string.auth_error_empty_password))
                    }
                    apiKey = ""
                }
                AuthMethod.ApiKey -> {
                    apiKey = _apiKey.value.trim()
                    if (apiKey.isEmpty()) {
                        return@launch showError(UiText(R.string.auth_error_empty_api_key))
                    }
                    if (!isValidHeaderValue(apiKey)) {
                        return@launch showError(UiText(R.string.auth_error_invalid_api_key_format))
                    }
                    email = ""
                    password = ""
                }
            }

            if (!_isLoading.compareAndSet(expect = false, update = true)) return@launch
            stopPhonePairing()
            _errorMessage.value = null
            var savedProfileId: String? = null
            var errorText: UiText? = null
            var shouldPromptLocalNetwork = false
            try {
                val saved = when (method) {
                    AuthMethod.SessionToken -> sessionManager.signIn(
                        serverUrl = serverUrl,
                        email = email,
                        password = password,
                        customHeaders = headers,
                        resetPinProfileId = resetPinProfileId
                    )
                    AuthMethod.ApiKey -> sessionManager.signInWithApiKey(
                        serverUrl = serverUrl,
                        apiKey = apiKey,
                        customHeaders = headers,
                        resetPinProfileId = resetPinProfileId
                    )
                }
                _password.value = ""
                _apiKey.value = ""
                savedProfileId = saved.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: WrongResetAccountException) {
                errorText = UiText(R.string.auth_error_wrong_reset_account, e.expectedName)
            } catch (e: Exception) {
                Log.w(TAG, "Login failed", e)
                errorText = loginErrorMessage(e, method)
                if (!hasRetriedLocalNetwork && e.isPotentialLocalNetworkBlock()) {
                    shouldPromptLocalNetwork = true
                }
            } finally {
                _isLoading.value = false
            }
            if (savedProfileId != null) {
                _loginSuccessProfileId.value = savedProfileId
            } else if (errorText != null) {
                showError(errorText)
                if (shouldPromptLocalNetwork) {
                    _localNetworkRetryTick.value++
                }
            }
        }
    }

    private suspend fun loginErrorMessage(error: Exception, method: AuthMethod): UiText {
        if (error is ClientRequestException && error.response.status == HttpStatusCode.Unauthorized) {
            if (method == AuthMethod.ApiKey) {
                return UiText(R.string.auth_error_invalid_api_key)
            }
            val body = try {
                error.response.bodyAsText()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            return if ("disabled" in body.lowercase()) {
                UiText(R.string.auth_error_password_login_disabled)
            } else {
                UiText(R.string.auth_error_invalid_credentials)
            }
        }
        return error.toUserMessage()
    }

    private fun showError(message: UiText) {
        _errorMessage.value = message
    }

    override fun onCleared() {
        stopPhonePairing()
    }

    private companion object {
        const val TAG = "AuthViewModel"
    }
}
