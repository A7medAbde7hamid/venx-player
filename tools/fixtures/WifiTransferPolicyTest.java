package com.venx.music;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Plain-JDK fixture tests for the Wi-Fi transfer limits. No network, no Android. */
public final class WifiTransferPolicyTest {
    private static int checks = 0;
    private static int failures = 0;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    private static boolean rejects(Runnable work) {
        try { work.run(); return false; } catch (Exception expected) { return true; }
    }

    private static boolean rejectsQuery(String raw) {
        try { WifiTransferPolicy.query(new URI(raw)); return false; }
        catch (java.io.IOException | java.net.URISyntaxException expected) { return true; }
    }

    private static String line(String text) throws IOException {
        return WifiTransferPolicy.line(new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII)), 2048);
    }

    public static void main(String[] args) throws Exception {
        check("line reads a header", "Host: phone".equals(line("Host: phone\r\n")));
        check("line rejects a bare LF", rejects(() -> { try { line("Host: phone\n"); } catch (IOException e) { throw new RuntimeException(e); } }));
        check("line rejects control bytes", rejects(() -> { try { line("Host: ph\u0001one\r\n"); } catch (IOException e) { throw new RuntimeException(e); } }));
        check("line rejects an unterminated header", rejects(() -> { try { line("Host: phone"); } catch (IOException e) { throw new RuntimeException(e); } }));

        check("query reads the session code", "12345678".equals(WifiTransferPolicy.query(new URI("/?c=12345678")).get("c")));
        check("query rejects a repeated key", rejectsQuery("/?c=1&c=2"));
        check("query rejects a bare flag", rejectsQuery("/?c"));
        check("query accepts no query at all", WifiTransferPolicy.query(new URI("/")).isEmpty());
        check("query rejects a prefix-only match", !WifiTransferPolicy.authorized("12345678", WifiTransferPolicy.query(new URI("/?c=1234567")).get("c")));

        check("authorized matches the exact code", WifiTransferPolicy.authorized("12345678", "12345678"));
        check("authorized rejects a longer code", !WifiTransferPolicy.authorized("12345678", "123456789"));
        check("authorized rejects an empty code", !WifiTransferPolicy.authorized("12345678", ""));
        check("authorized rejects a missing code", !WifiTransferPolicy.authorized("12345678", null));

        check("name accepts a normal track", "track one.mp3".equals(WifiTransferPolicy.safeName("track one.mp3")));
        check("name accepts arabic letters", "اغنية.mp3".equals(WifiTransferPolicy.safeName("اغنية.mp3")));
        check("name rejects a non-audio file", rejects(() -> { try { WifiTransferPolicy.safeName("payload.html"); } catch (IOException e) { throw new RuntimeException(e); } }));
        check("name rejects a traversal attempt", !"../escape.mp3".equals(run(() -> WifiTransferPolicy.safeName("../escape.mp3"))));
        check("name rejects an overlong name", rejects(() -> { try { WifiTransferPolicy.safeName("a".repeat(200) + ".mp3"); } catch (IOException e) { throw new RuntimeException(e); } }));

        check("length accepts a small body", WifiTransferPolicy.length("2048", WifiTransferPolicy.MAX_SESSION) == 2048);
        check("length rejects a missing length", rejects(() -> { try { WifiTransferPolicy.length(null, WifiTransferPolicy.MAX_SESSION); } catch (IOException e) { throw new RuntimeException(e); } }));
        check("length rejects a negative length", rejects(() -> { try { WifiTransferPolicy.length("-5", WifiTransferPolicy.MAX_SESSION); } catch (IOException e) { throw new RuntimeException(e); } }));
        check("length rejects an oversized file", rejects(() -> { try { WifiTransferPolicy.length(String.valueOf(WifiTransferPolicy.MAX_FILE + 1), WifiTransferPolicy.MAX_SESSION); } catch (IOException e) { throw new RuntimeException(e); } }));
        check("length rejects a body over the session budget", rejects(() -> { try { WifiTransferPolicy.length("4096", 1000); } catch (IOException e) { throw new RuntimeException(e); } }));

        ByteArrayOutputStream copy = new ByteArrayOutputStream();
        WifiTransferPolicy.copyExactly(new ByteArrayInputStream(new byte[1024]), copy, 1024);
        check("copy writes the declared length", copy.size() == 1024);
        check("copy detects a short body", rejects(() -> {
            try { WifiTransferPolicy.copyExactly(new ByteArrayInputStream(new byte[10]), new ByteArrayOutputStream(), 20); }
            catch (IOException e) { throw new RuntimeException(e); }
        }));

        System.out.println(checks + " checks, " + failures + " failed");
        if (failures > 0) System.exit(1);
    }

    private interface Work { String run() throws IOException; }

    private static String run(Work work) {
        try { return work.run(); } catch (IOException e) { return ""; }
    }
}
