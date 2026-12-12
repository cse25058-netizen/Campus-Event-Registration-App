package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.SmartSearchResult
import com.example.model.CampusEvent
import com.example.model.EventCategory
import com.example.model.EventStatus
import com.example.model.Registration
import com.example.model.RegistrationStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.CampusBackTopBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EventCard
import com.example.ui.components.EventPosterImage
import com.example.ui.components.StatusPill
import com.example.ui.components.UiStateRenderer
import com.example.ui.components.formatDateTime
import com.example.ui.components.formatTimeRange
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoCodeStyle

@Composable
fun BrowseEventsScreen(
    eventsState: UiState<List<CampusEvent>>,
    registrations: List<Registration>,
    bookmarks: Set<String>,
    smartSearchState: UiState<SmartSearchResult?>,
    onRunSmartSearch: (String) -> Unit,
    onClearSmartSearch: () -> Unit,
    onToggleBookmark: (String, Boolean) -> Unit,
    onOpenEventDetails: (String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var onlyUpcoming by rememberSaveable { mutableStateOf(true) }
    var onlyFeatured by rememberSaveable { mutableStateOf(false) }
    var onlyBookmarked by rememberSaveable { mutableStateOf(false) }
    var sortByPopularity by rememberSaveable { mutableStateOf(false) }

    val regByEvent = remember(registrations) {
        registrations.associateBy { it.eventId }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Discover Campus Events", style = MaterialTheme.typography.headlineMedium)

            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    if (it.isBlank()) onClearSmartSearch()
                },
                placeholder = { Text("Search events or ask AI (e.g. 'open hackathons')...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = {
                                searchQuery = ""
                                onClearSmartSearch()
                            }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                            TextButton(
                                onClick = { onRunSmartSearch(searchQuery) },
                                modifier = Modifier.testTag("smart_search_ai_btn")
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("AI")
                            }
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("events_search_input")
            )

            // Smart AI Search status
            when (smartSearchState) {
                is UiState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Gemini AI is interpreting your query...", style = MaterialTheme.typography.bodySmall)
                    }
                }
                is UiState.Error -> {
                    Text(smartSearchState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    val res = smartSearchState.data
                    if (res != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "AI: ${res.summary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onClearSmartSearch) { Text("Reset") }
                            }
                        }
                    }
                }
            }

            // Category filter chips
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == "All",
                    onClick = { selectedCategory = "All" },
                    label = { Text("All") }
                )
                EventCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat.label,
                        onClick = { selectedCategory = cat.label },
                        label = { Text(cat.label) }
                    )
                }
            }

            // Secondary filters
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = onlyUpcoming,
                    onClick = { onlyUpcoming = !onlyUpcoming },
                    label = { Text("Upcoming") }
                )
                FilterChip(
                    selected = onlyFeatured,
                    onClick = { onlyFeatured = !onlyFeatured },
                    label = { Text("Featured") }
                )
                FilterChip(
                    selected = onlyBookmarked,
                    onClick = { onlyBookmarked = !onlyBookmarked },
                    label = { Text("Saved (${bookmarks.size})") }
                )
                FilterChip(
                    selected = sortByPopularity,
                    onClick = { sortByPopularity = !sortByPopularity },
                    label = { Text(if (sortByPopularity) "Sort: Popular" else "Sort: Newest") }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                UiStateRenderer(state = eventsState) { allEvents ->
                    val smartIds = (smartSearchState as? UiState.Success)?.data?.matchedEventIds
                    val now = System.currentTimeMillis()
                    val filtered = allEvents.filter { evt ->
                        val matchesCategory = selectedCategory == "All" || evt.category.equals(selectedCategory, ignoreCase = true)
                        val matchesUpcoming = !onlyUpcoming || (evt.endTimeMillis >= now && evt.parsedStatus == EventStatus.PUBLISHED)
                        val matchesFeatured = !onlyFeatured || evt.featured
                        val matchesBookmark = !onlyBookmarked || evt.id in bookmarks
                        val matchesQuery = when {
                            smartIds != null -> evt.id in smartIds
                            searchQuery.isBlank() -> true
                            else -> evt.title.contains(searchQuery, ignoreCase = true) ||
                                evt.description.contains(searchQuery, ignoreCase = true) ||
                                evt.venue.contains(searchQuery, ignoreCase = true) ||
                                evt.organizerName.contains(searchQuery, ignoreCase = true) ||
                                evt.category.contains(searchQuery, ignoreCase = true)
                        }
                        matchesCategory && matchesUpcoming && matchesFeatured && matchesBookmark && matchesQuery
                    }.let { list ->
                        if (sortByPopularity) list.sortedByDescending { it.registeredCount }
                        else list.sortedByDescending { it.createdAt?.toDate()?.time ?: it.startTimeMillis }
                    }

                    if (filtered.isEmpty()) {
                        EmptyStateCard(
                            title = "No matching events",
                            subtitle = "Try clearing filters or ask Gemini AI using the Smart Search button."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            filtered.forEach { event ->
                                val bookmarked = event.id in bookmarks
                                EventCard(
                                    event = event,
                                    registration = regByEvent[event.id],
                                    isBookmarked = bookmarked,
                                    onToggleBookmark = { onToggleBookmark(event.id, bookmarked) },
                                    onClick = { onOpenEventDetails(event.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EventDetailsScreen(
    event: CampusEvent?,
    registration: Registration?,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onRegisterClick: () -> Unit,
    onOpenQrTicket: (String) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            CampusBackTopBar(
                title = "Event Details",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = "Bookmark"
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (event == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateCard(title = "Event not found", subtitle = "This event may have been removed.")
            }
            return@Scaffold
        }

        val isRegistered = registration != null && registration.status != RegistrationStatus.CANCELLED.key
        val progress = if (event.capacity > 0) (event.registeredCount.toFloat() / event.capacity).coerceIn(0f, 1f) else 0f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                EventPosterImage(
                    posterKey = event.posterKey,
                    contentDescription = event.title,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        label = event.category,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (event.featured) {
                        StatusPill(label = "Featured", containerColor = AmberWarning, contentColor = Color.White)
                    }
                    if (event.ratingCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Star, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = String.format("%.1f (%d)", event.averageRating, event.ratingCount),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                Text(event.title, style = MaterialTheme.typography.headlineMedium)

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DetailInfoRow(Icons.Filled.CalendarToday, "Schedule", "${formatDateTime(event.startTimeMillis)} (${formatTimeRange(event.startTimeMillis, event.endTimeMillis)})")
                        DetailInfoRow(Icons.Filled.LocationOn, "Venue", event.venue)
                        DetailInfoRow(Icons.Filled.Person, "Organizer", event.organizerName)
                        DetailInfoRow(Icons.Filled.Schedule, "Registration Deadline", formatDateTime(event.registrationDeadlineMillis))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Seat Availability", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${event.availableSeats} / ${event.capacity} seats remaining",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (event.availableSeats > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }

                HorizontalDivider()

                Text("About this Event", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (event.customQuestion.isNotBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Registration Prompt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(event.customQuestion, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                if (isRegistered) {
                    Card(colors = CardDefaults.cardColors(containerColor = EmeraldContainer)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("You are registered (${registration.parsedStatus.label})", style = MaterialTheme.typography.titleSmall, color = EmeraldSuccess)
                                Text("Code: ${registration.registrationCode}", style = MonoCodeStyle, color = EmeraldSuccess)
                            }
                            Button(onClick = { onOpenQrTicket(registration.id) }) {
                                Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("QR Ticket")
                            }
                        }
                    }
                } else {
                    val canRegister = event.isRegistrationOpen()
                    Button(
                        onClick = onRegisterClick,
                        enabled = canRegister,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("register_now_button")
                    ) {
                        Text(
                            when {
                                event.isFull -> "Event Full"
                                System.currentTimeMillis() > event.registrationDeadlineMillis -> "Deadline Passed"
                                event.parsedStatus != EventStatus.PUBLISHED -> "Registrations Closed"
                                event.approvalRequired -> "Apply for Seat"
                                else -> "Register Now"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun EventRegistrationScreen(
    event: CampusEvent?,
    userProfile: UserProfile?,
    isBusy: Boolean,
    onSubmit: (name: String, email: String, studentId: String, department: String, phone: String, customAnswer: String) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = { CampusBackTopBar(title = "Event Registration", onBack = onBack) }
    ) { padding ->
        if (event == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Event unavailable")
            }
            return@Scaffold
        }

        var fullName by rememberSaveable(userProfile?.fullName) { mutableStateOf(userProfile?.fullName.orEmpty()) }
        var email by rememberSaveable(userProfile?.email) { mutableStateOf(userProfile?.email.orEmpty()) }
        var studentId by rememberSaveable(userProfile?.studentId) { mutableStateOf(userProfile?.studentId.orEmpty()) }
        var department by rememberSaveable(userProfile?.department) { mutableStateOf(userProfile?.department.orEmpty()) }
        var phone by rememberSaveable(userProfile?.phoneNumber) { mutableStateOf(userProfile?.phoneNumber.orEmpty()) }
        var customAnswer by rememberSaveable { mutableStateOf("") }
        var validationError by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(event.title, style = MaterialTheme.typography.titleMedium)
                    Text("${formatDateTime(event.startTimeMillis)} • ${event.venue}", style = MaterialTheme.typography.bodySmall)
                }
            }

            if (validationError != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        text = validationError.orEmpty(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text("Student Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_name_input")
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Student Email *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_email_input")
            )
            OutlinedTextField(
                value = studentId,
                onValueChange = { studentId = it },
                label = { Text("Student ID / Roll No *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_student_id_input")
            )
            OutlinedTextField(
                value = department,
                onValueChange = { department = it },
                label = { Text("Department *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_department_input")
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone Number *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_phone_input")
            )
            if (event.customQuestion.isNotBlank()) {
                OutlinedTextField(
                    value = customAnswer,
                    onValueChange = { customAnswer = it },
                    label = { Text(event.customQuestion) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("reg_custom_input")
                )
            }

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = {
                    validationError = when {
                        fullName.isBlank() -> "Please enter your full name."
                        !email.contains("@") -> "Please enter a valid email address."
                        studentId.isBlank() -> "Please enter your student ID."
                        department.isBlank() -> "Please enter your department."
                        phone.trim().length < 5 -> "Please enter a valid phone number."
                        else -> null
                    }
                    if (validationError == null) {
                        onSubmit(fullName, email, studentId, department, phone, customAnswer)
                    }
                },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_registration_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("Confirm Registration")
                }
            }
        }
    }
}

@Composable
fun RegistrationConfirmationScreen(
    registration: Registration?,
    onOpenQrTicket: (String) -> Unit,
    onGoToMyRegistrations: () -> Unit,
    onBackHome: () -> Unit
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Confirmed",
                tint = EmeraldSuccess,
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (registration?.status == RegistrationStatus.PENDING.key) "Application Submitted!" else "Registration Confirmed!",
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = registration?.eventTitle ?: "Campus Event",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))

            if (registration != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Unique Registration ID", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(registration.registrationCode, style = MonoCodeStyle, color = MaterialTheme.colorScheme.primary)
                        HorizontalDivider()
                        Text("Attendee: ${registration.studentName} (${registration.studentId})", style = MaterialTheme.typography.bodyMedium)
                        Text("Venue: ${registration.eventVenue}", style = MaterialTheme.typography.bodyMedium)
                        Text("Date: ${formatDateTime(registration.eventStartMillis)}", style = MaterialTheme.typography.bodyMedium)
                        Text("Status: ${registration.parsedStatus.label}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { onOpenQrTicket(registration.id) },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("confirmation_open_qr_btn")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("View & Download QR Ticket")
                }
                Spacer(Modifier.height(10.dp))
            }

            OutlinedButton(
                onClick = onGoToMyRegistrations,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Go to My Registrations")
            }
            TextButton(onClick = onBackHome) {
                Text("Back to Dashboard")
            }
        }
    }
}
