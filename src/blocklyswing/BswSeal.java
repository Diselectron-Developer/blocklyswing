/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signs .bsw files so changes made outside BlocklySwing can be noticed.
 * <p>
 * The file stays plain JSON; a {@code "sig"} line near the top holds an
 * HMAC-SHA256 of everything else (line endings and a BOM don't count). The
 * key is put together at run time, so the signature can't be redone with a
 * text editor or a checksum tool. It is tamper-evident, not tamper-proof:
 * someone who takes the program apart can find the key.
 */
final class BswSeal {

    enum Status {
        /** Signed by BlocklySwing and unchanged. */
        OK,
        /** No signature (not saved by BlocklySwing, or the line was removed): not opened either. */
        MISSING,
        /** Signed, but changed since. */
        BROKEN
    }

    private static final String VERSION = "v1";
    private static final Pattern SIG_LINE = Pattern.compile("(?m)^[ \\t]*\"sig\"[ \\t]*:[ \\t]*\"(v\\d+:[^\"]*)\"[ \\t]*,?[ \\t]*\\r?\\n");

    private BswSeal() {
    }

    /** {@code json} with a fresh signature line (any old one replaced). */
    static String seal(String json) {
        String body = strip(json);
        int brace = body.indexOf('{');
        if (brace < 0) {
            return json; // not a workspace: leave it alone
        }
        String sig = VERSION + ":" + hex(mac(normal(body)));
        int eol = body.indexOf('\n', brace);
        if (eol == brace + 1 || eol >= 0 && body.substring(brace + 1, eol).trim().isEmpty()) {
            return body.substring(0, eol + 1) + "  \"sig\": \"" + sig + "\",\n" + body.substring(eol + 1);
        }
        return body.substring(0, brace + 1) + "\"sig\":\"" + sig + "\"," + body.substring(brace + 1); // one-line JSON
    }

    static Status check(String text) {
        Matcher m = SIG_LINE.matcher(stripBom(text));
        String found = null;
        if (m.find()) {
            found = m.group(1);
        } else {
            Matcher one = Pattern.compile("\"sig\":\"(v\\d+:[^\"]*)\",").matcher(text); // one-line form
            if (one.find()) {
                found = one.group(1);
            }
        }
        if (found == null) {
            return Status.MISSING;
        }
        String expected = VERSION + ":" + hex(mac(normal(strip(text))));
        return MessageDigest.isEqual(found.getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII))
                ? Status.OK : Status.BROKEN;
    }

    /** The text without its signature (and without a BOM). */
    static String strip(String text) {
        String t = stripBom(text);
        String s = SIG_LINE.matcher(t).replaceFirst("");
        if (s.equals(t)) {
            s = t.replaceFirst("\"sig\":\"v\\d+:[^\"]*\",", "");
        }
        return s;
    }

    private static String stripBom(String s) {
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    /** What is signed: \n line ends, no trailing whitespace at the end. */
    private static String normal(String s) {
        String t = s.replace("\r\n", "\n").replace('\r', '\n');
        int end = t.length();
        while (end > 0 && Character.isWhitespace(t.charAt(end - 1))) {
            end--;
        }
        return t.substring(0, end);
    }

    private static byte[] mac(String s) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(key(), "HmacSHA256"));
            return m.doFinal(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { // HmacSHA256 is in every Java 8
            throw new IllegalStateException(e);
        }
    }

    /** Put together from scattered parts, never stored whole. */
    private static byte[] key() throws Exception {
        int[] a = {0x5d, 0x1f, 0x8c, 0x33, 0xe7, 0x42, 0x9a, 0x0b, 0x71, 0xc6, 0x28, 0xfd, 0x14, 0x6e, 0xb3, 0x57};
        int[] b = {0x2a, 0x94, 0x47, 0xd1, 0x08, 0x7c, 0xe5, 0x36, 0xbf, 0x63, 0x19, 0x80, 0xce, 0x05, 0x7a, 0xf2};
        byte[] mix = new byte[a.length];
        for (int i = 0; i < a.length; i++) {
            mix[i] = (byte) (a[i] ^ b[(i * 7 + 3) % b.length] ^ (i * 29 + 11));
        }
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update(mix);
        d.update(new StringBuilder("hctiwsylkcolb").reverse().toString().getBytes(StandardCharsets.UTF_8));
        d.update((byte) (Integer.bitCount(0xB5F3) * 13));
        byte[] k = d.digest();
        for (int round = 0; round < 3; round++) {
            d.reset();
            d.update(k);
            d.update(mix, round * 3, 5);
            k = d.digest();
        }
        return k;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) {
            sb.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        }
        return sb.toString();
    }
}
