package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.unwrapFirestoreMessage
import com.example.data.AiRecommendation
import com.example.data.AiRepository
import com.example.data.CampusRepository
import com.example.data.ChatMessage
import com.example.data.SmartSearchResult
import com.example.model.Announcement
import com.example.model.AppNotification
import com.example.model.AttendanceRecord
import com.example.model.CampusEvent
import com.example.model.Registration
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.UserRole
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val VM_TAG = "CampusVM"
private const val BOOTSTRAP_ADMIN_EMAIL = "cse25058@cemk.ac.in"

@OptIn(ExperimentalCoroutinesApi::class)
class CampusViewModel(
    private val repository: CampusRepository,
    private val aiRepository: AiRepository,
    private val currentUserId: String
) : ViewModel() {

    private val currentUserEmail: String = Firebase.auth.currentUser?.email.orEmpty()
    private val isEmailVerified: Boolean = Firebase.auth.currentUser?.isEmailVerified ?: false

    private fun <T> Flow<T>.toUiState(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val msg = unwrapFirestoreMessage(error, fallbackError)
                Log.w(VM_TAG, fallbackError, firestoreError ?: error)
                emit(UiState.Error(msg))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeCurrentUserProfile(currentUserId)
            .toUiState("Failed to load profile")

    private val isAdminDoc: StateFlow<Boolean> =
        repository.observeIsAdminDoc(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    private val isOrganizerDoc: StateFlow<Boolean> =
        repository.observeIsOrganizerDoc(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val effectiveRole: StateFlow<UserRole> = combine(
        userProfile,
        isAdminDoc,
        isOrganizerDoc
    ) { profileState, adminDoc, orgDoc ->
        val isBootstrapAdmin = isEmailVerified && currentUserEmail.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)
        val profileRole = (profileState as? UiState.Success)?.data?.parsedRole ?: UserRole.STUDENT
        when {
            adminDoc || isBootstrapAdmin || profileRole == UserRole.ADMIN -> UserRole.ADMIN
            orgDoc || profileRole == UserRole.ORGANIZER -> UserRole.ORGANIZER
            else -> UserRole.STUDENT
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserRole.STUDENT)

    val eventsState: StateFlow<UiState<List<CampusEvent>>> =
        effectiveRole.flatMapLatest { role ->
            when (role) {
                UserRole.ADMIN -> repository.observeAllEventsForAdmin(currentUserId)
                UserRole.ORGANIZER -> combine(
                    repository.observePublishedEvents(currentUserId),
                    repository.observeOrganizerEvents(currentUserId)
                ) { published, mine ->
                    (mine + published).distinctBy { it.id }.sortedBy { it.startTimeMillis }
                }
                UserRole.STUDENT -> repository.observePublishedEvents(currentUserId)
            }
        }.toUiState("Failed to load campus events")

    val studentRegistrationsState: StateFlow<UiState<List<Registration>>> =
        repository.observeStudentRegistrations(currentUserId)
            .toUiState("Failed to load registrations")

    val managedRegistrationsState: StateFlow<UiState<List<Registration>>> =
        effectiveRole.flatMapLatest { role ->
            when (role) {
                UserRole.ADMIN -> repository.observeAllRegistrationsForAdmin(currentUserId)
                UserRole.ORGANIZER -> repository.observeOrganizerRegistrations(currentUserId)
                UserRole.STUDENT -> flowOf(emptyList())
            }
        }.toUiState("Failed to load managed registrations")

    val managedAttendanceState: StateFlow<UiState<List<AttendanceRecord>>> =
        effectiveRole.flatMapLatest { role ->
            when (role) {
                UserRole.ADMIN -> repository.observeAllAttendanceForAdmin(currentUserId)
                UserRole.ORGANIZER -> repository.observeAttendanceForOrganizer(currentUserId)
                UserRole.STUDENT -> flowOf(emptyList())
            }
        }.toUiState("Failed to load attendance")

    val adminUsersState: StateFlow<UiState<List<UserProfile>>> =
        effectiveRole.flatMapLatest { role ->
            if (role == UserRole.ADMIN) repository.observeAllUsersForAdmin(currentUserId)
            else flowOf(emptyList())
        }.toUiState("Failed to load student directory")

    val notificationsState: StateFlow<UiState<List<AppNotification>>> =
        repository.observeNotifications(currentUserId)
            .toUiState("Failed to load notifications")

    val announcementsState: StateFlow<UiState<List<Announcement>>> =
        repository.observeAnnouncements(currentUserId)
            .toUiState("Failed to load announcements")

    val bookmarksState: StateFlow<Set<String>> =
        repository.observeBookmarks(currentUserId)
            .catch { emit(emptySet()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    // --- AI STATES ---
    private val _recommendationsState = MutableStateFlow<UiState<List<AiRecommendation>>>(UiState.Success(emptyList()))
    val recommendationsState: StateFlow<UiState<List<AiRecommendation>>> = _recommendationsState.asStateFlow()

    private val _smartSearchState = MutableStateFlow<UiState<SmartSearchResult?>>(UiState.Success(null))
    val smartSearchState: StateFlow<UiState<SmartSearchResult?>> = _smartSearchState.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                id = "welcome",
                isUser = false,
                text = "Hi! I'm Campus Connect AI. Ask me about upcoming hackathons, workshops, seat availability, venues, or event deadlines!"
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _chatStreamingText = MutableStateFlow<String?>(null)
    val chatStreamingText: StateFlow<String?> = _chatStreamingText.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _isChatSending = MutableStateFlow(false)
    val isChatSending: StateFlow<Boolean> = _isChatSending.asStateFlow()

    private val _aiWriterLoading = MutableStateFlow(false)
    val aiWriterLoading: StateFlow<Boolean> = _aiWriterLoading.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _actionBusy = MutableStateFlow(false)
    val actionBusy: StateFlow<Boolean> = _actionBusy.asStateFlow()

    init {
        val user = Firebase.auth.currentUser
        if (user != null) {
            viewModelScope.launch {
                repository.ensureUserProfile(
                    uid = user.uid,
                    displayName = user.displayName.orEmpty(),
                    email = user.email.orEmpty(),
                    photoUrl = user.photoUrl?.toString()
                )
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun updateProfile(profile: UserProfile, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.updateUserProfile(profile)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = "Profile saved successfully."
                onDone(true)
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Failed to save profile."
                onDone(false)
            }
        }
    }

    fun registerForEvent(
        eventId: String,
        studentName: String,
        studentEmail: String,
        studentId: String,
        department: String,
        phoneNumber: String,
        customAnswer: String,
        onSuccess: (Registration) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.registerForEvent(
                eventId = eventId,
                studentName = studentName,
                studentEmail = studentEmail,
                studentId = studentId,
                department = department,
                phoneNumber = phoneNumber,
                customAnswer = customAnswer
            )
            _actionBusy.value = false
            res.onSuccess { reg ->
                _toastMessage.value = "Pass ${reg.registrationCode} issued!"
                onSuccess(reg)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Registration failed."
                _toastMessage.value = msg
                onError(msg)
            }
        }
    }

    fun cancelRegistration(registration: Registration) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.cancelRegistration(registration)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = "Registration cancelled."
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Cancellation failed."
            }
        }
    }

    fun toggleBookmark(eventId: String, currentlyBookmarked: Boolean) {
        viewModelScope.launch {
            val res = repository.toggleBookmark(eventId, currentlyBookmarked)
            res.onSuccess {
                _toastMessage.value = if (currentlyBookmarked) "Removed from bookmarks" else "Saved to bookmarks"
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Failed to update bookmark"
            }
        }
    }

    fun submitFeedback(registration: Registration, rating: Int, comment: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.submitFeedback(registration, rating, comment)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = "Thanks for rating ${registration.eventTitle}!"
                onDone()
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Could not submit feedback."
            }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(notificationId)
        }
    }

    // --- ORGANIZER & ADMIN ACTIONS ---

    fun saveEvent(event: CampusEvent, isEdit: Boolean, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.saveEvent(event, isEdit)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = if (isEdit) "Event updated." else "Event created."
                onDone(true)
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Failed to save event."
                onDone(false)
            }
        }
    }

    fun deleteEvent(eventId: String) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.deleteEvent(eventId)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = "Event deleted."
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Failed to delete event."
            }
        }
    }

    fun decideRegistration(registration: Registration, approve: Boolean) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.updateRegistrationDecision(registration, approve)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = if (approve) "Registration approved." else "Registration rejected."
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Action failed."
            }
        }
    }

    fun verifyQrTicket(input: String, onResult: (Result<Registration>) -> Unit) {
        viewModelScope.launch {
            _actionBusy.value = true
            val list = (managedRegistrationsState.value as? UiState.Success)?.data.orEmpty()
            val res = repository.verifyAndCheckInQr(input, list)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = "Checked in: ${it.studentName}"
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Verification failed"
            }
            onResult(res)
        }
    }

    fun publishAnnouncement(
        title: String,
        message: String,
        eventId: String,
        eventTitle: String,
        priority: String,
        onDone: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _actionBusy.value = true
            val authorName = (userProfile.value as? UiState.Success)?.data?.fullName ?: "Campus Organizer"
            val res = repository.publishAnnouncement(title, message, eventId, eventTitle, authorName, priority)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = "Announcement published."
                onDone(true)
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Failed to publish announcement."
                onDone(false)
            }
        }
    }

    fun toggleStudentSuspension(userId: String, suspend: Boolean) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.setStudentSuspension(userId, suspend)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = if (suspend) "Account suspended." else "Account restored."
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Update failed."
            }
        }
    }

    fun toggleOrganizerRole(user: UserProfile, makeOrganizer: Boolean) {
        viewModelScope.launch {
            _actionBusy.value = true
            val res = repository.setOrganizerRole(user, makeOrganizer)
            _actionBusy.value = false
            res.onSuccess {
                _toastMessage.value = if (makeOrganizer) "${user.fullName} promoted to Organizer." else "Organizer access removed."
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Role update failed."
            }
        }
    }

    fun seedStarterCampusCatalog() {
        viewModelScope.launch {
            _actionBusy.value = true
            val name = (userProfile.value as? UiState.Success)?.data?.fullName ?: "Campus Administration"
            val res = repository.seedInitialCampusCatalog(name)
            _actionBusy.value = false
            res.onSuccess { count ->
                _toastMessage.value = "Published $count starter campus events & announcement."
            }.onFailure {
                _toastMessage.value = it.localizedMessage ?: "Could not seed starter events."
            }
        }
    }

    fun buildCsvExport(): String {
        val list = (managedRegistrationsState.value as? UiState.Success)?.data.orEmpty()
        return repository.buildRegistrationsCsv(list)
    }

    // --- GEMINI AI ACTIONS ---

    fun refreshAiRecommendations() {
        val events = (eventsState.value as? UiState.Success)?.data.orEmpty()
        val regs = (studentRegistrationsState.value as? UiState.Success)?.data.orEmpty()
        val profile = (userProfile.value as? UiState.Success)?.data
        viewModelScope.launch {
            _recommendationsState.value = UiState.Loading
            val res = aiRepository.getEventRecommendations(profile, events, regs)
            res.onSuccess { recs ->
                _recommendationsState.value = UiState.Success(recs)
            }.onFailure { err ->
                _recommendationsState.value = UiState.Error(err.localizedMessage ?: "Could not generate AI recommendations.")
            }
        }
    }

    fun runSmartSearch(query: String) {
        if (query.isBlank()) {
            _smartSearchState.value = UiState.Success(null)
            return
        }
        val events = (eventsState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            _smartSearchState.value = UiState.Loading
            val res = aiRepository.smartSearchEvents(query, events)
            res.onSuccess { result ->
                _smartSearchState.value = UiState.Success(result)
            }.onFailure { err ->
                _smartSearchState.value = UiState.Error(err.localizedMessage ?: "Smart search failed.")
            }
        }
    }

    fun clearSmartSearch() {
        _smartSearchState.value = UiState.Success(null)
    }

    fun sendAssistantMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _isChatSending.value) return
        val events = (eventsState.value as? UiState.Success)?.data.orEmpty()
        val announcements = (announcementsState.value as? UiState.Success)?.data.orEmpty()
        val profile = (userProfile.value as? UiState.Success)?.data
        val priorHistory = _chatMessages.value

        _chatMessages.value = priorHistory + ChatMessage(UUID.randomUUID().toString(), true, trimmed)
        _chatError.value = null
        _chatStreamingText.value = ""
        _isChatSending.value = true

        viewModelScope.launch {
            val res = aiRepository.streamAssistantReply(
                userMessage = trimmed,
                history = priorHistory,
                events = events,
                announcements = announcements,
                profile = profile,
                onPartial = { partial -> _chatStreamingText.value = partial }
            )
            _isChatSending.value = false
            _chatStreamingText.value = null
            res.onSuccess { finalReply ->
                _chatMessages.value = _chatMessages.value + ChatMessage(UUID.randomUUID().toString(), false, finalReply)
            }.onFailure { err ->
                _chatError.value = err.localizedMessage ?: "Assistant request failed."
            }
        }
    }

    fun generateEventDescription(
        title: String,
        category: String,
        venue: String,
        organizer: String,
        onPartial: (String) -> Unit
    ) {
        if (title.isBlank()) {
            _toastMessage.value = "Enter an event title first."
            return
        }
        viewModelScope.launch {
            _aiWriterLoading.value = true
            val res = aiRepository.streamEventDescription(title, category, venue, organizer, onPartial)
            _aiWriterLoading.value = false
            res.onFailure {
                _toastMessage.value = it.localizedMessage ?: "AI description failed."
            }
        }
    }

    fun generateAnnouncementCopy(
        topic: String,
        eventTitle: String,
        priority: String,
        onPartial: (String) -> Unit
    ) {
        if (topic.isBlank()) {
            _toastMessage.value = "Enter a topic or title first."
            return
        }
        viewModelScope.launch {
            _aiWriterLoading.value = true
            val res = aiRepository.streamAnnouncementCopy(topic, eventTitle, priority, onPartial)
            _aiWriterLoading.value = false
            res.onFailure {
                _toastMessage.value = it.localizedMessage ?: "AI copy generation failed."
            }
        }
    }
}
