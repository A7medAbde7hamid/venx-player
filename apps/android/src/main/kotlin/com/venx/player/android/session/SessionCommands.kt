package com.venx.player.android.session

import androidx.media3.common.Player
import com.venx.player.playback.session.SessionCommand

/**
 * Media3's command constants, mapped onto the four classes SR-22 talks about.
 *
 * [classify] returns null for a command that is not one of the app's own: reads, and the
 * media-item edits the app never advertises. Those are left to Media3's own availability
 * rules rather than being decided here, because the policy's job is the app's commands and
 * not the whole command space.
 *
 * Play and pause share one Media3 constant, so both arrive as PLAY; both are standard
 * transport and the answer is the same either way. The distinction that matters for
 * authorisation is transport against app-only, not play against pause.
 */
object SessionCommands {

    fun classify(playerCommand: Int): SessionCommand? = when (playerCommand) {
        Player.COMMAND_PLAY_PAUSE,
        Player.COMMAND_PREPARE,
        Player.COMMAND_STOP,
        -> SessionCommand.PLAY

        Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_NEXT,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_PREVIOUS,
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_BACK,
        Player.COMMAND_SEEK_FORWARD,
        -> SessionCommand.SEEK

        Player.COMMAND_SET_SHUFFLE_MODE -> SessionCommand.SHUFFLE
        Player.COMMAND_SET_REPEAT_MODE -> SessionCommand.REPEAT
        Player.COMMAND_SET_SPEED_AND_PITCH -> SessionCommand.SPEED

        else -> null
    }
}
