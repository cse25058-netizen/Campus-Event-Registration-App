package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AiRecommendation
import com.example.model.Announcement
import com.example.model.AppNotification
import com.example.model.CampusEvent
import com.example.model.EventStatus
import com.example.model.Registration
import com.example.model.RegistrationStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LiveCountdownText
import com.example.ui.components.StatMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.components.UiStateRenderer
import com.example.ui.components.formatDateTime
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.Cyan500
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoyalBlue500
import com.example.ui.theme.RoyalBlue900
import com.example.ui.theme.Violet500

@Composable
fun StudentDashboardScreen(
    userProfile: UserProfile?,
    role: UserRole,
    eventsState: UiState<List<CampusEvent>>,
    registrationsState: UiState<List<Registration>>,
    announcementsState: UiState<List<Announcement>>,
    notificationsState: UiState<List<AppNotification>>,
    recommendationsState: UiState<List<AiRecommendation>>,
    onRefreshRecommendations: () -> Unit,
    onOpenEvents: () -> Unit,
    onOpenEventDetails: (String) -> Unit,
    onQuickRegister: (String) -> Unit,
    onOpenQrTicket: (String) -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenConsole: () -> Unit,
    onSeedStarterCatalog: () -> Unit
) {
    val events = (eventsState as? UiState.Success)?.data.orEmpty()
    val regs = (registrationsState as? UiState.Success)?.data.orEmpty()
    val announcements = (announcementsState as? UiState.Success)?.data.orEmpty()
    val unreadNotifications = (notificationsState as? UiState.Success)?.data?.count { !it.read } ?: 0

    val now = System.currentTimeMillis()
    val availableCount = events.count { it.parsedStatus == EventStatus.PUBLISHED && it.endTimeMillis >= now }
    val upcomingRegs = regs.filter {
        it.status in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.PENDING.key) &&
            it.eventStartMillis >= now - 3_600_000L
    }.sortedBy { it.eventStartMillis }
    val completedCount = regs.count {
        it.status == RegistrationStatus.ATTENDED.key ||
            (it.status == RegistrationStatus.CONFIRMED.key && it.eventStartMillis < now)
    }
    val pendingCount = regs.count { it.status == RegistrationStatus.PENDING.key }
    val nextRegistered = upcomingRegs.firstOrNull()
    val nextQuickEvent = events.firstOrNull { evt ->
        evt.isRegistrationOpen(now) && regs.none { it.eventId == evt.id && it.status != RegistrationStatus.CANCELLED.key }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Campus Connect AI",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        StatusPill(
                            label = role.label,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Text(
                        text = "Welcome, ${userProfile?.fullName?.substringBefore(" ")?.ifBlank { "Student" } ?: "Student"}",
                        style = MaterialTheme.typography.headlineLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            userProfile?.department?.takeIf { it.isNotBlank() },
                            userProfile?.semester?.takeIf { it.isNotBlank() }?.let { "Sem $it" }
                        ).joinToString(" • ").ifBlank { "Discover. Participate. Connect." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onOpenCalendar,
                        modifier = Modifier.testTag("dashboard_calendar_btn")
                    ) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = "Event Calendar")
                    }
                    Box {
                        IconButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier.testTag("dashboard_notifications_btn")
                        ) {
                            Icon(Icons.Filled.Notifications, contentDescription = "Notifications")
                        }
                        if (unreadNotifications > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = unreadNotifications.coerceAtMost(9).toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Upcoming Event Countdown / Quick Action Hero
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(RoyalBlue900, RoyalBlue500, Violet500)
                            )
                        )
                        .padding(20.dp)
                ) {
                    if (nextRegistered != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = "UPCOMING REGISTERED EVENT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                LiveCountdownText(targetMillis = nextRegistered.eventStartMillis)
                            }
                            Text(
                                text = nextRegistered.eventTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "${formatDateTime(nextRegistered.eventStartMillis)} • ${nextRegistered.eventVenue}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onOpenQrTicket(nextRegistered.id) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = RoyalBlue900
                                    ),
                                    modifier = Modifier.testTag("hero_qr_ticket_btn")
                                ) {
                                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open QR Pass")
                                }
                                OutlinedButton(
                                    onClick = { onOpenEventDetails(nextRegistered.eventId) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text("Details")
                                }
                            }
                        }
                    } else if (nextQuickEvent != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = "NEXT CAMPUS SPOTLIGHT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                LiveCountdownText(targetMillis = nextQuickEvent.startTimeMillis)
                            }
                            Text(
                                text = nextQuickEvent.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "${nextQuickEvent.availableSeats} seats left • ${nextQuickEvent.venue}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onQuickRegister(nextQuickEvent.id) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = RoyalBlue900
                                    ),
                                    modifier = Modifier.testTag("hero_quick_register_btn")
                                ) {
                                    Text("Quick Register")
                                }
                                OutlinedButton(
                                    onClick = onOpenEvents,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text("Browse All")
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Ready for Campus Life?",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "Explore workshops, hackathons, fests, or chat with Campus Connect AI.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onOpenEvents,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = RoyalBlue900
                                    )
                                ) {
                                    Icon(Icons.Filled.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Explore Events")
                                }
                                if (role != UserRole.STUDENT && events.isEmpty()) {
                                    OutlinedButton(
                                        onClick = onSeedStarterCatalog,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                    ) {
                                        Text("Publish Starter Events")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatMetricCard(
                        title = "Available Events",
                        value = availableCount.toString(),
                        icon = Icons.Filled.Event,
                        tint = RoyalBlue500,
                        modifier = Modifier.weight(1f)
                    )
                    StatMetricCard(
                        title = "Upcoming Passes",
                        value = upcomingRegs.size.toString(),
                        icon = Icons.Filled.ConfirmationNumber,
                        tint = Violet500,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatMetricCard(
                        title = "Completed",
                        value = completedCount.toString(),
                        icon = Icons.Filled.CheckCircle,
                        tint = EmeraldSuccess,
                        modifier = Modifier.weight(1f)
                    )
                    StatMetricCard(
                        title = "Pending Approvals",
                        value = pendingCount.toString(),
                        icon = Icons.Filled.HourglassTop,
                        tint = AmberWarning,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Organizer / Admin Quick Switch Banner
        if (role == UserRole.ADMIN || role == UserRole.ORGANIZER) {
            item {
                Card(
                    onClick = onOpenConsole,
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.testTag("open_console_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (role == UserRole.ADMIN) "Admin & Organizer Console" else "Organizer Console",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Manage events, scan QR passes, view analytics & publish announcements.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        FilledTonalButton(onClick = onOpenConsole) {
                            Text("Open")
                        }
                    }
                }
            }
        }

        // Gemini AI Recommended Events
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text("Gemini AI Picks For You", style = MaterialTheme.typography.titleLarge)
                }
                TextButton(
                    onClick = onRefreshRecommendations,
                    modifier = Modifier.testTag("refresh_ai_recs_btn")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Generate")
                }
            }
        }

        item {
            when (recommendationsState) {
                is UiState.Loading -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("Gemini AI is matching events to your department & interests...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                is UiState.Error -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(recommendationsState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            TextButton(onClick = onRefreshRecommendations) { Text("Retry") }
                        }
                    }
                }
                is UiState.Success -> {
                    val recs = recommendationsState.data
                    if (recs.isEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Personalized Recommendations", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Tap Generate to get Gemini AI event picks tailored to your profile.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = onRefreshRecommendations) {
                                    Text("Ask AI")
                                }
                            }
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(recs, key = { it.eventId }) { rec ->
                                val event = events.firstOrNull { it.id == rec.eventId }
                                if (event != null) {
                                    Card(
                                        onClick = { onOpenEventDetails(event.id) },
                                        modifier = Modifier.width(260.dp),
                                        shape = MaterialTheme.shapes.large
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                StatusPill(
                                                    label = "${rec.matchScore}% Match",
                                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                                Text(event.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Text(event.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(rec.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                            Text("Tap to view & register", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Latest Campus Announcements
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Campaign, contentDescription = null, tint = Cyan500)
                    Text("Latest Campus Announcements", style = MaterialTheme.typography.titleLarge)
                }
                TextButton(onClick = onOpenNotifications) { Text("View All") }
            }
        }

        item {
            UiStateRenderer(state = announcementsState) { list ->
                if (list.isEmpty()) {
                    EmptyStateCard(
                        title = "No announcements yet",
                        subtitle = "Campus event updates and venue alerts will appear here."
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        list.take(3).forEach { ann ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { if (ann.eventId.isNotBlank()) onOpenEventDetails(ann.eventId) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(ann.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        StatusPill(
                                            label = ann.priority.uppercase(),
                                            containerColor = if (ann.priority == "urgent") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = if (ann.priority == "urgent") MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Text(ann.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("By ${ann.authorName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // AI Chat Quick CTA
        item {
            Card(
                onClick = onOpenAiAssistant,
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Need help finding an event?", style = MaterialTheme.typography.titleSmall)
                        Text("Chat with Campus Connect AI for schedules, prerequisites & seats.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Chat", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
