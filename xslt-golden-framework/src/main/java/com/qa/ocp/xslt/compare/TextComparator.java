package com.qa.ocp.xslt.compare;

import com.qa.ocp.xslt.model.FlowDefinition;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Golden-file comparison for text / CSV / fixed-width output (xsl:output method="text").
 *
 * Checks, in order:
 *   1. the actual bytes are valid in the flow's output.encoding (catches code-page problems - N6)
 *   2. line endings, when text.line.ending = CRLF or LF (server vs container difference)
 *   3. line-by-line content, after applying text.masks (regexes separated by ;; ) to both sides
 */
public final class TextComparator {

    private static final int MAX_REPORTED = 50;
    private static final String MASK = "<MASKED>";

    public ComparisonResult compare(FlowDefinition flow, byte[] expected, byte[] actual) {
        if (actual == null || actual.length == 0) {
            return ComparisonResult.fail("Actual output is EMPTY.");
        }
        Charset cs = Charset.forName(flow.outputEncoding());
        String exp;
        String act;
        try {
            exp = strictDecode(expected, cs);
        } catch (CharacterCodingException e) {
            return ComparisonResult.fail("Golden file is not valid " + cs + " - recapture it.");
        }
        try {
            act = strictDecode(actual, cs);
        } catch (CharacterCodingException e) {
            return ComparisonResult.fail("Actual output is not valid " + cs
                    + " - encoding / CCSID problem (see negative test N6).");
        }

        List<String> problems = new ArrayList<>();
        int total = 0;

        String le = flow.lineEnding();
        if ("CRLF".equals(le) || "LF".equals(le)) {
            String found = lineEndingOf(act);
            if (!"NONE".equals(found) && !le.equals(found)) {
                problems.add("Line endings: expected " + le + " but output uses " + found);
                total++;
            }
        }

        // strip a UTF-8 BOM if present on either side, then normalise line endings
        exp = stripBom(exp).replace("\r\n", "\n").replace('\r', '\n');
        act = stripBom(act).replace("\r\n", "\n").replace('\r', '\n');
        for (String regex : flow.textMasks()) {
            Pattern p = Pattern.compile(regex);
            exp = p.matcher(exp).replaceAll(MASK);
            act = p.matcher(act).replaceAll(MASK);
        }

        String[] e = trimTrailingEmpty(exp.split("\n", -1));
        String[] a = trimTrailingEmpty(act.split("\n", -1));
        if (e.length != a.length) {
            problems.add("Line count: expected " + e.length + " but was " + a.length);
            total++;
        }
        int n = Math.max(e.length, a.length);
        for (int i = 0; i < n; i++) {
            String el = i < e.length ? e[i] : "<missing line>";
            String al = i < a.length ? a[i] : "<missing line>";
            if (!el.equals(al)) {
                total++;
                if (problems.size() < MAX_REPORTED) {
                    problems.add("Line " + (i + 1) + ":\n       expected: [" + el + "]\n       actual:   [" + al + "]"
                            + firstDiffColumn(el, al));
                }
            }
        }
        return problems.isEmpty() ? ComparisonResult.pass() : ComparisonResult.fail(problems, total);
    }

    static String strictDecode(byte[] bytes, Charset cs) throws CharacterCodingException {
        return cs.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
    }

    private static String lineEndingOf(String s) {
        boolean crlf = s.contains("\r\n");
        boolean lf = s.replace("\r\n", "").contains("\n");
        if (crlf && lf) return "MIXED";
        if (crlf) return "CRLF";
        if (lf) return "LF";
        return "NONE";
    }

    private static String stripBom(String s) {
        return s.startsWith("﻿") ? s.substring(1) : s;
    }

    private static String[] trimTrailingEmpty(String[] lines) {
        int end = lines.length;
        while (end > 0 && lines[end - 1].isEmpty()) end--;
        String[] r = new String[end];
        System.arraycopy(lines, 0, r, 0, end);
        return r;
    }

    private static String firstDiffColumn(String a, String b) {
        int len = Math.min(a.length(), b.length());
        for (int i = 0; i < len; i++) {
            if (a.charAt(i) != b.charAt(i)) return "\n       first difference at column " + (i + 1);
        }
        return "";
    }
}
