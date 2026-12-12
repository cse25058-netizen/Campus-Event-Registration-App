package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.core.AppPreferences
import com.example.core.ThemeMode
import com.example.data.AiRepository
import com.example.data.CampusRepository
import com.example.data.signOutUser
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AuthLandingScreen
import com.example.ui.screens.BrowseEventsScreen
import com.example.ui.screens.EventCalendarScreen
import com.example.ui.screens.EventDetailsScreen
import com.example.ui.screens.EventRegistrationScreen
import com.example.ui.screens.MyRegistrationsScreen
import com.example.ui.screens.NotificationsAndAnnouncementsScreen
import com.example.ui.screens.OrganizerAdminConsoleScreen
import com.example.ui.screens.ProfileAndSettingsScreen
import com.example.ui.screens.QrTicketScreen
import com.example.ui.screens.RegistrationConfirmationScreen
import com.example.ui.screens.StudentDashboardScreen
import com.example.ui.screens.SuspendedAccountScreen
import com.example.viewmodel.CampusViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object Routes {
    const val DASHBOARD = "dashboard"
    const val EVENTS = "events"
    const val REGISTRATIONS = "registrations"
    const val ASSISTANT = "assistant"
    const val PROFILE = "profile"
    const val EVENT_DETAILS = "event_details/{eventId}"
    const val EVENT_REGISTER = "event_register/{eventId}"
    const val REGISTRATION_CONFIRM = "registration_confirm/{regId}"
    const val QR_TICKET = "qr_ticket/{regId}"
    const val CALENDAR = "calendar"
    const val NOTIFICATIONS = "notifications"
    const val CONSOLE = "console"

    fun eventDetails(eventId: String) = "event_details/$eventId"
    fun eventRegister(eventId: String) = "event_register/$eventId"
    fun registrationConfirm(regId: String) = "registration_confirm/$regId"
    fun qrTicket(regId: String) = "qr_ticket/$regId"
}

private data class NavTab(
    val route: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@Composable
fun CampusConnectRoot(
    preferences: AppPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReminders: (Boolean) -> Unit,
    onSetAiDigest: (Boolean) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthLandingScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedShell(
                currentUserId = user.uid,
                preferences = preferences,
                onSetThemeMode = onSetThemeMode,
                onSetReminders = onSetReminders,
                onSetAiDigest = onSetAiDigest
            )
        }
    }
}

@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    preferences: AppPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReminders: (Boolean) -> Unit,
    onSetAiDigest: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: CampusViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                CampusViewModel(
                    repository = CampusRepository(db),
                    aiRepository = AiRepository(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val userProfile = (profileState as? UiState.Success)?.data
    val role by viewModel.effectiveRole.collectAsStateWithLifecycle()

    if (userProfile?.suspended == true) {
        SuspendedAccountScreen(
            email = userProfile.email,
            onSignOut = { signOutUser(credentialManager, scope) }
        )
        return
    }

    val eventsState by viewModel.eventsState.collectAsStateWithLifecycle()
    val studentRegsState by viewModel.studentRegistrationsState.collectAsStateWithLifecycle()
    val managedRegsState by viewModel.managedRegistrationsState.collectAsStateWithLifecycle()
    val attendanceState by viewModel.managedAttendanceState.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val announcementsState by viewModel.announcementsState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarksState.collectAsStateWithLifecycle()
    val recommendationsState by viewModel.recommendationsState.collectAsStateWithLifecycle()
    val smartSearchState by viewModel.smartSearchState.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatStreamingText by viewModel.chatStreamingText.collectAsStateWithLifecycle()
    val isChatSending by viewModel.isChatSending.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val actionBusy by viewModel.actionBusy.collectAsStateWithLifecycle()
    val aiWriterLoading by viewModel.aiWriterLoading.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val tabs = remember {
        listOf(
            NavTab(Routes.DASHBOARD, "Home", Icons.Filled.Dashboard),
            NavTab(Routes.EVENTS, "Explore", Icons.Filled.Explore),
            NavTab(Routes.REGISTRATIONS, "Passes", Icons.Filled.ConfirmationNumber),
            NavTab(Routes.ASSISTANT, "AI Chat", Icons.Filled.AutoAwesome),
            NavTab(Routes.PROFILE, "Profile", Icons.Filled.Person)
        )
    }
    val showTopLevelNav = currentRoute in tabs.map { it.route }
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 720

    val eventsList = (eventsState as? UiState.Success)?.data.orEmpty()
    val studentRegsList = (studentRegsState as? UiState.Success)?.data.orEmpty()

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showTopLevelNav && !isWideScreen) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTopTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (showTopLevelNav && isWideScreen) {
                NavigationRail {
                    tabs.forEach { tab ->
                        NavigationRailItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTopTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.DASHBOARD,
                    modifier = Modifier.widthIn(max = 960.dp).fillMaxSize()
                ) {
                    composable(Routes.DASHBOARD) {
                        StudentDashboardScreen(
                            userProfile = userProfile,
                            role = role,
                            eventsState = eventsState,
                            registrationsState = studentRegsState,
                            announcementsState = announcementsState,
                            notificationsState = notificationsState,
                            recommendationsState = recommendationsState,
                            onRefreshRecommendations = { viewModel.refreshAiRecommendations() },
                            onOpenEvents = { navigateTopTab(Routes.EVENTS) },
                            onOpenEventDetails = { eventId -> navController.navigate(Routes.eventDetails(eventId)) },
                            onQuickRegister = { eventId -> navController.navigate(Routes.eventRegister(eventId)) },
                            onOpenQrTicket = { regId -> navController.navigate(Routes.qrTicket(regId)) },
                            onOpenCalendar = { navController.navigate(Routes.CALENDAR) },
                            onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                            onOpenAiAssistant = { navigateTopTab(Routes.ASSISTANT) },
                            onOpenConsole = { navController.navigate(Routes.CONSOLE) },
                            onSeedStarterCatalog = { viewModel.seedStarterCampusCatalog() }
                        )
                    }

                    composable(Routes.EVENTS) {
                        BrowseEventsScreen(
                            eventsState = eventsState,
                            registrations = studentRegsList,
                            bookmarks = bookmarks,
                            smartSearchState = smartSearchState,
                            onRunSmartSearch = { viewModel.runSmartSearch(it) },
                            onClearSmartSearch = { viewModel.clearSmartSearch() },
                            onToggleBookmark = { id, curr -> viewModel.toggleBookmark(id, curr) },
                            onOpenEventDetails = { id -> navController.navigate(Routes.eventDetails(id)) }
                        )
                    }

                    composable(Routes.REGISTRATIONS) {
                        MyRegistrationsScreen(
                            registrationsState = studentRegsState,
                            onOpenQrTicket = { regId -> navController.navigate(Routes.qrTicket(regId)) },
                            onOpenEventDetails = { eventId -> navController.navigate(Routes.eventDetails(eventId)) },
                            onCancelRegistration = { viewModel.cancelRegistration(it) },
                            onSubmitFeedback = { reg, rating, comment ->
                                viewModel.submitFeedback(reg, rating, comment)
                            }
                        )
                    }

                    composable(Routes.ASSISTANT) {
                        AiAssistantScreen(
                            messages = chatMessages,
                            streamingText = chatStreamingText,
                            isSending = isChatSending,
                            errorMessage = chatError,
                            onSendMessage = { viewModel.sendAssistantMessage(it) }
                        )
                    }

                    composable(Routes.PROFILE) {
                        ProfileAndSettingsScreen(
                            userProfile = userProfile,
                            role = role,
                            preferences = preferences,
                            isBusy = actionBusy,
                            onSaveProfile = { viewModel.updateProfile(it) },
                            onSetThemeMode = onSetThemeMode,
                            onSetReminders = onSetReminders,
                            onSetAiDigest = onSetAiDigest,
                            onOpenConsole = { navController.navigate(Routes.CONSOLE) },
                            onSignOut = { signOutUser(credentialManager, scope) }
                        )
                    }

                    composable(
                        route = Routes.EVENT_DETAILS,
                        arguments = listOf(navArgument("eventId") { type = NavType.StringType })
                    ) { entry ->
                        val eventId = entry.arguments?.getString("eventId").orEmpty()
                        val event = eventsList.firstOrNull { it.id == eventId }
                        val reg = studentRegsList.firstOrNull { it.eventId == eventId }
                        val bookmarked = eventId in bookmarks
                        EventDetailsScreen(
                            event = event,
                            registration = reg,
                            isBookmarked = bookmarked,
                            onToggleBookmark = { viewModel.toggleBookmark(eventId, bookmarked) },
                            onRegisterClick = { navController.navigate(Routes.eventRegister(eventId)) },
                            onOpenQrTicket = { regId -> navController.navigate(Routes.qrTicket(regId)) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = Routes.EVENT_REGISTER,
                        arguments = listOf(navArgument("eventId") { type = NavType.StringType })
                    ) { entry ->
                        val eventId = entry.arguments?.getString("eventId").orEmpty()
                        val event = eventsList.firstOrNull { it.id == eventId }
                        EventRegistrationScreen(
                            event = event,
                            userProfile = userProfile,
                            isBusy = actionBusy,
                            onSubmit = { name, email, sid, dept, phone, answer ->
                                viewModel.registerForEvent(
                                    eventId = eventId,
                                    studentName = name,
                                    studentEmail = email,
                                    studentId = sid,
                                    department = dept,
                                    phoneNumber = phone,
                                    customAnswer = answer,
                                    onSuccess = { reg ->
                                        navController.navigate(Routes.registrationConfirm(reg.id)) {
                                            popUpTo(Routes.eventDetails(eventId))
                                        }
                                    },
                                    onError = {}
                                )
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = Routes.REGISTRATION_CONFIRM,
                        arguments = listOf(navArgument("regId") { type = NavType.StringType })
                    ) { entry ->
                        val regId = entry.arguments?.getString("regId").orEmpty()
                        val reg = studentRegsList.firstOrNull { it.id == regId }
                        RegistrationConfirmationScreen(
                            registration = reg,
                            onOpenQrTicket = { navController.navigate(Routes.qrTicket(it)) },
                            onGoToMyRegistrations = {
                                navController.popBackStack(Routes.DASHBOARD, false)
                                navigateTopTab(Routes.REGISTRATIONS)
                            },
                            onBackHome = { navController.popBackStack(Routes.DASHBOARD, false) }
                        )
                    }

                    composable(
                        route = Routes.QR_TICKET,
                        arguments = listOf(navArgument("regId") { type = NavType.StringType })
                    ) { entry ->
                        val regId = entry.arguments?.getString("regId").orEmpty()
                        val reg = studentRegsList.firstOrNull { it.id == regId }
                        QrTicketScreen(
                            registration = reg,
                            onToast = { viewModel.showToast(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.CALENDAR) {
                        EventCalendarScreen(
                            eventsState = eventsState,
                            onOpenEventDetails = { id -> navController.navigate(Routes.eventDetails(id)) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.NOTIFICATIONS) {
                        NotificationsAndAnnouncementsScreen(
                            notificationsState = notificationsState,
                            announcementsState = announcementsState,
                            onMarkRead = { viewModel.markNotificationRead(it) },
                            onOpenEventDetails = { id -> navController.navigate(Routes.eventDetails(id)) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.CONSOLE) {
                        if (role == UserRole.ADMIN || role == UserRole.ORGANIZER) {
                            OrganizerAdminConsoleScreen(
                                role = role,
                                currentUserId = currentUserId,
                                eventsState = eventsState,
                                registrationsState = managedRegsState,
                                attendanceState = attendanceState,
                                adminUsersState = adminUsersState,
                                announcementsState = announcementsState,
                                isBusy = actionBusy,
                                isAiWriting = aiWriterLoading,
                                onSaveEvent = { evt, isEdit, onDone -> viewModel.saveEvent(evt, isEdit, onDone) },
                                onDeleteEvent = { viewModel.deleteEvent(it) },
                                onDecideRegistration = { reg, approve -> viewModel.decideRegistration(reg, approve) },
                                onVerifyQr = { input, onRes -> viewModel.verifyQrTicket(input, onRes) },
                                onPublishAnnouncement = { t, m, eid, et, p, onDone ->
                                    viewModel.publishAnnouncement(t, m, eid, et, p, onDone)
                                },
                                onGenerateDescription = { t, c, v, o, onPartial ->
                                    viewModel.generateEventDescription(t, c, v, o, onPartial)
                                },
                                onGenerateAnnouncement = { topic, et, p, onPartial ->
                                    viewModel.generateAnnouncementCopy(topic, et, p, onPartial)
                                },
                                onToggleSuspension = { uid, susp -> viewModel.toggleStudentSuspension(uid, susp) },
                                onToggleOrganizer = { u, makeOrg -> viewModel.toggleOrganizerRole(u, makeOrg) },
                                onSeedStarterCatalog = { viewModel.seedStarterCampusCatalog() },
                                onBuildCsv = { viewModel.buildCsvExport() },
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        }
                    }
                }
            }
        }
    }
}
