package com.company.gymme.gym.add

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MachineIdentifierTest {
    @Test fun networkExceptionOffline() {
        assertThat(IdentifyErrors.map(java.io.IOException(), hasNetwork = false))
            .isEqualTo(IdentifyResult.Failed(IdentifyFailure.OFFLINE))
        assertThat(IdentifyErrors.map(java.io.IOException(), hasNetwork = true))
            .isEqualTo(IdentifyResult.Failed(IdentifyFailure.UNAVAILABLE))
    }

    @Test fun otherErrorsUnavailable() {
        assertThat(IdentifyErrors.map(IllegalStateException(), hasNetwork = false))
            .isEqualTo(IdentifyResult.Failed(IdentifyFailure.UNAVAILABLE))
    }

    @Test fun withoutValidatedNetworkFailsOfflineWithoutRunningTheCall() = runTest {
        var ran = false
        val result = identifyIfOnline(NetworkStatus { false }) { ran = true; IdentifyResult.NotRecognised(emptyList()) }
        assertThat(result).isEqualTo(IdentifyResult.Failed(IdentifyFailure.OFFLINE))
        assertThat(ran).isFalse()
    }

    @Test fun withNetworkRunsTheCall() = runTest {
        val expected = IdentifyResult.NotRecognised(emptyList())
        assertThat(identifyIfOnline(NetworkStatus { true }) { expected }).isEqualTo(expected)
    }
}
