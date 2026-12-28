package com.venx.player.playback.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The five cases SR-22 names, one test each, plus the two that keep the policy honest:
 * transport open to a stranger, and every command in the enum classified.
 *
 * The names are the criterion's own words so a failing test reads as a broken control.
 */
class ControllerPolicyTest {

    private val appUid = 10_000
    private val foreignUid = 10_999

    private fun caller(
        uid: Int,
        notificationController: Boolean = false,
    ) = CallerIdentity(uid = uid, appUid = appUid, isMediaNotificationController = notificationController)

    @Test
    fun `own uid is allowed the app's own commands`() {
        appCommands().forEach { command ->
            assertEquals(
                "$command from the app's own uid",
                Decision.Allow,
                ControllerPolicy.decide(command, caller(appUid)),
            )
        }
    }

    @Test
    fun `the media notification controller is allowed the app's own commands`() {
        appCommands().forEach { command ->
            assertEquals(
                "$command from the notification controller",
                Decision.Allow,
                ControllerPolicy.decide(command, caller(foreignUid, notificationController = true)),
            )
        }
    }

    @Test
    fun `another app is refused the app's own commands`() {
        appCommands().forEach { command ->
            assertEquals(
                "$command from another app",
                Decision.Refuse,
                ControllerPolicy.decide(command, caller(foreignUid)),
            )
        }
    }

    @Test
    fun `a privileged uid alone is refused the app's own commands`() {
        // The system's own uid, connected but not as this app's notification controller.
        // Being privileged is not being this app.
        appCommands().forEach { command ->
            assertEquals(
                "$command from a privileged uid",
                Decision.Refuse,
                ControllerPolicy.decide(command, caller(uid = 1000)),
            )
        }
    }

    @Test
    fun `a caller presenting this app's package name with a different uid is refused`() {
        // There is no package-name field on CallerIdentity: the spoof is not expressible,
        // so what reaches the policy is a foreign uid with no notification-controller role,
        // and that is refused. If a package name is ever added to the type, this test is
        // the one that has to change, and it should be read as a warning rather than a spec.
        appCommands().forEach { command ->
            assertEquals(
                "$command from a caller claiming to be the app",
                Decision.Refuse,
                ControllerPolicy.decide(command, caller(foreignUid)),
            )
        }
    }

    @Test
    fun `standard transport is open to any connected controller`() {
        ControllerPolicy.transport.forEach { command ->
            assertEquals(
                "$command from a stranger",
                Decision.Allow,
                ControllerPolicy.decide(command, caller(foreignUid)),
            )
        }
    }

    @Test
    fun `every command is classified as transport or app-only`() {
        val classified = ControllerPolicy.transport + ControllerPolicy.appOnly
        assertEquals(
            "a command with no class is a command the policy decides by default",
            SessionCommand.entries.toSet(),
            classified,
        )
        assertTrue(
            "transport and app-only must not overlap",
            (ControllerPolicy.transport intersect ControllerPolicy.appOnly).isEmpty(),
        )
    }

    private fun appCommands(): List<SessionCommand> = ControllerPolicy.appOnly.toList()
}
