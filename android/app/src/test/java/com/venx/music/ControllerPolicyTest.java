package com.venx.music;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Who may use shuffle and speed. The samples are the three kinds of caller the phone
 *  actually produces: our own process, the media notification, and anything else. */
public class ControllerPolicyTest {

    private static final int MY_UID = 10234;

    @Test public void ourOwnProcessMayUseTheAppCommands() {
        assertTrue(ControllerPolicy.mayUseAppCommands(MY_UID, MY_UID, false));
    }

    @Test public void theMediaNotificationMayUseThem() {
        assertTrue(ControllerPolicy.mayUseAppCommands(MY_UID, 1000, true));
    }

    @Test public void anotherAppMayNot() {
        assertFalse(ControllerPolicy.mayUseAppCommands(MY_UID, 10555, false));
    }

    @Test public void aSystemUidIsNotEnoughOnItsOwn() {
        // A package string and a privileged uid are both things an app can be given;
        // only media3 saying "this is the notification controller" counts.
        assertFalse(ControllerPolicy.mayUseAppCommands(MY_UID, 1000, false));
    }
}
