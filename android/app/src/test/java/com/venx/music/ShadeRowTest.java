package com.venx.music;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

/** The notification row: his order, all five buttons, and nothing dropped by the app
 *  itself. Which of them a given Android build draws is the system's call. */
public class ShadeRowTest {

    @Test public void theFullRowIsInHisOrder() {
        assertEquals(Arrays.asList("shuffle", "previous", "play_pause", "next", "speed"),
                ShadeRow.order(true, true, true, true, true));
    }

    @Test public void theSpeedButtonIsNoLongerDropped() {
        assertEquals(5, ShadeRow.order(true, true, true, true, true).size());
    }

    @Test public void aButtonThatIsNotAvailableLeavesNoHole() {
        assertEquals(Arrays.asList("previous", "play_pause", "next", "speed"),
                ShadeRow.order(false, true, true, true, true));
        assertEquals(Arrays.asList("shuffle", "previous", "next"),
                ShadeRow.order(true, true, false, true, false));
    }

    @Test public void anEmptyRowStaysEmpty() {
        assertEquals(0, ShadeRow.order(false, false, false, false, false).size());
    }
}
