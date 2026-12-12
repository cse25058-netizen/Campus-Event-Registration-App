package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.QrCodeUtils
import com.example.model.Announcement
import com.example.model.AttendanceRecord
import com.example.model.CampusEvent
import com.example.model.EventCategory
import com.example.model.EventStatus
import com.example.model.Registration
import com.example.model.RegistrationStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.components.CampusBackTopBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.components.UiStateRenderer
import com.example.ui.components.formatDateTime
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RoyalBlue500
import com.example.ui.theme.Violet500
import java.util.concurrent.Executors

@Composable
fun OrganizerAdminConsoleScreen(
    role: UserRole,
    currentUserId: String,
    eventsState: UiState<List<CampusEvent>>,
    registrationsState: UiState<List<Registration>>,
    attendanceState: UiState<List<AttendanceRecord>>,
    adminUsersState: UiState<List<UserProfile>>,
    announcementsState: UiState<List<Announcement>>,
    isBusy: Boolean,
    isAiWriting: Boolean,
    onSaveEvent: (CampusEvent, Boolean, (Boolean) -> Unit) -> Unit,
    onDeleteEvent: (String) -> Unit,
    onDecideRegistration: (Registration, Boolean) -> Unit,
    onVerifyQr: (String, (Result<Registration>) -> Unit) -> Unit,
    onPublishAnnouncement: (String, String, String, String, String, (Boolean) -> Unit) -> Unit,
    onGenerateDescription: (String, String, String, String, (String) -> Unit) -> Unit,
    onGenerateAnnouncement: (String, String, String, (String) -> Unit) -> Unit,
    onToggleSuspension: (String, Boolean) -> Unit,
    onToggleOrganizer: (UserProfile, Boolean) -> Unit,
    onSeedStarterCatalog: () -> Unit,
    onBuildCsv: () -> String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isAdmin = role == UserRole.ADMIN
    val tabs = if (isAdmin) {
        listOf("Analytics", "Events", "QR Scan", "Registrations", "Announcements", "Students")
    } else {
        listOf("Analytics", "Events", "QR Scan", "Registrations", "Announcements")
    }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingEvent by remember { mutableStateOf<CampusEvent?>(null) }
    var showCreateEventDialog by remember { mutableStateOf(false) }

    val events = (eventsState as? UiState.Success)?.data.orEmpty()
    val managedEvents = if (isAdmin) events else events.filter { it.organizerId == currentUserId }
    val regs = (registrationsState as? UiState.Success)?.data.orEmpty()
    val attendance = (attendanceState as? UiState.Success)?.data.orEmpty()
    val users = (adminUsersState as? UiState.Success)?.data.orEmpty()

    Scaffold(
        topBar = {
            CampusBackTopBar(
                title = if (isAdmin) "Admin & Organizer Console" else "Organizer Console",
                onBack = onBack,
                actions = {
                    if (selectedTab == 3 && regs.isNotEmpty()) {
                        IconButton(
                            onClick = { QrCodeUtils.exportCsvShare(context, "CampusConnect_Registrations", onBuildCsv()) },
                            modifier = Modifier.testTag("export_csv_btn")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = "Export CSV")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(
                    onClick = {
                        editingEvent = null
                        showCreateEventDialog = true
                    },
                    modifier = Modifier.testTag("create_event_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Create Event")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(label) }
                    )
                }
            }

            when (selectedTab) {
                0 -> ConsoleAnalyticsTab(
                    isAdmin = isAdmin,
                    events = managedEvents,
                    registrations = regs,
                    attendance = attendance,
                    studentsCount = users.size,
                    onSeedStarterCatalog = onSeedStarterCatalog
                )
                1 -> ConsoleEventsTab(
                    eventsState = eventsState,
                    isAdmin = isAdmin,
                    currentUserId = currentUserId,
                    onEdit = {
                        editingEvent = it
                        showCreateEventDialog = true
                    },
                    onTogglePublish = { evt ->
                        val nextStatus = if (evt.status == EventStatus.PUBLISHED.key) EventStatus.DRAFT.key else EventStatus.PUBLISHED.key
                        onSaveEvent(evt.copy(status = nextStatus), true) {}
                    },
                    onDelete = onDeleteEvent
                )
                2 -> ConsoleQrScannerTab(
                    attendanceState = attendanceState,
                    isBusy = isBusy,
                    onVerifyQr = onVerifyQr
                )
                3 -> ConsoleRegistrationsTab(
                    registrationsState = registrationsState,
                    onApprove = { onDecideRegistration(it, true) },
                    onReject = { onDecideRegistration(it, false) },
                    onExportCsv = { QrCodeUtils.exportCsvShare(context, "CampusConnect_Registrations", onBuildCsv()) }
                )
                4 -> ConsoleAnnouncementsTab(
                    events = managedEvents,
                    announcementsState = announcementsState,
                    isBusy = isBusy,
                    isAiWriting = isAiWriting,
                    onGenerateAnnouncement = onGenerateAnnouncement,
                    onPublishAnnouncement = onPublishAnnouncement
                )
                5 -> if (isAdmin) {
                    ConsoleStudentsTab(
                        usersState = adminUsersState,
                        currentUserId = currentUserId,
                        onToggleSuspension = onToggleSuspension,
                        onToggleOrganizer = onToggleOrganizer
                    )
                }
            }
        }
    }

    if (showCreateEventDialog) {
        EventEditorDialog(
            initialEvent = editingEvent,
            currentUserId = currentUserId,
            isBusy = isBusy,
            isAiWriting = isAiWriting,
            onGenerateDescription = onGenerateDescription,
            onDismiss = { showCreateEventDialog = false },
            onSave = { event, isEdit ->
                onSaveEvent(event, isEdit) { ok ->
                    if (ok) showCreateEventDialog = false
                }
            }
        )
    }
}

@Composable
private fun ConsoleAnalyticsTab(
    isAdmin: Boolean,
    events: List<CampusEvent>,
    registrations: List<Registration>,
    attendance: List<AttendanceRecord>,
    studentsCount: Int,
    onSeedStarterCatalog: () -> Unit
) {
    val now = System.currentTimeMillis()
    val upcoming = events.count { it.endTimeMillis >= now && it.status == EventStatus.PUBLISHED.key }
    val completed = events.count { it.endTimeMillis < now || it.status == EventStatus.COMPLETED.key }
    val activeRegs = registrations.count { it.status in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.ATTENDED.key) }
    val checkInRate = if (activeRegs > 0) ((attendance.size.toFloat() / activeRegs) * 100).toInt() else 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (events.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No campus events yet",
                    subtitle = "Seed 4 realistic campus events & announcement right away or create your own from the Events tab.",
                    icon = Icons.Filled.Analytics,
                    actionLabel = "Publish Starter Events",
                    onAction = onSeedStarterCatalog
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatMetricCard(
                    title = if (isAdmin) "Total Students" else "Managed Events",
                    value = if (isAdmin) studentsCount.toString() else events.size.toString(),
                    icon = if (isAdmin) Icons.Filled.People else Icons.Filled.Event,
                    tint = RoyalBlue500,
                    modifier = Modifier.weight(1f)
                )
                StatMetricCard(
                    title = "Total Registrations",
                    value = registrations.size.toString(),
                    icon = Icons.Filled.CheckCircle,
                    tint = Violet500,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatMetricCard(
                    title = "Upcoming / Completed",
                    value = "$upcoming / $completed",
                    icon = Icons.Filled.Event,
                    tint = AmberWarning,
                    modifier = Modifier.weight(1f)
                )
                StatMetricCard(
                    title = "Check-In Rate",
                    value = "$checkInRate%",
                    icon = Icons.Filled.QrCodeScanner,
                    tint = EmeraldSuccess,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (events.isNotEmpty()) {
            item {
                Text("Event Seat Occupancy & Attendance", style = MaterialTheme.typography.titleMedium)
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    events.forEach { evt ->
                        val ratio = if (evt.capacity > 0) (evt.registeredCount.toFloat() / evt.capacity).coerceIn(0f, 1f) else 0f
                        Card {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(evt.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text("${evt.registeredCount}/${evt.capacity}", style = MonoCodeStyle)
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp))
                                )
                                Text(
                                    "Checked in: ${evt.checkedInCount} • Category: ${evt.category}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun ConsoleEventsTab(
    eventsState: UiState<List<CampusEvent>>,
    isAdmin: Boolean,
    currentUserId: String,
    onEdit: (CampusEvent) -> Unit,
    onTogglePublish: (CampusEvent) -> Unit,
    onDelete: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            UiStateRenderer(state = eventsState) { allEvents ->
                val list = if (isAdmin) allEvents else allEvents.filter { it.organizerId == currentUserId }
                if (list.isEmpty()) {
                    EmptyStateCard(
                        title = "No managed events",
                        subtitle = "Tap + to create a new event with Gemini AI description generation."
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        list.forEach { evt ->
                            Card(shape = MaterialTheme.shapes.large) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StatusPill(
                                            label = evt.parsedStatus.label,
                                            containerColor = if (evt.status == EventStatus.PUBLISHED.key) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = if (evt.status == EventStatus.PUBLISHED.key) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text("${evt.registeredCount}/${evt.capacity} seats", style = MonoCodeStyle)
                                    }
                                    Text(evt.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${formatDateTime(evt.startTimeMillis)} • ${evt.venue}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { onEdit(evt) }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Edit")
                                        }
                                        OutlinedButton(onClick = { onTogglePublish(evt) }, modifier = Modifier.weight(1f)) {
                                            Text(if (evt.status == EventStatus.PUBLISHED.key) "Unpublish" else "Publish")
                                        }
                                        IconButton(onClick = { onDelete(evt.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete event", tint = MaterialTheme.colorScheme.error)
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
private fun ConsoleQrScannerTab(
    attendanceState: UiState<List<AttendanceRecord>>,
    isBusy: Boolean,
    onVerifyQr: (String, (Result<Registration>) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraEnabled by rememberSaveable { mutableStateOf(false) }
    var manualCode by rememberSaveable { mutableStateOf("") }
    var verificationBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var lastScanned by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) cameraEnabled = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(shape = MaterialTheme.shapes.large) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("QR Ticket Verification", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Scan a student's QR pass or enter their Registration Code (e.g. CC-8F4A2B). Duplicate check-ins are blocked automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (cameraEnabled && hasCameraPermission) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(MaterialTheme.shapes.medium)
                        ) {
                            CameraQrPreview(
                                onQrDetected = { raw ->
                                    if (raw != lastScanned && !isBusy) {
                                        lastScanned = raw
                                        onVerifyQr(raw) { res ->
                                            verificationBanner = res.fold(
                                                onSuccess = { true to "Verified: ${it.studentName} (${it.registrationCode})" },
                                                onFailure = { false to (it.localizedMessage ?: "Verification failed") }
                                            )
                                        }
                                    }
                                }
                            )
                        }
                        OutlinedButton(onClick = { cameraEnabled = false }, modifier = Modifier.fillMaxWidth()) {
                            Text("Stop Camera")
                        }
                    } else {
                        Button(
                            onClick = {
                                if (hasCameraPermission) cameraEnabled = true
                                else permissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (hasCameraPermission) "Start Camera QR Scanner" else "Enable Camera for QR Scan")
                        }
                    }

                    HorizontalDivider()

                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        label = { Text("Registration Code or QR Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("manual_qr_input")
                    )
                    Button(
                        onClick = {
                            onVerifyQr(manualCode) { res ->
                                verificationBanner = res.fold(
                                    onSuccess = {
                                        manualCode = ""
                                        true to "Checked In: ${it.studentName} • ${it.eventTitle}"
                                    },
                                    onFailure = { false to (it.localizedMessage ?: "Invalid ticket") }
                                )
                            }
                        },
                        enabled = manualCode.isNotBlank() && !isBusy,
                        modifier = Modifier.fillMaxWidth().testTag("verify_qr_btn")
                    ) {
                        Text(if (isBusy) "Verifying..." else "Verify & Check In")
                    }

                    verificationBanner?.let { (ok, msg) ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (ok) EmeraldContainer else MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Text(
                                text = msg,
                                color = if (ok) EmeraldSuccess else MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text("Verified Attendance Log", style = MaterialTheme.typography.titleMedium)
        }
        item {
            UiStateRenderer(state = attendanceState) { logs ->
                if (logs.isEmpty()) {
                    EmptyStateCard(title = "No check-ins recorded yet", subtitle = "Scanned passes appear here with timestamps.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        logs.forEach { rec ->
                            Card {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${rec.studentName} (${rec.studentId})", style = MaterialTheme.typography.titleSmall)
                                        Text(rec.eventTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = formatDateTime(rec.checkedInAt?.toDate()?.time ?: 0L),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldSuccess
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

@Composable
private fun CameraQrPreview(onQrDetected: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { cameraExecutor.shutdown() }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                val provider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build().also { imgAnalysis ->
                        imgAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            try {
                                val decoded = QrCodeUtils.decodeFromImageProxy(imageProxy)
                                if (!decoded.isNullOrBlank()) {
                                    previewView.post { onQrDetected(decoded) }
                                }
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }
                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (_: Exception) {
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun ConsoleRegistrationsTab(
    registrationsState: UiState<List<Registration>>,
    onApprove: (Registration) -> Unit,
    onReject: (Registration) -> Unit,
    onExportCsv: () -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableStateOf("All") }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search student, code, event...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onExportCsv) { Text("CSV") }
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "confirmed", "pending", "attended", "cancelled").forEach { st ->
                    FilterChip(
                        selected = statusFilter == st,
                        onClick = { statusFilter = st },
                        label = { Text(st.replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                UiStateRenderer(state = registrationsState) { list ->
                    val filtered = list.filter { reg ->
                        val matchesStatus = statusFilter == "All" || reg.status == statusFilter
                        val matchesSearch = search.isBlank() ||
                            reg.studentName.contains(search, true) ||
                            reg.studentId.contains(search, true) ||
                            reg.registrationCode.contains(search, true) ||
                            reg.eventTitle.contains(search, true)
                        matchesStatus && matchesSearch
                    }
                    if (filtered.isEmpty()) {
                        EmptyStateCard(title = "No registrations found", subtitle = "Student registrations appear here.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            filtered.forEach { reg ->
                                Card {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(reg.registrationCode, style = MonoCodeStyle, color = MaterialTheme.colorScheme.primary)
                                            StatusPill(
                                                label = reg.parsedStatus.label,
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                        Text("${reg.studentName} (${reg.studentId})", style = MaterialTheme.typography.titleSmall)
                                        Text("${reg.eventTitle} • ${reg.department}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (reg.customAnswer.isNotBlank()) {
                                            Text("Answer: ${reg.customAnswer}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (reg.status == RegistrationStatus.PENDING.key) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { onApprove(reg) }, modifier = Modifier.weight(1f)) { Text("Approve") }
                                                OutlinedButton(onClick = { onReject(reg) }, modifier = Modifier.weight(1f)) { Text("Reject") }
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
private fun ConsoleAnnouncementsTab(
    events: List<CampusEvent>,
    announcementsState: UiState<List<Announcement>>,
    isBusy: Boolean,
    isAiWriting: Boolean,
    onGenerateAnnouncement: (String, String, String, (String) -> Unit) -> Unit,
    onPublishAnnouncement: (String, String, String, String, String, (Boolean) -> Unit) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf("normal") }
    var selectedEventId by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(shape = MaterialTheme.shapes.large) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Publish Announcement", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Announcement Title / Topic") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("normal", "urgent", "featured").forEach { p ->
                            FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.uppercase()) })
                        }
                    }
                    if (events.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedEventId.isBlank(),
                                onClick = { selectedEventId = "" },
                                label = { Text("All Campus") }
                            )
                            events.take(6).forEach { e ->
                                FilterChip(
                                    selected = selectedEventId == e.id,
                                    onClick = { selectedEventId = e.id },
                                    label = { Text(e.title.take(18)) }
                                )
                            }
                        }
                    }
                    val selectedEventTitle = events.firstOrNull { it.id == selectedEventId }?.title.orEmpty()
                    OutlinedButton(
                        onClick = {
                            onGenerateAnnouncement(title, selectedEventTitle, priority) { streamed ->
                                message = streamed
                            }
                        },
                        enabled = !isAiWriting && title.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isAiWriting) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI Generate Announcement Copy")
                    }
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Announcement Message") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onPublishAnnouncement(title, message, selectedEventId, selectedEventTitle, priority) { ok ->
                                if (ok) {
                                    title = ""
                                    message = ""
                                }
                            }
                        },
                        enabled = !isBusy && title.isNotBlank() && message.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Broadcast Announcement")
                    }
                }
            }
        }
        item {
            UiStateRenderer(state = announcementsState) { list ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { ann ->
                        Card {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(ann.title, style = MaterialTheme.typography.titleSmall)
                                    StatusPill(ann.priority.uppercase(), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                                Text(ann.message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleStudentsTab(
    usersState: UiState<List<UserProfile>>,
    currentUserId: String,
    onToggleSuspension: (String, Boolean) -> Unit,
    onToggleOrganizer: (UserProfile, Boolean) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search students by name, email, ID...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                UiStateRenderer(state = usersState) { list ->
                    val filtered = list.filter { u ->
                        search.isBlank() ||
                            u.fullName.contains(search, true) ||
                            u.email.contains(search, true) ||
                            u.studentId.contains(search, true)
                    }
                    if (filtered.isEmpty()) {
                        EmptyStateCard(title = "No student accounts found", subtitle = "Registered student accounts appear here.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            filtered.forEach { user ->
                                Card {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(user.fullName, style = MaterialTheme.typography.titleSmall)
                                                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text("${user.studentId.ifBlank { "No ID" }} • ${user.department.ifBlank { "No Dept" }}", style = MaterialTheme.typography.labelSmall)
                                            }
                                            StatusPill(
                                                label = if (user.suspended) "Suspended" else user.parsedRole.label,
                                                containerColor = if (user.suspended) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = if (user.suspended) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                        if (user.userId != currentUserId) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                val isOrg = user.parsedRole == UserRole.ORGANIZER
                                                OutlinedButton(
                                                    onClick = { onToggleOrganizer(user, !isOrg) },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(if (isOrg) "Remove Organizer" else "Make Organizer")
                                                }
                                                OutlinedButton(
                                                    onClick = { onToggleSuspension(user.userId, !user.suspended) },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        text = if (user.suspended) "Unsuspend" else "Suspend",
                                                        color = if (user.suspended) EmeraldSuccess else MaterialTheme.colorScheme.error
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
}

@Composable
private fun EventEditorDialog(
    initialEvent: CampusEvent?,
    currentUserId: String,
    isBusy: Boolean,
    isAiWriting: Boolean,
    onGenerateDescription: (String, String, String, String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (CampusEvent, Boolean) -> Unit
) {
    val isEdit = initialEvent != null
    val now = System.currentTimeMillis()
    val day = 86_400_000L

    var title by rememberSaveable { mutableStateOf(initialEvent?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(initialEvent?.description.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(initialEvent?.category ?: EventCategory.TECHNICAL.label) }
    var venue by rememberSaveable { mutableStateOf(initialEvent?.venue.orEmpty()) }
    var organizerName by rememberSaveable { mutableStateOf(initialEvent?.organizerName ?: "Campus Tech Council") }
    var capacityStr by rememberSaveable { mutableStateOf((initialEvent?.capacity ?: 120L).toString()) }
    var daysFromNowStr by rememberSaveable { mutableStateOf("3") }
    var posterKey by rememberSaveable { mutableStateOf(initialEvent?.posterKey ?: "tech") }
    var customQuestion by rememberSaveable { mutableStateOf(initialEvent?.customQuestion.orEmpty()) }
    var featured by rememberSaveable { mutableStateOf(initialEvent?.featured ?: false) }
    var approvalRequired by rememberSaveable { mutableStateOf(initialEvent?.approvalRequired ?: false) }

    val posterPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) posterKey = uri.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "Edit Event" else "Create Campus Event") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Event Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EventCategory.entries.forEach { cat ->
                        FilterChip(selected = category == cat.label, onClick = { category = cat.label }, label = { Text(cat.label) })
                    }
                }
                OutlinedTextField(value = venue, onValueChange = { venue = it }, label = { Text("Venue *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = organizerName, onValueChange = { organizerName = it }, label = { Text("Organizer Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                OutlinedButton(
                    onClick = {
                        onGenerateDescription(title, category, venue, organizerName) { streamed ->
                            description = streamed
                        }
                    },
                    enabled = !isAiWriting && title.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isAiWriting) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AI Generate Description")
                }

                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description *") }, minLines = 3, modifier = Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = capacityStr, onValueChange = { capacityStr = it.filter(Char::isDigit) }, label = { Text("Capacity") }, singleLine = true, modifier = Modifier.weight(1f))
                    if (!isEdit) {
                        OutlinedTextField(value = daysFromNowStr, onValueChange = { daysFromNowStr = it.filter(Char::isDigit) }, label = { Text("In Days") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }

                Text("Poster Theme", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("tech", "cultural", "workshop", "hero").forEach { key ->
                        FilterChip(selected = posterKey == key, onClick = { posterKey = key }, label = { Text(key.replaceFirstChar { it.uppercase() }) })
                    }
                    FilterChip(
                        selected = posterKey.startsWith("content"),
                        onClick = { posterPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        label = { Text("Pick Photo") }
                    )
                }

                OutlinedTextField(value = customQuestion, onValueChange = { customQuestion = it }, label = { Text("Custom Question (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Featured Event")
                    Switch(checked = featured, onCheckedChange = { featured = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Require Organizer Approval")
                    Switch(checked = approvalRequired, onCheckedChange = { approvalRequired = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val days = (daysFromNowStr.toLongOrNull() ?: 3L).coerceIn(1L, 365L)
                    val start = initialEvent?.startTimeMillis ?: (now + days * day)
                    val end = initialEvent?.endTimeMillis ?: (start + 4 * 3_600_000L)
                    val deadline = initialEvent?.registrationDeadlineMillis ?: (start - 3_600_000L)
                    val capacity = (capacityStr.toLongOrNull() ?: 100L).coerceIn(1L, 10000L)
                    val payload = (initialEvent ?: CampusEvent(organizerId = currentUserId)).copy(
                        title = title,
                        description = description,
                        category = category,
                        posterKey = posterKey,
                        venue = venue,
                        organizerName = organizerName,
                        startTimeMillis = start,
                        endTimeMillis = end,
                        registrationDeadlineMillis = deadline,
                        capacity = capacity,
                        status = initialEvent?.status ?: EventStatus.PUBLISHED.key,
                        featured = featured,
                        approvalRequired = approvalRequired,
                        customQuestion = customQuestion
                    )
                    onSave(payload, isEdit)
                },
                enabled = !isBusy && title.length >= 3 && description.length >= 10 && venue.length >= 2
            ) {
                Text(if (isBusy) "Saving..." else "Save Event")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
