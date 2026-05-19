package io.screenly.anthias.android.backend.server

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.screenly.anthias.android.AnthiasApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

class ServerViewModel(app: Application) : AndroidViewModel(app) {

    val serverState: StateFlow<ServerState> = AnthiasApplication.serverState.asStateFlow()

    private val _retryCountdown = MutableStateFlow(RETRY_INTERVAL_S)
    val retryCountdown: StateFlow<Int> = _retryCountdown.asStateFlow()

    init {
        observeServerState()
    }

    private fun observeServerState() {
        viewModelScope.launch {
            serverState
                .filter { it is ServerState.PortInUse }
                .collect {
                    while (serverState.value is ServerState.PortInUse) {
                        for (i in RETRY_INTERVAL_S downTo 1) {
                            _retryCountdown.value = i
                            delay(1000)
                        }
                        if (serverState.value is ServerState.PortInUse) {
                            _retryCountdown.value = 0
                            retryServer()
                            delay(1000)
                        }
                    }
                }
        }
    }

    private fun retryServer() {
        val app = getApplication<Application>()
        val intent = Intent(app, ServerService::class.java)
        app.stopService(intent)
        app.startForegroundService(intent)
    }

    companion object {
        private const val RETRY_INTERVAL_S = 5
    }
}
