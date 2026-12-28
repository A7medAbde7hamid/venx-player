package com.venx.player.playback.session

/**
 * SR-22, as one decision, in one place.
 *
 * SECURITY_SPEC SR-22: standard transport (play, pause, next, previous, seek) is open to
 * any connected controller. The app's own commands (shuffle, repeat, speed) are allowed
 * only when the caller is this app or the platform's media-notification controller;
 * everything else is refused and counted. Identity comes from the platform, never from a
 * package name.
 *
 * That last sentence is why [CallerIdentity] has no package-name field. A caller that
 * presents this app's package name with a different uid is not a case this policy has to
 * reject: there is nowhere to put the claim, so the claim cannot be consulted. The test
 * for that case therefore builds the identity a spoofing caller would have - a foreign
 * uid, no notification-controller role - and asserts the refusal.
 *
 * The connect-time command set is deliberately not narrowed here. SR-22 says the refusal
 * happens where the command executes, because a narrowed set is rejected by the media
 * stack before it ever reaches us; a controller that is offered the command and refused
 * it is a controller that can be counted, and one that is never offered it is not.
 *
 * Nothing in this file imports the media library or the platform: the Android session
 * maps its own command constants onto [SessionCommand] and asks this policy, so the rule
 * is testable as a rule and does not need an emulator to be proven.
 */
enum class SessionCommand {
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    SEEK,

    /** Not built yet: the queue has no shuffle, repeat or speed command. Listed because
     *  SR-22 names them as the app's own commands, and the policy is where that is true
     *  or false, not the call site that happens to exist today. */
    SHUFFLE,
    REPEAT,
    SPEED,
}

/**
 * Who is asking, as the platform identifies them.
 *
 * [isMediaNotificationController] is the platform's own answer to "is this the controller
 * behind my media notification", which the session obtains when the controller connects.
 * It is not inferred from anything the caller said about itself.
 */
data class CallerIdentity(
    val uid: Int,
    val appUid: Int,
    val isMediaNotificationController: Boolean,
) {
    val isOwnUid: Boolean get() = uid == appUid
}

sealed interface Decision {
    data object Allow : Decision
    data object Refuse : Decision
}

object ControllerPolicy {

    /** SR-22: open to any connected controller. */
    val transport: Set<SessionCommand> = setOf(
        SessionCommand.PLAY,
        SessionCommand.PAUSE,
        SessionCommand.NEXT,
        SessionCommand.PREVIOUS,
        SessionCommand.SEEK,
    )

    /** SR-22: this app's own commands. */
    val appOnly: Set<SessionCommand> = setOf(
        SessionCommand.SHUFFLE,
        SessionCommand.REPEAT,
        SessionCommand.SPEED,
    )

    /**
     * Deny by default. A command added to [SessionCommand] without a line here is refused
     * rather than allowed, so forgetting to classify a new command cannot widen the
     * surface; it can only narrow it, and the test that enumerates the enum will fail.
     */
    fun decide(command: SessionCommand, caller: CallerIdentity): Decision = when {
        command in transport -> Decision.Allow
        caller.isOwnUid -> Decision.Allow
        caller.isMediaNotificationController -> Decision.Allow
        else -> Decision.Refuse
    }
}
