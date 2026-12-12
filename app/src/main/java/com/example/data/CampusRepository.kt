package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.Announcement
import com.example.model.AppNotification
import com.example.model.AttendanceRecord
import com.example.model.BookmarkRecord
import com.example.model.CampusEvent
import com.example.model.EventStatus
import com.example.model.Registration
import com.example.model.RegistrationStatus
import com.example.model.RoleRecord
import com.example.model.UserProfile
import com.example.model.UserRole
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CampusRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.withFirestoreLogging(uid: String, operation: OperationType, path: String): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exToLog = firestoreError ?: (error as? Exception)
            if (exToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exToLog, operation, path)
            }
            throw error
        }

    // --- USER PROFILE & ROLE RESOLUTION ---

    fun observeCurrentUserProfile(uid: String): Flow<UserProfile?> = flow {
        require(uid.isNotBlank()) { "UID must not be blank" }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    else null
                }
                .withFirestoreLogging(uid, OperationType.GET, docRef.path)
        )
    }

    fun observeIsAdminDoc(uid: String): Flow<Boolean> = flow {
        require(uid.isNotBlank())
        val docRef = db.collection("admins").document(uid)
        emitAll(
            docRef.snapshots()
                .map { it.exists() }
                .catch { emit(false) }
        )
    }

    fun observeIsOrganizerDoc(uid: String): Flow<Boolean> = flow {
        require(uid.isNotBlank())
        val docRef = db.collection("organizers").document(uid)
        emitAll(
            docRef.snapshots()
                .map { it.exists() && (it.getBoolean("active") ?: true) }
                .catch { emit(false) }
        )
    }

    suspend fun ensureUserProfile(
        uid: String,
        displayName: String,
        email: String,
        photoUrl: String?
    ): Result<UserProfile> {
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) return Result.success(existing)
            }
            val newProfile = UserProfile(
                id = uid,
                userId = uid,
                fullName = displayName.ifBlank { email.substringBefore("@").ifBlank { "Campus Student" } }.take(80),
                email = email.ifBlank { "student@campus.edu" }.take(120),
                studentId = "",
                department = "",
                course = "",
                semester = "",
                collegeName = "",
                phoneNumber = "",
                photoUrl = photoUrl?.take(500),
                interests = listOf("Technical", "Workshop"),
                role = UserRole.STUDENT.key,
                suspended = false
            )
            docRef.set(newProfile.toCreateMap()).await()
            Result.success(newProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(profile: UserProfile): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            require(profile.fullName.isNotBlank()) { "Full name is required" }
            require(profile.email.contains("@")) { "Valid email is required" }
            val docRef = db.collection("users").document(uid)
            docRef.update(profile.toProfileUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- EVENTS ---

    fun observePublishedEvents(uid: String): Flow<List<CampusEvent>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("events")
                .whereIn("status", listOf(EventStatus.PUBLISHED.key, EventStatus.COMPLETED.key))
                .snapshots()
                .map { snap ->
                    snap.toObjects(CampusEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.startTimeMillis }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "events")
        )
    }

    fun observeOrganizerEvents(uid: String): Flow<List<CampusEvent>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("events")
                .whereEqualTo("organizerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CampusEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.startTimeMillis }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "events")
        )
    }

    fun observeAllEventsForAdmin(uid: String): Flow<List<CampusEvent>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("events")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CampusEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.startTimeMillis }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "events")
        )
    }

    suspend fun saveEvent(event: CampusEvent, isEdit: Boolean): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            require(event.title.trim().length in 3..120) { "Title must be 3 to 120 characters." }
            require(event.description.trim().length in 10..4000) { "Description must be 10 to 4000 characters." }
            require(event.venue.trim().length in 2..120) { "Venue must be 2 to 120 characters." }
            require(event.capacity in 1L..10000L) { "Capacity must be between 1 and 10,000." }
            require(event.endTimeMillis >= event.startTimeMillis) { "End time must be after start time." }

            if (isEdit && event.id.isNotBlank()) {
                val docRef = db.collection("events").document(event.id)
                val updateMap = mapOf(
                    "title" to event.title.trim(),
                    "description" to event.description.trim(),
                    "category" to event.category,
                    "posterKey" to event.posterKey.ifBlank { "tech" },
                    "venue" to event.venue.trim(),
                    "organizerName" to event.organizerName.trim().ifBlank { "Campus Club" },
                    "startTimeMillis" to event.startTimeMillis,
                    "endTimeMillis" to event.endTimeMillis,
                    "registrationDeadlineMillis" to event.registrationDeadlineMillis,
                    "capacity" to event.capacity,
                    "status" to event.status,
                    "featured" to event.featured,
                    "approvalRequired" to event.approvalRequired,
                    "customQuestion" to event.customQuestion.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updateMap).await()
                Result.success(event.id)
            } else {
                val docRef = db.collection("events").document()
                val createMap = mapOf(
                    "title" to event.title.trim(),
                    "description" to event.description.trim(),
                    "category" to event.category,
                    "posterKey" to event.posterKey.ifBlank { "tech" },
                    "venue" to event.venue.trim(),
                    "organizerName" to event.organizerName.trim().ifBlank { "Campus Club" },
                    "organizerId" to event.organizerId.ifBlank { uid },
                    "startTimeMillis" to event.startTimeMillis,
                    "endTimeMillis" to event.endTimeMillis,
                    "registrationDeadlineMillis" to event.registrationDeadlineMillis,
                    "capacity" to event.capacity,
                    "registeredCount" to 0L,
                    "checkedInCount" to 0L,
                    "status" to event.status,
                    "featured" to event.featured,
                    "approvalRequired" to event.approvalRequired,
                    "customQuestion" to event.customQuestion.trim().take(200),
                    "ratingSum" to 0L,
                    "ratingCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
                Result.success(docRef.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isEdit) OperationType.UPDATE else OperationType.CREATE, "events")
            Result.failure(e)
        }
    }

    suspend fun deleteEvent(eventId: String): Result<Unit> {
        return try {
            requireUserId()
            require(eventId.isNotBlank())
            db.collection("events").document(eventId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "events/$eventId")
            Result.failure(e)
        }
    }

    // --- REGISTRATIONS & QR TICKETING ---

    fun observeStudentRegistrations(uid: String): Flow<List<Registration>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("registrations")
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Registration::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.eventStartMillis }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "registrations")
        )
    }

    fun observeOrganizerRegistrations(uid: String): Flow<List<Registration>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("registrations")
                .whereEqualTo("organizerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Registration::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "registrations")
        )
    }

    fun observeAllRegistrationsForAdmin(uid: String): Flow<List<Registration>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("registrations")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Registration::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "registrations")
        )
    }

    suspend fun registerForEvent(
        eventId: String,
        studentName: String,
        studentEmail: String,
        studentId: String,
        department: String,
        phoneNumber: String,
        customAnswer: String
    ): Result<Registration> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val regId = "reg_${eventId}_$uid"
        return try {
            require(studentName.isNotBlank()) { "Student name is required." }
            require(studentEmail.contains("@")) { "Valid email is required." }
            require(studentId.isNotBlank()) { "Student ID is required." }
            require(department.isNotBlank()) { "Department is required." }
            require(phoneNumber.trim().length >= 5) { "Valid phone number is required." }

            val eventRef = db.collection("events").document(eventId)
            val regRef = db.collection("registrations").document(regId)
            val code = "CC-${UUID.randomUUID().toString().take(6).uppercase()}"
            val qrToken = "TKN_${UUID.randomUUID().toString().replace("-", "").take(16).uppercase()}"

            val createdReg = db.runTransaction { tx ->
                val eventSnap = tx.get(eventRef)
                if (!eventSnap.exists()) throw IllegalStateException("Event no longer exists.")

                val eventStatus = eventSnap.getString("status") ?: "published"
                if (eventStatus != EventStatus.PUBLISHED.key) {
                    throw IllegalStateException("Registrations are closed for this event.")
                }

                val deadline = eventSnap.getLong("registrationDeadlineMillis") ?: 0L
                if (System.currentTimeMillis() > deadline) {
                    throw IllegalStateException("Registration deadline has passed.")
                }

                val capacity = eventSnap.getLong("capacity") ?: 0L
                val registeredCount = eventSnap.getLong("registeredCount") ?: 0L
                if (registeredCount >= capacity) {
                    throw IllegalStateException("All seats for this event are currently full.")
                }

                val regSnap = tx.get(regRef)
                val existingStatus = regSnap.getString("status")
                if (regSnap.exists() && existingStatus != RegistrationStatus.CANCELLED.key) {
                    throw IllegalStateException("You are already registered for this event.")
                }

                val approvalRequired = eventSnap.getBoolean("approvalRequired") ?: false
                val targetStatus = if (approvalRequired) RegistrationStatus.PENDING.key else RegistrationStatus.CONFIRMED.key
                val eventTitle = eventSnap.getString("title") ?: "Campus Event"
                val eventVenue = eventSnap.getString("venue") ?: "Campus"
                val eventCategory = eventSnap.getString("category") ?: "Other"
                val eventStartMillis = eventSnap.getLong("startTimeMillis") ?: System.currentTimeMillis()
                val organizerId = eventSnap.getString("organizerId") ?: ""

                if (regSnap.exists()) {
                    tx.update(
                        regRef,
                        mapOf(
                            "status" to targetStatus,
                            "studentName" to studentName.trim().take(80),
                            "studentEmail" to studentEmail.trim().take(120),
                            "studentId" to studentId.trim().take(40),
                            "department" to department.trim().take(60),
                            "phoneNumber" to phoneNumber.trim().take(25),
                            "customAnswer" to customAnswer.trim().take(500),
                            "qrToken" to qrToken,
                            "registrationCode" to code,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        regRef,
                        mapOf(
                            "registrationCode" to code,
                            "eventId" to eventId,
                            "eventTitle" to eventTitle.take(120),
                            "eventVenue" to eventVenue.take(120),
                            "eventCategory" to eventCategory.take(40),
                            "eventStartMillis" to eventStartMillis,
                            "organizerId" to organizerId,
                            "userId" to uid,
                            "studentName" to studentName.trim().take(80),
                            "studentEmail" to studentEmail.trim().take(120),
                            "studentId" to studentId.trim().take(40),
                            "department" to department.trim().take(60),
                            "phoneNumber" to phoneNumber.trim().take(25),
                            "customAnswer" to customAnswer.trim().take(500),
                            "status" to targetStatus,
                            "qrToken" to qrToken,
                            "checkedIn" to false,
                            "checkedInMillis" to 0L,
                            "feedbackRating" to 0L,
                            "feedbackComment" to "",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.update(
                    eventRef,
                    mapOf(
                        "registeredCount" to registeredCount + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                Registration(
                    id = regId,
                    registrationCode = code,
                    eventId = eventId,
                    eventTitle = eventTitle,
                    eventVenue = eventVenue,
                    eventCategory = eventCategory,
                    eventStartMillis = eventStartMillis,
                    organizerId = organizerId,
                    userId = uid,
                    studentName = studentName.trim(),
                    studentEmail = studentEmail.trim(),
                    studentId = studentId.trim(),
                    department = department.trim(),
                    phoneNumber = phoneNumber.trim(),
                    customAnswer = customAnswer.trim(),
                    status = targetStatus,
                    qrToken = qrToken
                )
            }.await()

            createNotification(
                targetUserId = uid,
                title = if (createdReg.status == RegistrationStatus.PENDING.key) "Registration Submitted" else "Registration Confirmed",
                message = "Pass ${createdReg.registrationCode} issued for ${createdReg.eventTitle} at ${createdReg.eventVenue}.",
                type = "registration",
                eventId = eventId
            )

            Result.success(createdReg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "registrations/$regId")
            Result.failure(e)
        }
    }

    suspend fun cancelRegistration(registration: Registration): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val regRef = db.collection("registrations").document(registration.id)
            val eventRef = db.collection("events").document(registration.eventId)

            db.runTransaction { tx ->
                val regSnap = tx.get(regRef)
                val eventSnap = tx.get(eventRef)
                if (!regSnap.exists()) throw IllegalStateException("Registration not found.")
                val checkedIn = regSnap.getBoolean("checkedIn") ?: false
                if (checkedIn) throw IllegalStateException("Cannot cancel after check-in.")
                val status = regSnap.getString("status") ?: ""
                if (status !in listOf(RegistrationStatus.CONFIRMED.key, RegistrationStatus.PENDING.key)) {
                    throw IllegalStateException("Registration is already $status.")
                }

                tx.update(
                    regRef,
                    mapOf(
                        "status" to RegistrationStatus.CANCELLED.key,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (eventSnap.exists()) {
                    val count = eventSnap.getLong("registeredCount") ?: 0L
                    tx.update(
                        eventRef,
                        mapOf(
                            "registeredCount" to (count - 1L).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            createNotification(
                targetUserId = uid,
                title = "Registration Cancelled",
                message = "Your registration (${registration.registrationCode}) for ${registration.eventTitle} was cancelled.",
                type = "cancellation",
                eventId = registration.eventId
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "registrations/${registration.id}")
            Result.failure(e)
        }
    }

    suspend fun updateRegistrationDecision(registration: Registration, approve: Boolean): Result<Unit> {
        return try {
            requireUserId()
            val newStatus = if (approve) RegistrationStatus.CONFIRMED.key else RegistrationStatus.REJECTED.key
            db.collection("registrations").document(registration.id).update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            createNotification(
                targetUserId = registration.userId,
                title = if (approve) "Registration Approved" else "Registration Declined",
                message = "Your request for ${registration.eventTitle} has been marked $newStatus.",
                type = "registration",
                eventId = registration.eventId
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "registrations/${registration.id}")
            Result.failure(e)
        }
    }

    suspend fun verifyAndCheckInQr(
        scannedInput: String,
        availableRegistrations: List<Registration>
    ): Result<Registration> {
        val scannerUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val cleaned = scannedInput.trim()
            require(cleaned.isNotBlank()) { "Empty QR token or registration code." }

            // Supported formats: "CCAI|<regId>|<qrToken>" OR registrationCode (e.g. CC-8F4A2B) OR qrToken
            val parts = cleaned.split("|")
            val match: Registration? = when {
                parts.size >= 3 && parts[0] == "CCAI" -> {
                    val regId = parts[1]
                    val token = parts[2]
                    val candidate = availableRegistrations.firstOrNull { it.id == regId }
                        ?: db.collection("registrations").document(regId).get().await()
                            .toObject(Registration::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (candidate != null && candidate.qrToken == token) candidate else null
                }
                else -> {
                    availableRegistrations.firstOrNull {
                        it.registrationCode.equals(cleaned, ignoreCase = true) ||
                            it.qrToken.equals(cleaned, ignoreCase = true)
                    }
                }
            }

            if (match == null) {
                return Result.failure(IllegalArgumentException("Invalid or unrecognized QR ticket."))
            }
            if (match.checkedIn || match.status == RegistrationStatus.ATTENDED.key) {
                return Result.failure(IllegalStateException("Duplicate check-in blocked: ${match.studentName} (${match.registrationCode}) already checked in."))
            }
            if (match.status != RegistrationStatus.CONFIRMED.key) {
                return Result.failure(IllegalStateException("Ticket status is '${match.status}'. Only confirmed tickets can check in."))
            }

            val regRef = db.collection("registrations").document(match.id)
            val eventRef = db.collection("events").document(match.eventId)
            val attRef = db.collection("attendance").document("att_${match.id}")
            val nowMillis = System.currentTimeMillis()

            db.runTransaction { tx ->
                val regSnap = tx.get(regRef)
                val eventSnap = tx.get(eventRef)
                if (!regSnap.exists()) throw IllegalStateException("Registration record missing.")
                if (regSnap.getBoolean("checkedIn") == true) {
                    throw IllegalStateException("Ticket already checked in.")
                }

                tx.update(
                    regRef,
                    mapOf(
                        "checkedIn" to true,
                        "checkedInMillis" to nowMillis,
                        "status" to RegistrationStatus.ATTENDED.key,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (eventSnap.exists()) {
                    val currentCheckedIn = eventSnap.getLong("checkedInCount") ?: 0L
                    tx.update(
                        eventRef,
                        mapOf(
                            "checkedInCount" to currentCheckedIn + 1L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    attRef,
                    mapOf(
                        "eventId" to match.eventId,
                        "eventTitle" to match.eventTitle,
                        "registrationId" to match.id,
                        "userId" to match.userId,
                        "organizerId" to match.organizerId,
                        "studentName" to match.studentName,
                        "studentId" to match.studentId,
                        "checkedInBy" to scannerUid,
                        "checkedInAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            createNotification(
                targetUserId = match.userId,
                title = "Checked In Successfully",
                message = "Welcome to ${match.eventTitle}! Your attendance has been verified.",
                type = "checkin",
                eventId = match.eventId
            )

            Result.success(match.copy(checkedIn = true, checkedInMillis = nowMillis, status = RegistrationStatus.ATTENDED.key))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "attendance")
            Result.failure(e)
        }
    }

    suspend fun submitFeedback(
        registration: Registration,
        rating: Int,
        comment: String
    ): Result<Unit> {
        return try {
            requireUserId()
            require(rating in 1..5) { "Rating must be between 1 and 5 stars." }
            require(registration.feedbackRating == 0L) { "Feedback already submitted for this event." }

            val regRef = db.collection("registrations").document(registration.id)
            val eventRef = db.collection("events").document(registration.eventId)

            db.runTransaction { tx ->
                val eventSnap = tx.get(eventRef)
                val sum = eventSnap.getLong("ratingSum") ?: 0L
                val count = eventSnap.getLong("ratingCount") ?: 0L

                tx.update(
                    regRef,
                    mapOf(
                        "feedbackRating" to rating.toLong(),
                        "feedbackComment" to comment.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (eventSnap.exists()) {
                    tx.update(
                        eventRef,
                        mapOf(
                            "ratingSum" to sum + rating.toLong(),
                            "ratingCount" to count + 1L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "registrations/${registration.id}")
            Result.failure(e)
        }
    }

    // --- BOOKMARKS ---

    fun observeBookmarks(uid: String): Flow<Set<String>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("users").document(uid).collection("bookmarks")
                .snapshots()
                .map { snap -> snap.documents.map { it.id }.toSet() }
                .withFirestoreLogging(uid, OperationType.LIST, "users/$uid/bookmarks")
        )
    }

    suspend fun toggleBookmark(eventId: String, currentlyBookmarked: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val ref = db.collection("users").document(uid).collection("bookmarks").document(eventId)
        return try {
            if (currentlyBookmarked) {
                ref.delete().await()
            } else {
                ref.set(
                    mapOf(
                        "eventId" to eventId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    // --- NOTIFICATIONS & ANNOUNCEMENTS ---

    fun observeNotifications(uid: String): Flow<List<AppNotification>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("notifications")
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "notifications")
        )
    }

    suspend fun createNotification(
        targetUserId: String,
        title: String,
        message: String,
        type: String,
        eventId: String = ""
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("notifications").document().set(
                mapOf(
                    "userId" to targetUserId,
                    "title" to title.take(120),
                    "message" to message.take(500),
                    "type" to type,
                    "eventId" to eventId.take(128),
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "notifications")
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId).update("read", true).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "notifications/$notificationId")
            Result.failure(e)
        }
    }

    fun observeAnnouncements(uid: String): Flow<List<Announcement>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("announcements")
                .whereEqualTo("visibility", "campus")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "announcements")
        )
    }

    suspend fun publishAnnouncement(
        title: String,
        message: String,
        eventId: String,
        eventTitle: String,
        authorName: String,
        priority: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            require(title.trim().length >= 2) { "Announcement title is too short." }
            require(message.trim().length >= 2) { "Announcement message is too short." }
            db.collection("announcements").document().set(
                mapOf(
                    "title" to title.trim().take(120),
                    "message" to message.trim().take(2000),
                    "eventId" to eventId.take(128),
                    "eventTitle" to eventTitle.take(120),
                    "authorId" to uid,
                    "authorName" to authorName.ifBlank { "Campus Administration" }.take(80),
                    "priority" to priority,
                    "visibility" to "campus",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "announcements")
            Result.failure(e)
        }
    }

    // --- ADMIN STUDENT / ORGANIZER / ATTENDANCE MANAGEMENT ---

    fun observeAllUsersForAdmin(uid: String): Flow<List<UserProfile>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.fullName.lowercase() }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "users")
        )
    }

    fun observeAttendanceForOrganizer(uid: String): Flow<List<AttendanceRecord>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("attendance")
                .whereEqualTo("organizerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.checkedInAt?.toDate()?.time ?: 0L }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "attendance")
        )
    }

    fun observeAllAttendanceForAdmin(uid: String): Flow<List<AttendanceRecord>> = flow {
        require(uid.isNotBlank())
        emitAll(
            db.collection("attendance")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.checkedInAt?.toDate()?.time ?: 0L }
                }
                .withFirestoreLogging(uid, OperationType.LIST, "attendance")
        )
    }

    suspend fun setStudentSuspension(userId: String, suspend: Boolean): Result<Unit> {
        return try {
            requireUserId()
            db.collection("users").document(userId).update(
                mapOf(
                    "suspended" to suspend,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }

    suspend fun setOrganizerRole(user: UserProfile, makeOrganizer: Boolean): Result<Unit> {
        return try {
            requireUserId()
            val orgRef = db.collection("organizers").document(user.userId)
            val userRef = db.collection("users").document(user.userId)
            if (makeOrganizer) {
                orgRef.set(
                    mapOf(
                        "userId" to user.userId,
                        "name" to user.fullName.ifBlank { "Organizer" }.take(80),
                        "email" to user.email.take(120),
                        "department" to user.department.take(60),
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                userRef.update(
                    mapOf(
                        "role" to UserRole.ORGANIZER.key,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                orgRef.delete().await()
                userRef.update(
                    mapOf(
                        "role" to UserRole.STUDENT.key,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "organizers/${user.userId}")
            Result.failure(e)
        }
    }

    suspend fun seedInitialCampusCatalog(organizerName: String): Result<Int> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val now = System.currentTimeMillis()
            val day = 86_400_000L
            val hour = 3_600_000L

            val starterEvents = listOf(
                CampusEvent(
                    title = "Campus AI & Cloud Hackathon 2026",
                    description = "24-hour flagship hackathon challenging student teams to build campus sustainability, smart transit, and academic productivity solutions using Gemini AI and cloud-native tooling. Mentors from engineering faculty and industry partners will guide teams through ideation, prototyping, and live demos.",
                    category = "Hackathon",
                    posterKey = "tech",
                    venue = "Innovation Auditorium, Block A",
                    organizerName = organizerName.ifBlank { "ACM & IEEE Student Chapter" },
                    organizerId = uid,
                    startTimeMillis = now + 2 * day,
                    endTimeMillis = now + 3 * day,
                    registrationDeadlineMillis = now + 2 * day - 4 * hour,
                    capacity = 180L,
                    status = EventStatus.PUBLISHED.key,
                    featured = true,
                    approvalRequired = false,
                    customQuestion = "What is your team name or preferred track?"
                ),
                CampusEvent(
                    title = "Harmonic Pulse: Inter-College Music & Cultural Fest",
                    description = "An evening showcase of acoustic bands, classical fusion ensembles, contemporary dance troupes, and stage lighting art across the Central Amphitheatre. Open to performers and campus spectators with instant QR gate passes.",
                    category = "Fest",
                    posterKey = "cultural",
                    venue = "Central Open-Air Amphitheatre",
                    organizerName = "Cultural Council",
                    organizerId = uid,
                    startTimeMillis = now + 5 * day,
                    endTimeMillis = now + 5 * day + 5 * hour,
                    registrationDeadlineMillis = now + 5 * day - 2 * hour,
                    capacity = 350L,
                    status = EventStatus.PUBLISHED.key,
                    featured = true,
                    approvalRequired = false,
                    customQuestion = "Registering as Performer or Audience?"
                ),
                CampusEvent(
                    title = "Product Design & Startup Pitch Lab",
                    description = "Hands-on studio workshop covering rapid Figma prototyping, customer discovery interviews, unit economics, and investor pitch storytelling. Bring your startup concept for live critique from the Campus E-Cell founders.",
                    category = "Entrepreneurship",
                    posterKey = "workshop",
                    venue = "Design Thinking Studio 204",
                    organizerName = "Campus Entrepreneurship Cell",
                    organizerId = uid,
                    startTimeMillis = now + 7 * day,
                    endTimeMillis = now + 7 * day + 3 * hour,
                    registrationDeadlineMillis = now + 6 * day,
                    capacity = 80L,
                    status = EventStatus.PUBLISHED.key,
                    featured = false,
                    approvalRequired = true,
                    customQuestion = "Briefly describe your startup idea or role:"
                ),
                CampusEvent(
                    title = "Modern Mobile Architecture & Compose Workshop",
                    description = "Deep-dive technical workshop on Jetpack Compose animations, state management, offline-first caching, and secure Firestore architecture for student developers preparing for internships.",
                    category = "Workshop",
                    posterKey = "tech",
                    venue = "CS Seminar Hall 102",
                    organizerName = "Google Developer Student Club",
                    organizerId = uid,
                    startTimeMillis = now + 10 * day,
                    endTimeMillis = now + 10 * day + 4 * hour,
                    registrationDeadlineMillis = now + 9 * day,
                    capacity = 120L,
                    status = EventStatus.PUBLISHED.key,
                    featured = false,
                    approvalRequired = false,
                    customQuestion = "What is your current Kotlin/Android experience level?"
                )
            )

            var created = 0
            starterEvents.forEach { evt ->
                val res = saveEvent(evt, isEdit = false)
                if (res.isSuccess) created++
            }
            publishAnnouncement(
                title = "Spring Campus Tech & Cultural Season Open",
                message = "Registrations are now open for the Campus AI Hackathon, Harmonic Pulse Cultural Fest, and Startup Pitch Lab. Grab your QR passes early before seats fill up!",
                eventId = "",
                eventTitle = "Campus Connect AI",
                authorName = organizerName.ifBlank { "Campus Administration" },
                priority = "featured"
            )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "events")
            Result.failure(e)
        }
    }

    fun buildRegistrationsCsv(registrations: List<Registration>): String {
        val header = "RegistrationCode,EventTitle,StudentName,StudentId,Department,Email,Phone,Status,CheckedIn"
        val rows = registrations.joinToString("\n") { r ->
            listOf(
                r.registrationCode,
                r.eventTitle,
                r.studentName,
                r.studentId,
                r.department,
                r.studentEmail,
                r.phoneNumber,
                r.status,
                r.checkedIn.toString()
            ).joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" }
        }
        return "$header\n$rows"
    }
}
