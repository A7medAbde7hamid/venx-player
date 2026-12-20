package com.venx.music;

/**
 * Which connected controller may use the app's own commands.
 *
 * The session carries two commands that are not standard transport: shuffle and speed.
 * They were accepted from anyone who connected, which meant any app on the phone could
 * change how the music plays. Standard transport - play, pause, next, previous, seek -
 * is untouched by this policy, so a headset, a car and the system's own controls keep
 * working exactly as before.
 *
 * Identity is taken from what the platform gives us, never from a package name typed
 * into a list: the caller's uid compared with our own, and media3's own answer to
 * whether this controller is the one drawing our media notification. A package string
 * can be imitated by an installed app; a uid and media3's notification controller flag
 * cannot.
 */
public final class ControllerPolicy {

    private ControllerPolicy() {}

    /** True when the caller may see and run the app's custom commands. */
    public static boolean mayUseAppCommands(int myUid, int controllerUid, boolean notificationController) {
        return controllerUid == myUid || notificationController;
    }
}
