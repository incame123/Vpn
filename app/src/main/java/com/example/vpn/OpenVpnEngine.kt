package com.example.vpn

import android.content.Context
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.example.domain.model.ConnectionErrorCategory
import com.example.domain.model.ConnectionState
import com.example.domain.model.VpnServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * In-process handoff payload for VyroxOpenVpnService so multi-KB .ovpn certificates
 * never hit Intent Binder limits or cross-process IPC races.
 */
data class VpnConnectRequest(
    val server: VpnServer,
    val sanitizedOvpnConfig: String,
    val attempt: Int,
    val maxAttempts: Int
)

object VpnSessionBridge {
    private val pendingRequest = AtomicReference<VpnConnectRequest?>(null)

    fun setConnectRequest(request: VpnConnectRequest) {
        pendingRequest.set(request)
    }

    fun consumeConnectRequest(): VpnConnectRequest? = pendingRequest.getAndSet(null)

    fun clear() {
        pendingRequest.set(null)
    }
}

/**
 * Single source of truth for real VPN tunnel state shared across
 * VyroxOpenVpnService, VyroxOpenVpnController, ViewModel, Diagnostics, and UI.
 */
object VpnConnectionBus {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    @Volatile
    var isServiceActive: Boolean = false
        private set

    @Volatile
    private var connectedListener: ((VpnServer) -> Unit)? = null

    fun setConnectedListener(listener: ((VpnServer) -> Unit)?) {
        connectedListener = listener
    }

    fun notifyServerConnected(server: VpnServer) {
        connectedListener?.invoke(server)
    }

    fun updateState(newState: ConnectionState) {
        _state.value = newState
        isServiceActive = newState is ConnectionState.Connected ||
            newState is ConnectionState.Connecting ||
            newState is ConnectionState.Reconnecting
    }

    fun markServiceStopped() {
        isServiceActive = false
        val current = _state.value
        if (current !is ConnectionState.Failed) {
            _state.value = ConnectionState.Disconnected
        }
    }
}

/**
 * Real OpenVPN 3 tunnel controller coordinating VyroxOpenVpnService over Android VpnService.
 *
 * Guarantees:
 * - Never emits Connected unless native libovpn3.so explicitly fires a CONNECTED event.
 * - Starts VyroxOpenVpnService via startForegroundService with validated, OpenVPN 3 sanitized profiles.
 */
class VyroxOpenVpnController(
    context: Context,
    onConnectedCallback: (VpnServer) -> Unit = {}
) {
    private val appContext = context.applicationContext

    init {
        VpnConnectionBus.setConnectedListener(onConnectedCallback)
    }

    fun connect(
        server: VpnServer,
        rawOvpnConfig: String,
        attempt: Int = 1,
        maxAttempts: Int = 5
    ) {
        if (VpnService.prepare(appContext) != null) {
            VpnConnectionBus.updateState(
                ConnectionState.Failed(
                    category = ConnectionErrorCategory.PERMISSION_DENIED,
                    server = server
                )
            )
            return
        }

        val parsed = OpenVpnConfigParser.parseAndValidate(rawOvpnConfig)
        if (parsed is OvpnParseResult.Invalid) {
            VpnConnectionBus.updateState(
                ConnectionState.Failed(
                    category = ConnectionErrorCategory.INVALID_OR_EXPIRED_CONFIG,
                    detailMessage = parsed.reason,
                    server = server
                )
            )
            return
        }

        val sanitizedConfig = OpenVpnConfigParser.sanitizeForOpenVpn3(rawOvpnConfig)
        VpnSessionBridge.setConnectRequest(
            VpnConnectRequest(
                server = server,
                sanitizedOvpnConfig = sanitizedConfig,
                attempt = attempt,
                maxAttempts = maxAttempts
            )
        )

        VpnConnectionBus.updateState(
            ConnectionState.Connecting(
                server = server,
                attempt = attempt,
                maxAttempts = maxAttempts,
                stageLabel = "Starting OpenVPN 3 service…"
            )
        )

        runCatching {
            ContextCompat.startForegroundService(
                appContext,
                VyroxOpenVpnService.buildConnectIntent(appContext)
            )
        }.onFailure { err ->
            VpnSessionBridge.clear()
            VpnConnectionBus.updateState(
                ConnectionState.Failed(
                    category = ConnectionErrorCategory.SERVER_UNAVAILABLE,
                    detailMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Unable to start VYROX OpenVPN 3 service for ${server.name}.",
                    server = server
                )
            )
        }
    }

    fun disconnect() {
        VpnSessionBridge.clear()
        VpnConnectionBus.updateState(ConnectionState.Disconnecting)
        val started = runCatching {
            appContext.startService(VyroxOpenVpnService.buildDisconnectIntent(appContext))
        }.isSuccess
        if (!started) {
            runCatching {
                appContext.stopService(VyroxOpenVpnService.buildDisconnectIntent(appContext))
            }
            VpnConnectionBus.markServiceStopped()
        }
    }

    fun release() {
        VpnConnectionBus.setConnectedListener(null)
    }
}
