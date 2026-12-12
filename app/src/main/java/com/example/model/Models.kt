package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class UserRole(val key: String, val label: String) {
    STUDENT("student", "Student"),
    ORGANIZER("organizer", "Organizer"),
    ADMIN("admin", "Admin");

    companion object {
        fun fromKey(raw: String?): UserRole =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: STUDENT
    }
}

enum class EventCategory(val label: String) {
    TECHNICAL("Technical"),
    CULTURAL("Cultural"),
    SPORTS("Sports"),
    WORKSHOP("Workshop"),
    SEMINAR("Seminar"),
    HACKATHON("Hackathon"),
    ENTREPRENEURSHIP("Entrepreneurship"),
    MUSIC("Music"),
    PHOTOGRAPHY("Photography"),
    FEST("Fest"),
    OTHER("Other");

    companion object {
        fun fromLabel(raw: String?): EventCategory =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class EventStatus(val key: String, val label: String) {
    PUBLISHED("published", "Published"),
    DRAFT("draft", "Draft"),
    COMPLETED("completed", "Completed"),
    CANCELLED("cancelled", "Cancelled");

    companion object {
        fun fromKey(raw: String?): EventStatus =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: PUBLISHED
    }
}

enum class RegistrationStatus(val key: String, val label: String) {
    CONFIRMED("confirmed", "Confirmed"),
    PENDING("pending", "Pending Approval"),
    CANCELLED("cancelled", "Cancelled"),
    REJECTED("rejected", "Rejected"),
    ATTENDED("attended", "Attended");

    companion object {
        fun fromKey(raw: String?): RegistrationStatus =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: CONFIRMED
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val studentId: String = "",
    val department: String = "",
    val course: String = "",
    val semester: String = "",
    val collegeName: String = "",
    val phoneNumber: String = "",
    val photoUrl: String? = null,
    val interests: List<String> = emptyList(),
    val role: String = UserRole.STUDENT.key,
    val suspended: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromKey(role)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("userId", userId)
        put("fullName", fullName.ifBlank { "Campus Student" }.take(80))
        put("email", email.ifBlank { "student@campus.edu" }.take(120))
        put("studentId", studentId.take(40))
        put("department", department.take(60))
        put("course", course.take(60))
        put("semester", semester.take(20))
        put("collegeName", collegeName.take(100))
        put("phoneNumber", phoneNumber.take(25))
        if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl.take(500))
        put("interests", interests.take(10))
        put("role", UserRole.STUDENT.key)
        put("suspended", false)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toProfileUpdateMap(): Map<String, Any> = buildMap {
        put("fullName", fullName.ifBlank { "Campus Student" }.take(80))
        put("email", email.ifBlank { "student@campus.edu" }.take(120))
        put("studentId", studentId.take(40))
        put("department", department.take(60))
        put("course", course.take(60))
        put("semester", semester.take(20))
        put("collegeName", collegeName.take(100))
        put("phoneNumber", phoneNumber.take(25))
        if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl.take(500))
        put("interests", interests.take(10))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class CampusEvent(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = EventCategory.TECHNICAL.label,
    val posterKey: String = "tech",
    val venue: String = "",
    val organizerName: String = "",
    val organizerId: String = "",
    val startTimeMillis: Long = 0L,
    val endTimeMillis: Long = 0L,
    val registrationDeadlineMillis: Long = 0L,
    val capacity: Long = 100L,
    val registeredCount: Long = 0L,
    val checkedInCount: Long = 0L,
    val status: String = EventStatus.PUBLISHED.key,
    val featured: Boolean = false,
    val approvalRequired: Boolean = false,
    val customQuestion: String = "",
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: EventCategory get() = EventCategory.fromLabel(category)
    val parsedStatus: EventStatus get() = EventStatus.fromKey(status)
    val availableSeats: Long get() = (capacity - registeredCount).coerceAtLeast(0L)
    val averageRating: Double get() = if (ratingCount > 0L) ratingSum.toDouble() / ratingCount else 0.0
    val isFull: Boolean get() = registeredCount >= capacity
    fun isRegistrationOpen(nowMillis: Long = System.currentTimeMillis()): Boolean =
        parsedStatus == EventStatus.PUBLISHED && nowMillis <= registrationDeadlineMillis && !isFull
}

@Keep
@IgnoreExtraProperties
data class Registration(
    @DocumentId val id: String = "",
    val registrationCode: String = "",
    val eventId: String = "",
    val eventTitle: String = "",
    val eventVenue: String = "",
    val eventCategory: String = "",
    val eventStartMillis: Long = 0L,
    val organizerId: String = "",
    val userId: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val studentId: String = "",
    val department: String = "",
    val phoneNumber: String = "",
    val customAnswer: String = "",
    val status: String = RegistrationStatus.CONFIRMED.key,
    val qrToken: String = "",
    val checkedIn: Boolean = false,
    val checkedInMillis: Long = 0L,
    val feedbackRating: Long = 0L,
    val feedbackComment: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: RegistrationStatus get() = RegistrationStatus.fromKey(status)
}

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "registration",
    val eventId: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Announcement(
    @DocumentId val id: String = "",
    val title: String = "",
    val message: String = "",
    val eventId: String = "",
    val eventTitle: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val priority: String = "normal",
    val visibility: String = "campus",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
    @DocumentId val id: String = "",
    val eventId: String = "",
    val eventTitle: String = "",
    val registrationId: String = "",
    val userId: String = "",
    val organizerId: String = "",
    val studentName: String = "",
    val studentId: String = "",
    val checkedInBy: String = "",
    @ServerTimestamp val checkedInAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoleRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val department: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BookmarkRecord(
    @DocumentId val id: String = "",
    val eventId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
