package com.company.gymme.navigation

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.company.gymme.R
import kotlinx.coroutines.flow.first
import com.company.gymme.group.GroupActions
import com.company.gymme.group.GroupGlanceViewModel
import com.company.gymme.group.GroupScreen
import com.company.gymme.group.GroupViewModel
import com.company.gymme.group.glanceText
import androidx.lifecycle.repeatOnLifecycle
import com.company.gymme.checkin.CheckInSheet
import com.company.gymme.checkin.CheckInViewModel
import com.company.gymme.exercise.ExerciseDetailScreen
import com.company.gymme.exercise.ExerciseDetailViewModel
import com.company.gymme.exercise.ExerciseListScreen
import com.company.gymme.exercise.ExerciseListViewModel
import com.company.gymme.gym.EquipmentNext
import com.company.gymme.gym.GymEquipmentCard
import com.company.gymme.gym.GymEquipmentScreen
import com.company.gymme.gym.GymEquipmentViewModel
import com.company.gymme.gym.add.AddMachineScreen
import com.company.gymme.gym.add.AddMachineViewModel
import com.company.gymme.gym.machines.MachineDetailScreen
import com.company.gymme.gym.machines.MachineDetailViewModel
import com.company.gymme.gym.machines.MyMachinesCard
import com.company.gymme.gym.machines.MyMachinesScreen
import com.company.gymme.gym.machines.MyMachinesViewModel
import com.company.gymme.history.AddPastSessionScreen
import com.company.gymme.history.AddPastSessionViewModel
import com.company.gymme.history.HistoryScreen
import com.company.gymme.history.HistoryViewModel
import com.company.gymme.history.SessionDetailScreen
import com.company.gymme.history.SessionDetailViewModel
import com.company.gymme.home.ExpressSheet
import com.company.gymme.home.HomeScreen
import com.company.gymme.home.HomeViewModel
import com.company.gymme.home.StartOption
import com.company.gymme.home.StartOptions
import com.company.gymme.home.StartSheet
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.text
import com.company.gymme.programme.ProgrammeScreen
import com.company.gymme.programme.ProgrammeViewModel
import com.company.gymme.plan.NextBlockActions
import com.company.gymme.plan.PlanReviewScreen
import com.company.gymme.plan.PlanReviewViewModel
import com.company.gymme.profile.ProfileEditScreen
import com.company.gymme.profile.ProfileScreen
import com.company.gymme.profile.ProfileViewModel
import com.company.gymme.profile.model.Place
import com.company.gymme.progress.LiftDetailScreen
import com.company.gymme.progress.BadgesScreen
import com.company.gymme.progress.LiftDetailViewModel
import com.company.gymme.progress.MonthRecapScreen
import com.company.gymme.progress.MonthRecapViewModel
import com.company.gymme.progress.MuscleGroupScreen
import com.company.gymme.progress.MuscleGroupViewModel
import com.company.gymme.progress.MuscleGroupsScreen
import com.company.gymme.progress.MuscleGroupsViewModel
import com.company.gymme.progress.ProgressScreen
import com.company.gymme.progress.ProgressViewModel
import com.company.gymme.reminder.RemindersScreen
import com.company.gymme.reminder.RemindersViewModel
import com.company.gymme.ui.KeepScreenOn
import com.company.gymme.ui.kit.FloatingNavBar
import com.company.gymme.ui.kit.NavBarItem
import com.company.gymme.today.TodayViewModel
import com.company.gymme.widget.WidgetOfferViewModel
import com.company.gymme.workout.ExerciseLoggerScreen
import com.company.gymme.workout.ExerciseLoggerViewModel
import com.company.gymme.workout.PickExerciseScreen
import com.company.gymme.workout.PickExerciseViewModel
import com.company.gymme.workout.WorkoutScreen
import com.company.gymme.workout.WorkoutViewModel

@Composable
fun MainTabs() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val openVideo: (String) -> Unit = { videoId ->
        val intent = Intent(Intent.ACTION_VIEW, "https://www.youtube.com/watch?v=$videoId".toUri())
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No app can open the link; nothing more to do.
        }
    }

    val inWorkout = currentDestination?.hasRoute(Route.Workout::class) == true ||
        currentDestination?.hasRoute(Route.WorkoutPick::class) == true ||
        currentDestination?.hasRoute(Route.WorkoutExercise::class) == true

    if (inWorkout) KeepScreenOn()

    // One view model for the start button, Home and Programme.
    val todayVm = hiltViewModel<TodayViewModel>()
    // Collected only while a screen outside the workout is shown, so the 30 s ticker and the plan queries stop
    // during a workout (the view model stops its upstream a few seconds after the last collector leaves).
    var today by remember { mutableStateOf(todayVm.uiState.value) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(inWorkout, lifecycleOwner, todayVm) {
        if (!inWorkout) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                todayVm.uiState.collect { today = it }
            }
        }
    }
    // The check-in sheet lies over any screen: Home, Progress and the notification all open it.
    val checkInVm = hiltViewModel<CheckInViewModel>()
    val launch = hiltViewModel<LaunchViewModel>()
    val launchTarget by launch.pending.collectAsStateWithLifecycle()
    LaunchedEffect(launchTarget) {
        if (launchTarget == LaunchTarget.CHECK_IN) {
            checkInVm.open()
            launch.consumed()
        }
    }
    var expressOpen by rememberSaveable { mutableStateOf(false) }
    var startSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Ignores a tap from the bar or the sheet while the current screen is already leaving.
    val canNavigate: () -> Boolean = { navController.currentBackStackEntry?.isResumed() == true }
    val toWorkout: (String) -> Unit = { if (canNavigate()) navController.navigate(Route.Workout(it)) }
    val getPlan: () -> Unit = {
        if (canNavigate()) {
            navController.navigate(if (today.equipmentKnown) Route.PlanReview else Route.GymEquipment(EquipmentNext.PLAN_REVIEW))
        }
    }
    val reviewPlan: () -> Unit = { if (canNavigate()) navController.navigate(Route.PlanReview) }
    // A bar tap, also used by Home's avatar (Profile) and body card (Progress).
    val selectTab: (TopLevelDestination) -> Unit = { tab ->
        if (canNavigate()) {
            navController.navigate(tab.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    val startOptions = StartOptions.of(today)
    val onStart: () -> Unit = {
        when {
            startOptions.isEmpty() || !canNavigate() -> Unit
            startOptions == listOf(StartOption.RESUME) -> today.active?.let { toWorkout(it.id) }
            else -> startSheetOpen = true
        }
    }
    // The bar shows only on the top-level screens, so never during a workout.
    val selectedTab = TopLevelDestination.entries.indexOfFirst { currentDestination?.hasRoute(it.route::class) == true }
    val barShown = selectedTab >= 0

    // The widget's start button: the bar's own, once its screen and today's options are there.
    LaunchedEffect(launchTarget, currentDestination != null, inWorkout, barShown, startOptions) {
        // The back stack can only be read once the first screen is there.
        if (launchTarget != LaunchTarget.START || currentDestination == null) return@LaunchedEffect
        val busy = inWorkout || checkInVm.draft.value != null || navController.hasOpenForm()
        when (StartStep.of(busy, barShown, startOptions.isNotEmpty())) {
            StartStep.WAIT -> Unit
            StartStep.STAY -> launch.consumed()
            StartStep.GO_HOME -> navController.popBackStack(Route.Today, inclusive = false)
            StartStep.START -> {
                backStackEntry?.lifecycle?.currentStateFlow?.first { it == Lifecycle.State.RESUMED }
                expressOpen = false
                onStart()
                launch.consumed()
            }
        }
    }

    Scaffold(
        bottomBar = {
            if (barShown) {
                FloatingNavBar(
                    items = TopLevelDestination.entries.map { NavBarItem(stringResource(it.labelRes), it.icon) },
                    selected = selectedTab,
                    onSelect = { index -> selectTab(TopLevelDestination.entries[index]) },
                    onStart = onStart,
                    startDescription = stringResource(if (today.active != null) R.string.nav_resume_cd else R.string.nav_start_cd),
                )
            }
        },
    ) { padding ->
        // The padding is consumed so sub-screens' own Scaffolds and top bars do not add the system bars again.
        NavHost(
            navController = navController,
            startDestination = Route.Today,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable<Route.Today> { entry ->
                val homeVm = hiltViewModel<HomeViewModel>()
                val groupVm = hiltViewModel<GroupGlanceViewModel>()
                LifecycleResumeEffect(groupVm) {
                    groupVm.onShown()
                    onPauseOrDispose { }
                }
                LaunchedEffect(Unit) {
                    todayVm.refreshLanguage()
                    homeVm.refreshLanguage()
                }
                HomeScreen(
                    today = today,
                    home = homeVm.uiState.collectAsStateWithLifecycle().value,
                    onStartPlanned = { todayVm.startPlanned(toWorkout) },
                    onExpress = { expressOpen = true },
                    onPlace = todayVm::selectPlace,
                    onResume = toWorkout,
                    onGetPlan = getPlan,
                    onReviewPlan = reviewPlan,
                    onOpenProfile = { selectTab(TopLevelDestination.PROFILE) },
                    onOpenProgress = { selectTab(TopLevelDestination.PROGRESS) },
                    onOpenLift = { if (entry.isResumed()) navController.navigate(Route.LiftDetail(it)) },
                    onOpenSession = { if (entry.isResumed()) navController.navigate(Route.SessionDetail(it)) },
                    onOpenHistory = { if (entry.isResumed()) navController.navigate(Route.History) },
                    onCheckIn = checkInVm::open,
                    onHideCheckIn = homeVm::hideCheckIn,
                    onOpenRecap = { if (entry.isResumed()) navController.navigate(Route.MonthRecap(it.toString())) },
                    group = groupVm.glance.collectAsStateWithLifecycle().value,
                    onOpenGroup = { if (entry.isResumed()) navController.navigate(Route.Group) },
                    onOpenBadges = { if (entry.isResumed()) navController.navigate(Route.Badges) },
                )
            }
            composable<Route.Badges> { entry ->
                val state = hiltViewModel<ProgressViewModel>().uiState.collectAsStateWithLifecycle().value
                BadgesScreen(state.loading, state.badges, onBack = { if (entry.isResumed()) navController.popBackStack() })
            }
            composable<Route.MonthRecap> { entry ->
                val vm = hiltViewModel<MonthRecapViewModel>()
                MonthRecapScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onPrevious = vm::previous,
                    onNext = vm::next,
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.Reminders> { entry ->
                val vm = hiltViewModel<RemindersViewModel>()
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onPermission() }
                LifecycleResumeEffect(vm) {
                    vm.refresh()
                    onPauseOrDispose { }
                }
                RemindersScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onFrequency = vm::onFrequency,
                    onDay = vm::onDay,
                    onTime = vm::onTime,
                    onNotify = { kind, on ->
                        vm.onNotify(kind, on) { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    },
                    onOpenSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.Group> { entry ->
                val vm = hiltViewModel<GroupViewModel>()
                LaunchedEffect(vm) {
                    vm.refreshLanguage()
                    // Listens to the server only while the screen is visible.
                    entry.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.follow() }
                }
                GroupScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    actions = GroupActions(
                        onCreate = vm::create,
                        onJoin = vm::join,
                        onNewCode = vm::renewCode,
                        onLeave = vm::leave,
                        onRemove = vm::remove,
                        onChallenge = vm::setChallenge,
                        onCheer = vm::cheer,
                        onProblemShown = vm::onProblemShown,
                        onBack = { if (entry.isResumed()) navController.popBackStack() },
                    ),
                )
            }
            composable<Route.History> { entry ->
                val vm = hiltViewModel<HistoryViewModel>()
                HistoryScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onOpen = { if (entry.isResumed()) navController.navigate(Route.SessionDetail(it)) },
                    onAddPast = { if (entry.isResumed()) navController.navigate(Route.AddPastSession) },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.AddPastSession> { entry ->
                val vm = hiltViewModel<AddPastSessionViewModel>()
                AddPastSessionScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onDate = vm::onDate,
                    onTime = vm::onTime,
                    onDuration = vm::onDuration,
                    onSubmit = {
                        vm.submit { id ->
                            navController.navigate(Route.Workout(id)) {
                                popUpTo<Route.AddPastSession> { inclusive = true }
                            }
                        }
                    },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.SessionDetail> { entry ->
                val vm = hiltViewModel<SessionDetailViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                val state = vm.uiState.collectAsStateWithLifecycle().value
                // Leaves once the session is gone (deleted, unknown or unfinished) AND the screen is resumed.
                val lifecycleState by entry.lifecycle.currentStateFlow.collectAsState()
                LaunchedEffect(state.gone, lifecycleState) {
                    if (state.gone && lifecycleState == Lifecycle.State.RESUMED) {
                        navController.popBackStack<Route.SessionDetail>(inclusive = true)
                    }
                }
                SessionDetailScreen(
                    state = state,
                    onOpenExercise = { if (entry.isResumed()) navController.navigate(Route.ExerciseDetail(it)) },
                    onAskDelete = vm::askDelete,
                    onConfirmDelete = vm::confirmDelete,
                    onCancelDelete = vm::cancelDelete,
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.Workout> { entry ->
                val route = entry.toRoute<Route.Workout>()
                val vm = hiltViewModel<WorkoutViewModel>()
                val noticePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onRestNoticeAnswered() }
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                LifecycleResumeEffect(vm) {
                    vm.refreshRestNotice()
                    onPauseOrDispose { }
                }
                val toToday: () -> Unit = { navController.popBackStack(Route.Today, inclusive = false) }
                WorkoutScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onBack = { navController.popBackStack() },
                    onFinish = vm::finish,
                    onRequestDiscard = vm::requestDiscard,
                    onConfirmDiscard = vm::confirmDiscard,
                    onDismissDialogs = vm::dismissDialogs,
                    onExtendRest = vm::extendRest,
                    onSkipRest = vm::skipRest,
                    onAddExercise = {
                        if (entry.isResumed()) navController.navigate(Route.WorkoutPick(route.sessionId))
                    },
                    onOpenExercise = { slot ->
                        if (entry.isResumed()) navController.navigate(Route.WorkoutExercise(route.sessionId, slot))
                    },
                    onDoLater = vm::doLater,
                    onReplace = vm::openSwap,
                    onPickSwap = vm::pickSwap,
                    onCloseSwap = vm::closeSwap,
                    onAllowRestNotice = { noticePermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    onRefuseRestNotice = vm::onRestNoticeAnswered,
                    onDone = toToday,
                    onGone = toToday,
                )
            }
            composable<Route.WorkoutPick> { entry ->
                val list = hiltViewModel<ExerciseListViewModel>(entry)
                val pick = hiltViewModel<PickExerciseViewModel>(entry)
                LaunchedEffect(Unit) { list.refreshLanguage() }
                // Pops only the pick entry, so a stray second call cannot leave the workout.
                val back: () -> Unit = { navController.popBackStack<Route.WorkoutPick>(inclusive = true) }
                PickExerciseScreen(
                    state = list.uiState.collectAsStateWithLifecycle().value,
                    query = list.query.collectAsStateWithLifecycle().value,
                    pendingAvoid = pick.pendingAvoid.collectAsStateWithLifecycle().value,
                    onQuery = list::onQuery,
                    onEquipment = list::onEquipment,
                    onToggleFocus = list::toggleFocus,
                    onPick = { row -> if (entry.isResumed()) pick.onPick(row, back) },
                    onConfirmAvoid = { if (entry.isResumed()) pick.confirmAvoid(back) },
                    onDismissAvoid = pick::dismissAvoid,
                    onBack = back,
                )
            }
            composable<Route.WorkoutExercise> { entry ->
                val route = entry.toRoute<Route.WorkoutExercise>()
                val vm = hiltViewModel<ExerciseLoggerViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                // Pops only this logger, so a stray second call cannot leave the workout.
                val back: () -> Unit = {
                    if (entry.isResumed()) navController.popBackStack<Route.WorkoutExercise>(inclusive = true)
                }
                ExerciseLoggerScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onBack = back,
                    onWeight = vm::onWeight,
                    onReps = vm::onReps,
                    onDuration = vm::onDuration,
                    onLogSet = vm::logSet,
                    onEffort = vm::onEffort,
                    onCancelEffort = vm::cancelEffort,
                    onUndo = vm::undoLastSet,
                    onToggleShowHow = vm::toggleShowHow,
                    onOpenWeightHelp = vm::openWeightHelp,
                    onCloseWeightHelp = vm::closeWeightHelp,
                    onStartStopwatch = vm::startStopwatch,
                    onStopStopwatch = vm::stopStopwatch,
                    onOpenSwap = vm::openSwap,
                    onPickSwap = { id ->
                        vm.pickSwap(id) { slot ->
                            // The new exercise's logger replaces this one, so Back returns to the overview.
                            if (entry.isResumed()) {
                                navController.navigate(Route.WorkoutExercise(route.sessionId, slot)) {
                                    popUpTo<Route.WorkoutExercise> { inclusive = true }
                                }
                            }
                        }
                    },
                    onCloseSwap = vm::closeSwap,
                    onOpenBusy = vm::openBusy,
                    onCloseBusy = vm::closeBusy,
                    // Back to the overview, where the exercise now comes last.
                    onDoLater = { vm.doLater(back) },
                    onReplaceForToday = vm::replaceForToday,
                    onBackToWorkout = { vm.closePainCard(); back() },
                    onExtendRest = vm::extendRest,
                    onSkipRest = vm::skipRest,
                    onOpenVideoExternally = openVideo,
                    onGone = { navController.popBackStack(Route.Today, inclusive = false) },
                )
            }
            composable<Route.Programme> { entry ->
                val vm = hiltViewModel<ProgrammeViewModel>()
                val gym = hiltViewModel<GymEquipmentViewModel>()
                val gymState = gym.uiState.collectAsStateWithLifecycle().value
                val myMachines = hiltViewModel<MyMachinesViewModel>()
                val machinesState = myMachines.uiState.collectAsStateWithLifecycle().value
                LaunchedEffect(Unit) {
                    vm.refreshLanguage()
                    todayVm.refreshLanguage()
                }
                val programme = vm.uiState.collectAsStateWithLifecycle().value
                val openHomeEquipment: () -> Unit = {
                    if (entry.isResumed()) navController.navigate(Route.GymEquipment(EquipmentNext.BACK, Place.HOME))
                }
                ProgrammeScreen(
                    programme = programme,
                    today = today,
                    equipmentCard = {
                        // Nothing until the profile is read, so "not answered yet" never flashes.
                        if (gymState.loaded) {
                            GymEquipmentCard(
                                saved = gymState.saved,
                                onClick = {
                                    if (entry.isResumed()) navController.navigate(Route.GymEquipment(EquipmentNext.BACK))
                                },
                            )
                        }
                    },
                    machinesCard = {
                        if (gymState.loaded && machinesState.loaded) {
                            MyMachinesCard(
                                count = machinesState.machines.size,
                                onClick = { if (entry.isResumed()) navController.navigate(Route.MyMachines) },
                            )
                        }
                    },
                    homeCard = {
                        // Nothing until the profile is read, so "not answered yet" never flashes.
                        if (programme.profileLoaded) {
                            GymEquipmentCard(saved = programme.homeEquipment, onClick = openHomeEquipment, place = Place.HOME)
                        }
                    },
                    onPlace = vm::selectPlace,
                    onOpenHomeEquipment = openHomeEquipment,
                    onOpenExercise = { if (entry.isResumed()) navController.navigate(Route.ExerciseDetail(it)) },
                    onOpenLibrary = { if (entry.isResumed()) navController.navigate(Route.Library) },
                    onGetPlan = getPlan,
                    onReviewPlan = reviewPlan,
                    onToggleWhy = vm::toggleWhy,
                )
            }
            composable<Route.Library> { entry ->
                val vm = hiltViewModel<ExerciseListViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                LibraryScaffold(onBack = { if (entry.isResumed()) navController.popBackStack() }) { inner ->
                    ExerciseListScreen(
                        state = vm.uiState.collectAsStateWithLifecycle().value,
                        query = vm.query.collectAsStateWithLifecycle().value,
                        onQuery = vm::onQuery,
                        onEquipment = vm::onEquipment,
                        onToggleFocus = vm::toggleFocus,
                        onOpen = { if (entry.isResumed()) navController.navigate(Route.ExerciseDetail(it)) },
                        modifier = Modifier.padding(inner),
                    )
                }
            }
            composable<Route.GymEquipment> { entry ->
                val route = entry.toRoute<Route.GymEquipment>()
                val vm = hiltViewModel<GymEquipmentViewModel>()
                val back: () -> Unit = { if (entry.isResumed()) navController.popBackStack() }
                GymEquipmentScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onDumbbells = vm::onDumbbells,
                    onMaxKg = vm::onMaxKg,
                    onMats = vm::onMats,
                    onBench = vm::onBench,
                    onBands = vm::onBands,
                    onSave = {
                        vm.save {
                            if (entry.isResumed()) when (route.next) {
                                EquipmentNext.BACK -> navController.popBackStack()
                                // Back from the review returns to where the user came from.
                                EquipmentNext.PLAN_REVIEW -> navController.navigate(Route.PlanReview) {
                                    popUpTo<Route.GymEquipment> { inclusive = true }
                                }
                            }
                        }
                    },
                    onBack = back,
                )
            }
            composable<Route.MyMachines> { entry ->
                val vm = hiltViewModel<MyMachinesViewModel>()
                MyMachinesScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onAdd = { if (entry.isResumed()) navController.navigate(Route.AddMachine()) },
                    onBuildPlan = { if (entry.isResumed()) navController.navigate(Route.PlanReview) },
                    onOpen = { if (entry.isResumed()) navController.navigate(Route.MachineDetail(it)) },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.AddMachine> { entry ->
                val route = entry.toRoute<Route.AddMachine>()
                val vm = hiltViewModel<AddMachineViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                val state = vm.uiState.collectAsStateWithLifecycle().value
                val leave: () -> Unit = {
                    if (entry.isResumed()) {
                        vm.cancel()
                        navController.popBackStack()
                    }
                }
                BackHandler(onBack = leave)
                // Leaves once saved AND resumed, so a save finishing in the background is not lost. A new machine
                // returns to the list; an edit returns to the detail, which observes the saved data.
                val lifecycleState by entry.lifecycle.currentStateFlow.collectAsState()
                LaunchedEffect(state.done, lifecycleState) {
                    if (state.done && lifecycleState == Lifecycle.State.RESUMED) {
                        if (route.machineId == null) {
                            navController.popBackStack(Route.MyMachines, inclusive = false)
                        } else {
                            navController.popBackStack()
                        }
                    }
                }
                AddMachineScreen(
                    state = state,
                    onCaptured = vm::onPhotoCaptured,
                    onPhotoPicked = vm::onPhotoPicked,
                    captureTarget = vm::captureTarget,
                    onRetake = vm::retake,
                    onUsePhoto = vm::usePhoto,
                    onAddSticker = vm::addSticker,
                    onSkipSticker = vm::skipSticker,
                    onRetry = vm::retry,
                    onChooseManually = vm::chooseManually,
                    onCameraDenied = vm::cameraDenied,
                    onCameraError = vm::cameraFailed,
                    onName = vm::onName,
                    onToggle = vm::toggle,
                    onToggleOthers = vm::toggleOthers,
                    onOpenExercise = { if (entry.isResumed()) navController.navigate(Route.ExerciseDetail(it)) },
                    onConfirm = vm::confirm,
                    onErrorShown = vm::errorShown,
                    onBack = leave,
                )
            }
            composable<Route.MachineDetail> { entry ->
                val vm = hiltViewModel<MachineDetailViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                val state = vm.uiState.collectAsStateWithLifecycle().value
                val lifecycleState by entry.lifecycle.currentStateFlow.collectAsState()
                LaunchedEffect(state.gone, lifecycleState) {
                    if (state.gone && lifecycleState == Lifecycle.State.RESUMED) navController.popBackStack()
                }
                MachineDetailScreen(
                    state = state,
                    onEdit = {
                        if (entry.isResumed()) {
                            navController.navigate(Route.AddMachine(entry.toRoute<Route.MachineDetail>().id))
                        }
                    },
                    onRequestRemove = vm::requestRemove,
                    onConfirmRemove = vm::confirmRemove,
                    onDismissRemove = vm::dismissRemove,
                    onErrorShown = vm::errorShown,
                    onOpenExercise = { if (entry.isResumed()) navController.navigate(Route.ExerciseDetail(it)) },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.PlanReview> { entry ->
                val vm = hiltViewModel<PlanReviewViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                val state = vm.uiState.collectAsStateWithLifecycle().value
                // Leaves once the action is done AND the screen is resumed, so a finish while the app
                // was in the background is not lost.
                val lifecycleState by entry.lifecycle.currentStateFlow.collectAsState()
                LaunchedEffect(state.done, lifecycleState) {
                    if (state.done && lifecycleState == Lifecycle.State.RESUMED) {
                        navController.popBackStack(Route.Today, inclusive = false)
                    }
                }
                PlanReviewScreen(
                    state = state,
                    onAccept = vm::accept,
                    onNotNow = vm::notNow,
                    onKeepCurrent = vm::keepCurrent,
                    onRetry = vm::retry,
                    onUseStarter = vm::useStarterPlan,
                    onErrorShown = vm::errorShown,
                    onOpenExercise = { if (entry.isResumed()) navController.navigate(Route.ExerciseDetail(it)) },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                    nextBlockActions = remember(vm) { NextBlockActions(vm::chooseExtraDays, vm::keepDays, vm::toggleDay) },
                )
            }
            composable<Route.ExerciseDetail> { entry ->
                val vm = hiltViewModel<ExerciseDetailViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                ExerciseDetailScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onBack = { navController.popBackStack() },
                    onOpenVideoExternally = openVideo,
                    onOpenResults = { if (entry.isResumed()) navController.navigate(Route.LiftDetail(it)) },
                )
            }
            composable<Route.Progress> { entry ->
                val vm = hiltViewModel<ProgressViewModel>()
                val groups = hiltViewModel<MuscleGroupsViewModel>()
                val groupsState = groups.uiState.collectAsStateWithLifecycle().value
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                ProgressScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    groups = groupsState,
                    onGroupPeriod = groups::onPeriod,
                    onOpenGroups = { if (entry.isResumed()) navController.navigate(Route.MuscleGroups(groupsState.period)) },
                    onCheckIn = checkInVm::open,
                    onOpenRecap = { if (entry.isResumed()) navController.navigate(Route.MonthRecap()) },
                    onAskDelete = vm::askDelete,
                    onConfirmDelete = vm::confirmDelete,
                    onCancelDelete = vm::cancelDelete,
                    onOpenLift = { if (entry.isResumed()) navController.navigate(Route.LiftDetail(it)) },
                    onOpenHistory = { if (entry.isResumed()) navController.navigate(Route.History) },
                    onOpenBadges = { if (entry.isResumed()) navController.navigate(Route.Badges) },
                )
            }
            composable<Route.MuscleGroups> { entry ->
                val vm = hiltViewModel<MuscleGroupsViewModel>()
                val state = vm.uiState.collectAsStateWithLifecycle().value
                MuscleGroupsScreen(
                    state = state,
                    onPeriod = vm::onPeriod,
                    onOpenGroup = { area ->
                        if (entry.isResumed()) navController.navigate(Route.MuscleGroup(area, state.period))
                    },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.MuscleGroup> { entry ->
                val vm = hiltViewModel<MuscleGroupViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                MuscleGroupScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onOpenLift = { if (entry.isResumed()) navController.navigate(Route.LiftDetail(it)) },
                    onBack = { if (entry.isResumed()) navController.popBackStack() },
                )
            }
            composable<Route.LiftDetail> {
                val vm = hiltViewModel<LiftDetailViewModel>()
                LaunchedEffect(Unit) { vm.refreshLanguage() }
                LiftDetailScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onBack = { navController.popBackStack() },
                )
            }
            composable<Route.Profile> { entry ->
                val vm = hiltViewModel<ProfileViewModel>(entry)
                val widget = hiltViewModel<WidgetOfferViewModel>()
                ProfileScreen(
                    state = vm.uiState.collectAsStateWithLifecycle().value,
                    onLanguageSelected = vm::onLanguageSelected,
                    onThemeMode = vm::onThemeMode,
                    onAccent = vm::onAccent,
                    onAddWidget = widget::add.takeIf { widget.canAdd },
                    onEdit = { navController.navigate(Route.ProfileEdit(it)) },
                    onDefaultPlace = vm::onDefaultPlace,
                    onOpenReminders = { if (entry.isResumed()) navController.navigate(Route.Reminders) },
                    groupLine = hiltViewModel<GroupGlanceViewModel>().glance.collectAsStateWithLifecycle().value?.let { glanceText(it) },
                    onOpenGroup = { if (entry.isResumed()) navController.navigate(Route.Group) },
                    onSignOut = vm::requestSignOut,
                    onConfirmSignOut = vm::confirmSignOut,
                    onDismissSignOut = vm::dismissSignOut,
                )
            }
            composable<Route.ProfileEdit> { entry ->
                val route = entry.toRoute<Route.ProfileEdit>()
                // Saving runs in the Profile tab's ViewModel so it outlives this screen.
                val parent = remember(entry) { navController.getBackStackEntry(Route.Profile) }
                val vm = hiltViewModel<ProfileViewModel>(parent)
                ProfileEditScreen(
                    section = route.section,
                    profile = vm.uiState.collectAsStateWithLifecycle().value.profile,
                    onSave = { vm.saveSection(it); navController.popBackStack() },
                    onCancel = { navController.popBackStack() },
                )
            }
        }
    }

    checkInVm.draft.collectAsStateWithLifecycle().value?.let { draft ->
        CheckInSheet(
            draft = draft,
            onDate = checkInVm::onDate,
            onValue = checkInVm::onValue,
            onShowMore = checkInVm::onShowMore,
            onSave = checkInVm::save,
            onDismiss = checkInVm::dismiss,
        )
    }

    // Shown before it starts: what the short session keeps and leaves out.
    val express = today.plan?.express.takeIf { StartOption.EXPRESS in startOptions }
    // Right after a rotation the current screen is not known yet: nothing closes then.
    val screenKnown = currentDestination != null
    LaunchedEffect(express == null, barShown, today.loading, screenKnown) {
        if (screenKnown && !today.loading && (express == null || !barShown)) expressOpen = false
    }
    if (expressOpen && barShown && express != null) {
        ExpressSheet(
            preview = express,
            onStart = {
                if (canNavigate()) {
                    expressOpen = false
                    todayVm.startExpress(toWorkout)
                }
            },
            onDismiss = { expressOpen = false },
        )
    }

    // Closed once nothing is left to choose (a session started elsewhere, or the bar is gone).
    val sheetShown = startSheetOpen && barShown && startOptions.isNotEmpty() && StartOption.RESUME !in startOptions
    LaunchedEffect(sheetShown, screenKnown) { if (screenKnown && !sheetShown) startSheetOpen = false }
    if (sheetShown) {
        StartSheet(
            options = startOptions,
            dayName = today.plan?.let { PlanLabels.dayName(it.dayIndex, it.dayName).text() },
            checkingPlan = today.checkingPlan,
            place = today.place,
            onPlace = todayVm::selectPlace,
            onPick = { option ->
                if (canNavigate()) {
                    startSheetOpen = false
                    when (option) {
                        StartOption.PLANNED_TODAY, StartOption.PLANNED_NEXT -> todayVm.startPlanned(toWorkout)
                        StartOption.EXPRESS -> expressOpen = true
                        StartOption.FREE -> todayVm.start(toWorkout)
                        StartOption.GET_PLAN -> getPlan()
                        StartOption.RESUME -> today.active?.let { toWorkout(it.id) }
                    }
                }
            },
            onDismiss = { startSheetOpen = false },
        )
    }
}

/** The exercise library as a sub-screen: a back arrow and the full height. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScaffold(onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.exercises_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
        content = content,
    )
}

// Ignores a second tap on a screen that is already leaving.
private fun NavBackStackEntry.isResumed() = lifecycle.currentState == Lifecycle.State.RESUMED

/** A form or a plan being built is open, maybe under another screen: leaving it would lose the work. */
private fun NavController.hasOpenForm(): Boolean =
    has<Route.AddMachine>() || has<Route.AddPastSession>() || has<Route.ProfileEdit>() ||
        has<Route.GymEquipment>() || has<Route.PlanReview>()

private inline fun <reified T : Any> NavController.has(): Boolean = try {
    getBackStackEntry<T>()
    true
} catch (_: IllegalArgumentException) {
    false
}
