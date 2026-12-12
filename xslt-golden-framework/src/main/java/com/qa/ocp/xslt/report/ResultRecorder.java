package com.qa.ocp.xslt.report;

import com.qa.ocp.xslt.compare.ComparisonResult;
import com.qa.ocp.xslt.config.FrameworkConfig;
import com.qa.ocp.xslt.model.TestCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Saves evidence for every case and writes the run summary.
 *
 *   target/xslt-results/
 *     summary.csv  summary.html                       one row per case
 *     L1/&lt;Flow&gt;/&lt;Case&gt;/actual_output.*  diff.txt     evidence for triage (Defect / Expected / Environment)
 */
public final class ResultRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(ResultRecorder.class);
    private static final ResultRecorder INSTANCE = new ResultRecorder();

    private final List<Row> rows = new ArrayList<>();
    private final String runStarted = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

    public static ResultRecorder get() {
        return INSTANCE;
    }

    public synchronized void record(String level, TestCase tc, byte[] actual, ComparisonResult result,
                                    String extraInfo, long millis) {
        String status = result.passed() ? "PASS" : "FAIL";
        rows.add(new Row(level, tc.flow().name(), tc.id(), tc.description(), status,
                result.totalDifferences(), millis, firstLine(result, extraInfo)));
        Path dir = caseDir(level, tc);
        try {
            Files.createDirectories(dir);
            if (actual != null) {
                String name = tc.expectedOutput() == null ? "actual_output.bin"
                        : tc.expectedOutput().getFileName().toString().replace("expected_", "actual_");
                Files.write(dir.resolve(name), actual);
            }
            String text = "Case:   " + tc.displayName() + "\n"
                    + "Level:  " + level + "\n"
                    + "Result: " + status + "\n"
                    + (extraInfo == null || extraInfo.isEmpty() ? "" : extraInfo + "\n")
                    + "\n" + result.report();
            Files.writeString(dir.resolve("diff.txt"), text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warn("Could not write evidence for {}: {}", tc.displayName(), e.getMessage());
        }
    }

    /** For a case that could not run at all (stylesheet missing, MQ timeout...). */
    public synchronized void recordError(String level, TestCase tc, Throwable error, long millis) {
        rows.add(new Row(level, tc.flow().name(), tc.id(), tc.description(), "ERROR", 0, millis,
                error.getMessage() == null ? error.toString() : error.getMessage().lines().findFirst().orElse("")));
        Path dir = caseDir(level, tc);
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("diff.txt"), "Case: " + tc.displayName() + "\nLevel: " + level
                    + "\nResult: ERROR\n\n" + error, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warn("Could not write evidence for {}: {}", tc.displayName(), e.getMessage());
        }
    }

    public synchronized void writeSummary() {
        if (rows.isEmpty()) return;
        Path out = FrameworkConfig.get().resultsDir();
        try {
            Files.createDirectories(out);
            StringBuilder csv = new StringBuilder("level,flow,case,description,result,differences,duration_ms,detail\n");
            for (Row r : rows) {
                csv.append(String.join(",", r.level, csv(r.flow), csv(r.caseId), csv(r.description), r.status,
                        String.valueOf(r.differences), String.valueOf(r.millis), csv(r.detail))).append('\n');
            }
            Files.writeString(out.resolve("summary.csv"), csv, StandardCharsets.UTF_8);
            Files.writeString(out.resolve("summary.html"), html(), StandardCharsets.UTF_8);
            long pass = rows.stream().filter(r -> r.status.equals("PASS")).count();
            LOG.info("XSLT golden summary: {} passed, {} not passed, of {}. Report: {}",
                    pass, rows.size() - pass, rows.size(), out.resolve("summary.html"));
        } catch (IOException e) {
            LOG.warn("Could not write summary: {}", e.getMessage());
        }
    }

    private String html() {
        long pass = rows.stream().filter(r -> r.status.equals("PASS")).count();
        long fail = rows.stream().filter(r -> r.status.equals("FAIL")).count();
        long err = rows.size() - pass - fail;
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><head><meta charset='utf-8'><title>XSLT golden-file results</title><style>")
          .append("body{font-family:Segoe UI,Arial,sans-serif;margin:24px;color:#222}table{border-collapse:collapse;width:100%}")
          .append("th,td{border:1px solid #ddd;padding:6px 8px;text-align:left;font-size:13px;vertical-align:top}")
          .append("th{background:#f3f3f3}.PASS{color:#1a7f37;font-weight:600}.FAIL{color:#cf222e;font-weight:600}")
          .append(".ERROR{color:#9a6700;font-weight:600}.k{display:inline-block;margin-right:24px;font-size:15px}</style></head><body>")
          .append("<h2>XSLT golden-file results</h2><p>Run started ").append(esc(runStarted)).append("</p><p>")
          .append("<span class='k'>Total: <b>").append(rows.size()).append("</b></span>")
          .append("<span class='k PASS'>Passed: ").append(pass).append("</span>")
          .append("<span class='k FAIL'>Failed: ").append(fail).append("</span>")
          .append("<span class='k ERROR'>Errors: ").append(err).append("</span></p>")
          .append("<table><tr><th>Level</th><th>Flow</th><th>Case</th><th>Description</th><th>Result</th>")
          .append("<th>Differences</th><th>ms</th><th>Detail / evidence</th></tr>");
        for (Row r : rows) {
            String evidence = r.level + "/" + r.flow + "/" + r.caseId + "/diff.txt";
            sb.append("<tr><td>").append(esc(r.level)).append("</td><td>").append(esc(r.flow)).append("</td><td>")
              .append(esc(r.caseId)).append("</td><td>").append(esc(r.description)).append("</td><td class='")
              .append(r.status).append("'>").append(r.status).append("</td><td>").append(r.differences)
              .append("</td><td>").append(r.millis).append("</td><td>").append(esc(r.detail))
              .append(" <a href='").append(esc(evidence)).append("'>diff.txt</a></td></tr>");
        }
        return sb.append("</table></body></html>").toString();
    }

    private static Path caseDir(String level, TestCase tc) {
        return FrameworkConfig.get().resultsDir().resolve(level).resolve(tc.flow().name()).resolve(tc.id());
    }

    private static String firstLine(ComparisonResult r, String extra) {
        if (r.passed()) return extra == null ? "" : extra;
        return r.differences().isEmpty() ? "" : r.differences().get(0).lines().findFirst().orElse("");
    }

    private static String csv(String s) {
        if (s == null) return "";
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }

    private record Row(String level, String flow, String caseId, String description, String status,
                       int differences, long millis, String detail) { }
}
