package io.screenly.anthias.android.backend.server

sealed class ServerState {
    data object Starting : ServerState()
    data object Running : ServerState()
    data class PortInUse(val port: Int) : ServerState()
}
