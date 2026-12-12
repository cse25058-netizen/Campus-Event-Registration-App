package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.QrCodeUtils
import com.example.model.CampusEvent
import com.example.model.EventStatus
import com.example.model.UserProfile
import com.example.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `verify app name and provisioned firestore database id`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Campus Connect AI", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
    }

    @Test
    fun `qr code generator renders non-empty bitmap`() {
        val bitmap = QrCodeUtils.generateQrBitmap("CCAI|reg_evt1_user1|TKN_SAMPLE123", 256)
        assertNotNull(bitmap)
        assertEquals(256, bitmap!!.width)
        assertEquals(256, bitmap.height)
    }

    @Test
    fun `event capacity and deadline logic enforces open registration bounds`() {
        val now = System.currentTimeMillis()
        val openEvent = CampusEvent(
            id = "evt_1",
            title = "Hackathon",
            capacity = 50L,
            registeredCount = 20L,
            registrationDeadlineMillis = now + 60_000L,
            status = EventStatus.PUBLISHED.key
        )
        assertTrue(openEvent.isRegistrationOpen(now))
        assertEquals(30L, openEvent.availableSeats)

        val fullEvent = openEvent.copy(registeredCount = 50L)
        assertTrue(fullEvent.isFull)
        assertFalse(fullEvent.isRegistrationOpen(now))

        val expiredEvent = openEvent.copy(registrationDeadlineMillis = now - 10_000L)
        assertFalse(expiredEvent.isRegistrationOpen(now))
    }

    @Test
    fun `user profile create map enforces student default role and non-suspended status`() {
        val profile = UserProfile(
            userId = "uid_123",
            fullName = "Priya Sharma",
            email = "priya@campus.edu",
            role = UserRole.ADMIN.key,
            suspended = true
        )
        val createMap = profile.toCreateMap()
        assertEquals(UserRole.STUDENT.key, createMap["role"])
        assertEquals(false, createMap["suspended"])
    }
}
