package com.se7team.caughtu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotValidatorTest {
    private val now = 1_800_000_000_000L // fixed clock: tests never depend on today's date
    private val valid = SnapshotForm(
        label = "June check", typeId = "weekly", exportedAt = now - 1,
        followerCount = "302", followingCount = "281", notFollowingBackCount = "42",
    )

    @Test fun validForm_hasNoErrors() {
        val errors = SnapshotValidator.validate(valid, now)
        assertTrue(errors.isValid)
    }

    @Test fun blankLabel_isRequired() {
        val errors = SnapshotValidator.validate(valid.copy(label = "   "), now)
        assertEquals("Label is required", errors.label)
    }

    @Test fun label_boundary_40CharsIsValid_41IsTooLong() {
        val ok = SnapshotValidator.validate(valid.copy(label = "x".repeat(40)), now)
        val tooLong = SnapshotValidator.validate(valid.copy(label = "x".repeat(41)), now)
        assertNull(ok.label)
        assertEquals("Maximum 40 characters", tooLong.label)
    }

    @Test fun note_boundary_200CharsIsValid_201IsTooLong() {
        val ok = SnapshotValidator.validate(valid.copy(note = "x".repeat(200)), now)
        val tooLong = SnapshotValidator.validate(valid.copy(note = "x".repeat(201)), now)
        assertNull(ok.note)
        assertNotNull(tooLong.note)
    }

    @Test fun missingType_asksToPickOne() {
        val errors = SnapshotValidator.validate(valid.copy(typeId = ""), now)
        assertEquals("Pick a snapshot type", errors.typeId)
    }

    @Test fun exportDate_boundary_nowIsValid_oneMillisecondLaterIsFuture() {
        val atNow = SnapshotValidator.validate(valid.copy(exportedAt = now), now)
        val future = SnapshotValidator.validate(valid.copy(exportedAt = now + 1), now)
        assertNull(atNow.exportedAt)
        assertEquals("Export date can't be in the future", future.exportedAt)
    }

    @Test fun counts_mustBeWholeNonNegativeNumbers() {
        val negative = SnapshotValidator.validate(valid.copy(followerCount = "-1"), now)
        val decimal = SnapshotValidator.validate(valid.copy(followerCount = "1.5"), now)
        assertNotNull(negative.followerCount)
        assertNotNull(decimal.followerCount)
    }

    @Test fun notFollowingBack_boundary_equalToFollowingIsValid_oneMoreIsRejected() {
        val equal = SnapshotValidator.validate(valid.copy(notFollowingBackCount = "281"), now)
        val more = SnapshotValidator.validate(valid.copy(notFollowingBackCount = "282"), now)
        assertNull(equal.notFollowingBackCount)
        assertEquals("Can't be more than Following (281)", more.notFollowingBackCount)
    }
}

class AuthValidatorTest {
    @Test fun email_mustLookLikeAnAddress() {
        assertNull(AuthValidator.validateEmail("alice@caughtu.test"))
        assertEquals("Enter a valid email address", AuthValidator.validateEmail("alice@"))
    }

    @Test fun password_boundary_5CharsTooShort_6CharsOk() {
        assertNotNull(AuthValidator.validatePassword("12345"))
        assertNull(AuthValidator.validatePassword("123456"))
    }
}
