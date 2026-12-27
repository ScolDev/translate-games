package com.ozkan.altyazi.obs

sealed interface ObsError {
    /** No OBS answered on the network. */
    data object NotFound : ObsError
    data object Unreachable : ObsError
    data object UnsupportedVersion : ObsError
    /** OBS ended this session on purpose ("Kick" in the WebSocket server settings). */
    data object Kicked : ObsError
}

/** What to do after the socket closed. */
sealed interface CloseAction {
    data class NeedsPassword(val incorrect: Boolean) : CloseAction
    data object Reconnect : CloseAction
    data class Fail(val error: ObsError) : CloseAction
}

/** What to do with the servers a network scan found. */
sealed interface ScanOutcome {
    data class Connect(val endpoint: ObsEndpoint) : ScanOutcome
    data class Choose(val endpoints: List<ObsEndpoint>) : ScanOutcome
    data object NotFound : ScanOutcome
}

object ObsConnectionPolicy {

    private const val AUTHENTICATION_FAILED = 4009
    private const val UNSUPPORTED_RPC_VERSION = 4010
    private const val SESSION_INVALIDATED = 4011

    /**
     * @param code WebSocket close code, or null when the connection just broke
     * @param established true once a session was identified, including while reconnecting it
     */
    fun onClosed(code: Int?, established: Boolean, usedPassword: Boolean): CloseAction = when {
        code == AUTHENTICATION_FAILED -> CloseAction.NeedsPassword(incorrect = usedPassword)
        code == UNSUPPORTED_RPC_VERSION -> CloseAction.Fail(ObsError.UnsupportedVersion)
        // Reconnecting would undo the user's kick.
        code == SESSION_INVALIDATED -> CloseAction.Fail(ObsError.Kicked)
        established -> CloseAction.Reconnect
        else -> CloseAction.Fail(ObsError.Unreachable)
    }

    fun afterScan(found: List<ObsEndpoint>): ScanOutcome = when (found.size) {
        0 -> ScanOutcome.NotFound
        1 -> ScanOutcome.Connect(found.single())
        else -> ScanOutcome.Choose(found)
    }
}
