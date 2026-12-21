package com.venx.music;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.getcapacitor.PluginMethod;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.Test;

/**
 * Capacitor registers a plugin method by scanning the public methods for
 * @PluginMethod and by nothing else (PluginHandle.indexMethods). An annotation
 * that drifts onto another declaration is silent: the method still compiles,
 * the bridge logs "Unable to execute plugin method" and answers neither way,
 * and the promise the page is awaiting never settles. setPlaylist carried no
 * annotation from 0.2.182 to 0.2.262 for exactly that reason, so the scan is a
 * test now.
 */
public class PluginRegistrationTest {

    private static Set<String> registered() {
        Set<String> names = new LinkedHashSet<>();
        for (Method m : VenxMediaPlugin.class.getMethods()) {
            if (m.getAnnotation(PluginMethod.class) != null) names.add(m.getName());
        }
        return names;
    }

    @Test
    public void everyMethodThePageCallsIsRegistered() {
        Set<String> names = registered();
        String[] page = {
            "setPlaylist", "setTail", "extendTail", "resetTail", "load", "play", "pause", "seek",
            "setVolume", "setCrossfade", "stop", "getState", "scan", "diagnostics", "exists",
            "appendQueueItems", "insertQueueItems", "moveQueueItem", "removeQueueItem", "skipToIndex",
            "warmService", "hasPermission", "requestPermission", "takeOpenRequest", "takeIncomingFile",
            "stageFile", "prepareTrack", "getArtwork", "setArt", "setAppLocale", "audioStatus",
        };
        for (String name : page) {
            assertTrue(name + " has no @PluginMethod, so the bridge would drop the page's call",
                    names.contains(name));
        }
        // The bridge scans getMethods(), which also carries the base Plugin's own
        // annotated methods, so the count is taken over this class's declarations.
        int declared = 0;
        for (Method m : VenxMediaPlugin.class.getDeclaredMethods()) {
            if (m.getAnnotation(PluginMethod.class) != null) declared++;
        }
        assertEquals("plugin methods declared on VenxMediaPlugin", 65, declared);
    }
}
