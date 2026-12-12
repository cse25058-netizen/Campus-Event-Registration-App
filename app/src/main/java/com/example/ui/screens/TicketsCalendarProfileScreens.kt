package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.AppPreferences
import com.example.core.QrCodeUtils
import com.example.core.ThemeMode
import com.example.model.Announcement
import com.example.model.AppNotification
import com.example.model.CampusEvent
import com.example.model.EventCategory
import com.example.model.Registration
import com.example.model.RegistrationStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.components.CampusBackTopBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FeedbackDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.UiStateRenderer
import com.example.ui.components.formatDateTime
import com.example.ui.components.formatShortDate
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RoyalBlue500

@Composable
fun MyRegistrationsScreen(
    registrationsState: UiState<List<Registration>>,
    onOpenQrTicket: (String) -> Unit,
    onOpenEventDetails: (String) -> Unit,
    onCancelRegistration: (Registration) -> Unit,
    onSubmitFeedback: (Registration, Int, String) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var feedbackTarget by remember { mutableStateOf<Registration?>(null) }
    val tabs = listOf("Upcoming", "Past", "Cancelled")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(top = 12.dp)
        ) {
            Text(
                text = "My Registrations & Passes",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                UiStateRenderer(state = registrationsState) { list ->
                    val now = System.currentTimeMillis()
                    val filtered = when (selectedTab) {
                        0 -> list.filter {
                            it.status in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.PENDING.key) &&
                                it.eventStartMillis >= now - 3_600_000L
                        }
                        1 -> list.filter {
                            it.status == RegistrationStatus.ATTENDED.key ||
                                (it.status == RegistrationStatus.CONFIRMED.key && it.eventStartMillis < now - 3_600_000L)
                        }
                        else -> list.filter {
                            it.status in listOf(RegistrationStatus.CANCELLED.key, RegistrationStatus.REJECTED.key)
                        }
                    }

                    if (filtered.isEmpty()) {
                        EmptyStateCard(
                            title = "No ${tabs[selectedTab].lowercase()} registrations",
                            subtitle = "Your event tickets, check-in status, and downloadable confirmations live here."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            filtered.forEach { reg ->
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                    modifier = Modifier.testTag("registration_card_${reg.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(reg.registrationCode, style = MonoCodeStyle, color = MaterialTheme.colorScheme.primary)
                                            StatusPill(
                                                label = reg.parsedStatus.label,
                                                containerColor = when (reg.parsedStatus) {
                                                    RegistrationStatus.CONFIRMED, RegistrationStatus.ATTENDED -> EmeraldContainer
                                                    RegistrationStatus.CANCELLED, RegistrationStatus.REJECTED -> MaterialTheme.colorScheme.errorContainer
                                                    RegistrationStatus.PENDING -> MaterialTheme.colorScheme.secondaryContainer
                                                },
                                                contentColor = when (reg.parsedStatus) {
                                                    RegistrationStatus.CONFIRMED, RegistrationStatus.ATTENDED -> EmeraldSuccess
                                                    RegistrationStatus.CANCELLED, RegistrationStatus.REJECTED -> MaterialTheme.colorScheme.onErrorContainer
                                                    RegistrationStatus.PENDING -> MaterialTheme.colorScheme.onSecondaryContainer
                                                }
                                            )
                                        }
                                        Text(reg.eventTitle, style = MaterialTheme.typography.titleLarge)
                                        Text(
                                            "${formatDateTime(reg.eventStartMillis)} • ${reg.eventVenue}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (reg.status in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.ATTENDED.key)) {
                                                Button(
                                                    onClick = { onOpenQrTicket(reg.id) },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("QR Ticket")
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { onOpenEventDetails(reg.eventId) },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Event Info")
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    QrCodeUtils.shareTicketPass(
                                                        context = context,
                                                        title = reg.eventTitle,
                                                        registrationCode = reg.registrationCode,
                                                        studentName = reg.studentName,
                                                        venue = reg.eventVenue,
                                                        dateText = formatDateTime(reg.eventStartMillis),
                                                        qrContent = "CCAI|${reg.id}|${reg.qrToken}"
                                                    )
                                                }
                                            ) {
                                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Download / Share")
                                            }

                                            if (reg.status in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.PENDING.key) && !reg.checkedIn) {
                                                TextButton(onClick = { onCancelRegistration(reg) }) {
                                                    Text("Cancel Seat", color = MaterialTheme.colorScheme.error)
                                                }
                                            } else if (reg.status in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.ATTENDED.key) && reg.feedbackRating == 0L) {
                                                TextButton(onClick = { feedbackTarget = reg }) {
                                                    Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Rate Event")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    feedbackTarget?.let { target ->
        FeedbackDialog(
            eventTitle = target.eventTitle,
            onDismiss = { feedbackTarget = null },
            onSubmit = { rating, comment ->
                onSubmitFeedback(target, rating, comment)
                feedbackTarget = null
            }
        )
    }
}

@Composable
fun QrTicketScreen(
    registration: Registration?,
    onToast: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    Scaffold(
        topBar = { CampusBackTopBar(title = "QR Event Ticket", onBack = onBack) }
    ) { padding ->
        if (registration == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateCard(title = "Ticket unavailable", subtitle = "Could not locate this registration record.")
            }
            return@Scaffold
        }

        val qrPayload = "CCAI|${registration.id}|${registration.qrToken}"
        val qrBitmap = remember(qrPayload) { QrCodeUtils.generateQrImageBitmap(qrPayload, 560) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("CAMPUS CONNECT AI", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        StatusPill(
                            label = if (registration.checkedIn) "CHECKED IN" else registration.parsedStatus.label.uppercase(),
                            containerColor = if (registration.checkedIn) EmeraldContainer else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (registration.checkedIn) EmeraldSuccess else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Text(registration.eventTitle, style = MaterialTheme.typography.headlineMedium)
                    Text("${formatDateTime(registration.eventStartMillis)} • ${registration.eventVenue}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 2.dp
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "QR Ticket for ${registration.registrationCode}",
                                modifier = Modifier
                                    .size(230.dp)
                                    .padding(12.dp)
                                    .testTag("qr_ticket_image")
                            )
                        }
                    }

                    Text(registration.registrationCode, style = MonoCodeStyle, color = RoyalBlue500)
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("ATTENDEE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(registration.studentName, style = MaterialTheme.typography.titleSmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("STUDENT ID", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(registration.studentId, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    if (registration.checkedIn && registration.checkedInMillis > 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                            Text(
                                "Checked in at ${formatDateTime(registration.checkedInMillis)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldSuccess
                            )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        QrCodeUtils.saveTicketImageToDownloads(context, qrPayload, registration.registrationCode)
                            .onSuccess { onToast("QR Ticket saved locally (${registration.registrationCode}.png)") }
                            .onFailure { onToast("Could not save ticket image.") }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Ticket")
                }
                OutlinedButton(
                    onClick = {
                        QrCodeUtils.shareTicketPass(
                            context = context,
                            title = registration.eventTitle,
                            registrationCode = registration.registrationCode,
                            studentName = registration.studentName,
                            venue = registration.eventVenue,
                            dateText = formatDateTime(registration.eventStartMillis),
                            qrContent = qrPayload
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Pass")
                }
            }
        }
    }
}

@Composable
fun EventCalendarScreen(
    eventsState: UiState<List<CampusEvent>>,
    onOpenEventDetails: (String) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = { CampusBackTopBar(title = "Campus Event Calendar", onBack = onBack) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                UiStateRenderer(state = eventsState) { events ->
                    val grouped = events
                        .sortedBy { it.startTimeMillis }
                        .groupBy { formatShortDate(it.startTimeMillis) }
                    if (grouped.isEmpty()) {
                        EmptyStateCard(title = "Calendar is clear", subtitle = "Scheduled campus events will appear chronologically.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            grouped.forEach { (dateHeader, dayEvents) ->
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text(dateHeader, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    dayEvents.forEach { evt ->
                                        Card(
                                            onClick = { onOpenEventDetails(evt.id) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(evt.title, style = MaterialTheme.typography.titleSmall)
                                                    Text("${evt.venue} • ${evt.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                StatusPill(
                                                    label = "${evt.availableSeats} left",
                                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationsAndAnnouncementsScreen(
    notificationsState: UiState<List<AppNotification>>,
    announcementsState: UiState<List<Announcement>>,
    onMarkRead: (String) -> Unit,
    onOpenEventDetails: (String) -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        topBar = { CampusBackTopBar(title = "Alerts & Announcements", onBack = onBack) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Notifications") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Announcements") })
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    item {
                        UiStateRenderer(state = notificationsState) { items ->
                            if (items.isEmpty()) {
                                EmptyStateCard(
                                    title = "All caught up",
                                    subtitle = "Registration confirmations, reminders, and check-ins appear here.",
                                    icon = Icons.Filled.Notifications
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items.forEach { n ->
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (!n.read) onMarkRead(n.id)
                                                    if (n.eventId.isNotBlank()) onOpenEventDetails(n.eventId)
                                                },
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (n.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            )
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(n.title, style = MaterialTheme.typography.titleSmall)
                                                    if (!n.read) {
                                                        StatusPill("NEW", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                                                    }
                                                }
                                                Text(n.message, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item {
                        UiStateRenderer(state = announcementsState) { items ->
                            if (items.isEmpty()) {
                                EmptyStateCard(
                                    title = "No announcements yet",
                                    subtitle = "Official campus broadcasts from organizers and admins appear here.",
                                    icon = Icons.Filled.Campaign
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items.forEach { ann ->
                                        Card(modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(ann.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                                    StatusPill(
                                                        label = ann.priority.uppercase(),
                                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                }
                                                Text(ann.message, style = MaterialTheme.typography.bodyMedium)
                                                Text("Posted by ${ann.authorName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileAndSettingsScreen(
    userProfile: UserProfile?,
    role: UserRole,
    preferences: AppPreferences,
    isBusy: Boolean,
    onSaveProfile: (UserProfile) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReminders: (Boolean) -> Unit,
    onSetAiDigest: (Boolean) -> Unit,
    onOpenConsole: () -> Unit,
    onSignOut: () -> Unit
) {
    var fullName by rememberSaveable(userProfile?.fullName) { mutableStateOf(userProfile?.fullName.orEmpty()) }
    var studentId by rememberSaveable(userProfile?.studentId) { mutableStateOf(userProfile?.studentId.orEmpty()) }
    var department by rememberSaveable(userProfile?.department) { mutableStateOf(userProfile?.department.orEmpty()) }
    var course by rememberSaveable(userProfile?.course) { mutableStateOf(userProfile?.course.orEmpty()) }
    var semester by rememberSaveable(userProfile?.semester) { mutableStateOf(userProfile?.semester.orEmpty()) }
    var collegeName by rememberSaveable(userProfile?.collegeName) { mutableStateOf(userProfile?.collegeName.orEmpty()) }
    var phone by rememberSaveable(userProfile?.phoneNumber) { mutableStateOf(userProfile?.phoneNumber.orEmpty()) }
    var photoUri by rememberSaveable(userProfile?.photoUrl) { mutableStateOf(userProfile?.photoUrl.orEmpty()) }
    var selectedInterests by rememberSaveable(userProfile?.interests) {
        mutableStateOf(userProfile?.interests ?: listOf("Technical", "Workshop"))
    }
    var infoDialogTitle by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker per Play Policy
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            photoUri = uri.toString()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Profile & Settings", style = MaterialTheme.typography.headlineMedium)

        // Avatar + Role header
        Card(shape = MaterialTheme.shapes.large) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (photoUri.isNotBlank()) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = "Profile picture",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Change photo", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(fullName.ifBlank { "Campus User" }, style = MaterialTheme.typography.titleMedium)
                    Text(userProfile?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    StatusPill(
                        label = "Role: ${role.label}",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (role == UserRole.ADMIN || role == UserRole.ORGANIZER) {
            Button(
                onClick = onOpenConsole,
                modifier = Modifier.fillMaxWidth().testTag("profile_open_console_btn")
            ) {
                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (role == UserRole.ADMIN) "Open Admin & Organizer Console" else "Open Organizer Console")
            }
        }

        // Student Profile Fields
        Card(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Student Academic Profile", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = studentId, onValueChange = { studentId = it }, label = { Text("Student ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = department, onValueChange = { department = it }, label = { Text("Department") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = semester, onValueChange = { semester = it }, label = { Text("Semester") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = course, onValueChange = { course = it }, label = { Text("Course / Program") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = collegeName, onValueChange = { collegeName = it }, label = { Text("College / University Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Text("Interests (for AI Recommendations)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventCategory.entries.take(8).forEach { cat ->
                        val selected = cat.label in selectedInterests
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedInterests = if (selected) {
                                    selectedInterests - cat.label
                                } else if (selectedInterests.size < 10) {
                                    selectedInterests + cat.label
                                } else {
                                    selectedInterests
                                }
                            },
                            label = { Text(cat.label) }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (userProfile != null) {
                            onSaveProfile(
                                userProfile.copy(
                                    fullName = fullName,
                                    studentId = studentId,
                                    department = department,
                                    course = course,
                                    semester = semester,
                                    collegeName = collegeName,
                                    phoneNumber = phone,
                                    photoUrl = photoUri.ifBlank { null },
                                    interests = selectedInterests
                                )
                            )
                        }
                    },
                    enabled = !isBusy && userProfile != null,
                    modifier = Modifier.fillMaxWidth().testTag("save_profile_btn")
                ) {
                    Text(if (isBusy) "Saving..." else "Save Profile")
                }
            }
        }

        // Theme & Settings
        Card(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Appearance & Notifications", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Event Deadline Reminders", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = preferences.eventRemindersEnabled, onCheckedChange = onSetReminders)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI Weekly Digest Picks", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = preferences.aiDigestEnabled, onCheckedChange = onSetAiDigest)
                }
            }
        }

        // Legal & Support
        Card(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Campus Info & Support", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { infoDialogTitle = "About Campus Connect AI" }) { Text("About") }
                TextButton(onClick = { infoDialogTitle = "Contact & Support" }) { Text("Contact & Support") }
                TextButton(onClick = { infoDialogTitle = "Privacy Policy" }) { Text("Privacy Policy") }
                TextButton(onClick = { infoDialogTitle = "Terms & Conditions" }) { Text("Terms & Conditions") }
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sign_out_btn")
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Sign Out")
        }
    }

    if (infoDialogTitle != null) {
        AlertDialog(
            onDismissRequest = { infoDialogTitle = null },
            title = { Text(infoDialogTitle.orEmpty()) },
            text = {
                Text(
                    when (infoDialogTitle) {
                        "About Campus Connect AI" -> "Campus Connect AI (Discover. Participate. Connect.) powers university event registration, QR gate passes, and Gemini AI guidance."
                        "Contact & Support" -> "Campus Student Affairs & Tech Desk\nEmail: support@campusconnect.edu\nHours: Mon-Fri 9:00 AM - 6:00 PM"
                        "Privacy Policy" -> "Profile fields and registrations are stored securely in Firebase Firestore with role-based access rules. We never sell student data."
                        else -> "Registrations are subject to event capacity and organizer guidelines. Duplicate check-ins and unauthorized access attempts are blocked."
                    }
                )
            },
            confirmButton = { TextButton(onClick = { infoDialogTitle = null }) { Text("Close") } }
        )
    }
}
