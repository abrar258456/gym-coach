package com.company.gymme.navigation

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.navigation
import com.company.gymme.R
import com.company.gymme.auth.AuthViewModel
import com.company.gymme.auth.SignInScreen
import com.company.gymme.auth.SignUpScreen
import com.company.gymme.auth.WelcomeScreen
import com.company.gymme.onboarding.OnboardingScreen
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.serialization.Serializable

@Serializable
sealed interface RootRoute {
    @Serializable data object Auth : RootRoute
    @Serializable data object Onboarding : RootRoute
    @Serializable data object Main : RootRoute
}

private fun AppStartState.route(): RootRoute? = when (this) {
    AppStartState.SignedOut -> RootRoute.Auth
    is AppStartState.NeedsOnboarding -> RootRoute.Onboarding
    AppStartState.Ready -> RootRoute.Main
    AppStartState.Loading, AppStartState.NeedsNetwork, AppStartState.FetchFailed -> null
}

@Serializable
sealed interface AuthRoute {
    @Serializable data object Welcome : AuthRoute
    @Serializable data object SignUp : AuthRoute
    @Serializable data object SignIn : AuthRoute
}

/** One AuthViewModel scoped to the auth graph, so the typed e-mail carries between its screens. */
@Composable
private fun authViewModel(entry: NavBackStackEntry, navController: NavHostController): AuthViewModel {
    val parent = remember(entry) { navController.getBackStackEntry(RootRoute.Auth) }
    return hiltViewModel(parent)
}

private fun NavGraphBuilder.authGraph(navController: NavHostController) {
    navigation<RootRoute.Auth>(startDestination = AuthRoute.Welcome) {
        composable<AuthRoute.Welcome> { entry ->
            val vm = authViewModel(entry, navController)
            val state by vm.uiState.collectAsStateWithLifecycle()
            WelcomeScreen(
                language = state.language,
                onLanguage = vm::onLanguage,
                onCreateAccount = { vm.clearErrors(); navController.navigate(AuthRoute.SignUp) },
                onHaveAccount = { vm.clearErrors(); navController.navigate(AuthRoute.SignIn) },
            )
        }
        composable<AuthRoute.SignUp> { entry ->
            val vm = authViewModel(entry, navController)
            val state by vm.uiState.collectAsStateWithLifecycle()
            SignUpScreen(state, vm::onEmail, vm::onPassword, vm::onConfirm, vm::signUp)
        }
        composable<AuthRoute.SignIn> { entry ->
            val vm = authViewModel(entry, navController)
            val state by vm.uiState.collectAsStateWithLifecycle()
            SignInScreen(state, vm::onEmail, vm::onPassword, vm::signIn, vm::sendReset)
        }
    }
}

@Composable
fun RootNavHost() {
    val activity = LocalActivity.current as ComponentActivity
    val viewModel = hiltViewModel<AppStartViewModel>(activity)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()

    LaunchedEffect(state) {
        val target = state.route() ?: return@LaunchedEffect
        // After the activity is recreated (theme or language change) the restored zone is already right:
        // navigating again would throw away the tab and the screen the user was on.
        val alreadyThere = navController.currentBackStackEntry?.destination?.hierarchy
            ?.any { it.hasRoute(target::class) } == true
        if (alreadyThere) return@LaunchedEffect
        navController.navigate(target) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }

    when (state) {
        AppStartState.Loading -> LoadingScreen()
        AppStartState.NeedsNetwork -> NeedsNetworkScreen(
            message = R.string.status_needs_network, onRetry = viewModel::retry, onSignOut = viewModel::signOut,
        )
        AppStartState.FetchFailed -> NeedsNetworkScreen(
            message = R.string.status_fetch_failed, onRetry = viewModel::retry, onSignOut = viewModel::signOut,
        )
        else -> {
            // Start on the zone already decided so no other zone flashes first.
            val start = remember { state.route() ?: RootRoute.Auth }
            NavHost(navController = navController, startDestination = start) {
                authGraph(navController)
                composable<RootRoute.Onboarding> {
                    OnboardingScreen(prefill = (state as? AppStartState.NeedsOnboarding)?.prefill)
                }
                composable<RootRoute.Main> { MainTabs() }
            }
        }
    }
}
