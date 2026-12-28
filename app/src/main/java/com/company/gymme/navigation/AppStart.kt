package com.company.gymme.navigation

import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.data.profile.RemoteFetch
import com.company.gymme.data.profile.RemoteProfile
import com.company.gymme.profile.model.Profile

sealed interface AppStartState {
    data object Loading : AppStartState
    data object SignedOut : AppStartState
    data object NeedsNetwork : AppStartState
    data object FetchFailed : AppStartState
    data object Ready : AppStartState
    data class NeedsOnboarding(val prefill: OnboardingDraftEntity?) : AppStartState
}

object AppStart {
    fun decide(uid: String?, local: Profile?, fetch: RemoteFetch?): AppStartState = when {
        uid == null -> AppStartState.SignedOut
        local != null && local.uid == uid -> AppStartState.Ready
        fetch == null -> AppStartState.Loading
        fetch is RemoteFetch.Found -> when (val remote = fetch.remote) {
            is RemoteProfile.Complete -> AppStartState.Ready
            is RemoteProfile.Incomplete -> AppStartState.NeedsOnboarding(remote.draft)
        }
        fetch is RemoteFetch.NotFound -> AppStartState.NeedsOnboarding(null)
        else -> AppStartState.NeedsNetwork
    }
}
