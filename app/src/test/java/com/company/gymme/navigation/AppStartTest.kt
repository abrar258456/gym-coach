package com.company.gymme.navigation

import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.data.profile.RemoteFetch
import com.company.gymme.data.profile.RemoteProfile
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppStartTest {
    private val draft = OnboardingDraftEntity(
        uid = "b", step = 2, name = null, sex = null, age = null, heightCm = null,
        weightKg = null, waistCm = null, goals = emptySet(), focusAreas = emptySet(),
        injuries = emptySet(), injuriesAnswered = false, trainingDays = emptySet(), updatedAt = 1,
    )

    @Test fun noUidIsSignedOut() {
        assertThat(AppStart.decide(null, null, null)).isEqualTo(AppStartState.SignedOut)
    }

    @Test fun localProfileForSameUidIsReady() {
        assertThat(AppStart.decide("a", sampleProfile("a"), RemoteFetch.NetworkError)).isEqualTo(AppStartState.Ready)
    }

    @Test fun localProfileForOtherUidIsIgnored() {
        assertThat(AppStart.decide("b", sampleProfile("a"), RemoteFetch.NotFound))
            .isEqualTo(AppStartState.NeedsOnboarding(null))
    }

    @Test fun completeRemoteIsReady() {
        val fetch = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("b")))
        assertThat(AppStart.decide("b", null, fetch)).isEqualTo(AppStartState.Ready)
    }

    @Test fun incompleteRemoteOnboardsWithPrefill() {
        val fetch = RemoteFetch.Found(RemoteProfile.Incomplete(draft))
        assertThat(AppStart.decide("b", null, fetch)).isEqualTo(AppStartState.NeedsOnboarding(draft))
    }

    @Test fun notFoundOnboards() {
        assertThat(AppStart.decide("b", null, RemoteFetch.NotFound)).isEqualTo(AppStartState.NeedsOnboarding(null))
    }

    @Test fun networkErrorNeedsNetwork() {
        assertThat(AppStart.decide("b", null, RemoteFetch.NetworkError)).isEqualTo(AppStartState.NeedsNetwork)
    }

    @Test fun pendingFetchIsLoading() {
        assertThat(AppStart.decide("b", null, null)).isEqualTo(AppStartState.Loading)
    }
}
