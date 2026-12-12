package com.qa.ocp.xslt.discovery;

import com.qa.ocp.xslt.config.FrameworkConfig;
import com.qa.ocp.xslt.model.FlowDefinition;
import com.qa.ocp.xslt.model.TestCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Scans the golden folder:
 *
 *   golden/
 *     ShipmentStatusREC/
 *       flow.properties
 *       TC01_delivered/  input.xml  expected_output.xml  [case.properties]
 *       TC02_.../
 *
 * Folders starting with "_" or "." are skipped (use "_template" for templates).
 */
public final class GoldenCaseLoader {

    private static final Logger LOG = LoggerFactory.getLogger(GoldenCaseLoader.class);
    private static final String[] EXPECTED_NAMES = {
            "expected_output.xml", "expected_output.txt", "expected_output.csv", "expected_output.dat"};

    private final FrameworkConfig config;

    public GoldenCaseLoader(FrameworkConfig config) {
        this.config = config;
    }

    public List<FlowDefinition> loadFlows() {
        Path golden = config.goldenDir();
        if (!Files.isDirectory(golden)) {
            throw new IllegalStateException("Golden folder not found: " + golden);
        }
        String filter = config.flowFilter();
        List<FlowDefinition> flows = new ArrayList<>();
        for (Path dir : listDirs(golden)) {
            String name = dir.getFileName().toString();
            if (!filter.isEmpty() && !name.equalsIgnoreCase(filter)) continue;
            Path flowFile = dir.resolve("flow.properties");
            if (!Files.exists(flowFile)) {
                LOG.warn("Skipping {} - no flow.properties", dir);
                continue;
            }
            flows.add(readFlow(name, dir, flowFile));
        }
        if (!filter.isEmpty() && flows.isEmpty()) {
            throw new IllegalStateException("No flow named '" + filter + "' under " + golden);
        }
        return flows;
    }

    public List<TestCase> loadCases() {
        List<TestCase> cases = new ArrayList<>();
        String caseFilter = config.caseFilter();
        for (FlowDefinition flow : loadFlows()) {
            for (Path dir : listDirs(flow.folder())) {
                String id = dir.getFileName().toString();
                if (!caseFilter.isEmpty() && !id.toLowerCase().contains(caseFilter.toLowerCase())) continue;
                Path input = dir.resolve("input.xml");
                Path expected = findExpected(dir);
                Properties caseProps = readProps(dir.resolve("case.properties"), false);
                boolean expectsError = "error".equalsIgnoreCase(caseProps.getProperty("expect", "").trim());
                if (!Files.exists(input) || (expected == null && !expectsError)) {
                    LOG.warn("Skipping {} - needs input.xml and expected_output.* (or expect=error in case.properties)", dir);
                    continue;
                }
                Map<String, String> params = new LinkedHashMap<>(flow.stylesheetParams());
                params.putAll(prefixed(caseProps, "stylesheet.param."));
                cases.add(new TestCase(flow, id, dir, input, expected, expectsError,
                        caseProps.getProperty("description", ""), params, caseProps));
            }
        }
        LOG.info("Loaded {} golden test case(s) from {}", cases.size(), config.goldenDir());
        return cases;
    }

    private FlowDefinition readFlow(String folderName, Path dir, Path flowFile) {
        Properties p = readProps(flowFile, true);
        String name = p.getProperty("flow.name", folderName).trim();
        String xsl = p.getProperty("stylesheet", "").trim();
        if (xsl.isEmpty()) {
            throw new IllegalStateException(flowFile + ": 'stylesheet' is required");
        }
        Path stylesheet = Path.of(xsl);
        if (!stylesheet.isAbsolute()) {
            Path relToFlow = dir.resolve(xsl).normalize();
            stylesheet = Files.exists(relToFlow) ? relToFlow : config.projectRoot().resolve(xsl).normalize();
        }
        FlowDefinition.OutputType type = FlowDefinition.OutputType.valueOf(
                p.getProperty("output.type", "XML").trim().toUpperCase());
        return new FlowDefinition(
                name, dir, stylesheet,
                prefixed(p, "stylesheet.param."),
                type,
                list(p, "masked.elements", ","),
                list(p, "masked.attributes", ","),
                list(p, "masked.xpaths", ";;"),
                prefixed(p, "namespace."),
                list(p, "text.masks", ";;"),
                p.getProperty("text.line.ending", "ANY").trim().toUpperCase(),
                p.getProperty("output.encoding", "UTF-8").trim(),
                Boolean.parseBoolean(p.getProperty("ignore.comments", "true").trim()),
                Boolean.parseBoolean(p.getProperty("ignore.element.order", "false").trim()),
                p);
    }

    private static Path findExpected(Path dir) {
        for (String n : EXPECTED_NAMES) {
            Path f = dir.resolve(n);
            if (Files.exists(f)) return f;
        }
        return null;
    }

    private static List<Path> listDirs(Path parent) {
        try (Stream<Path> s = Files.list(parent)) {
            return s.filter(Files::isDirectory)
                    .filter(d -> {
                        String n = d.getFileName().toString();
                        return !n.startsWith("_") && !n.startsWith(".");
                    })
                    .sorted()
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot list " + parent, e);
        }
    }

    static Properties readProps(Path file, boolean required) {
        Properties p = new Properties();
        if (!Files.exists(file)) {
            if (required) throw new IllegalStateException("Missing " + file);
            return p;
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + file, e);
        }
        return p;
    }

    private static List<String> list(Properties p, String key, String separator) {
        String v = p.getProperty(key, "").trim();
        if (v.isEmpty()) return List.of();
        return Arrays.stream(v.split(java.util.regex.Pattern.quote(separator)))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
    }

    private static Map<String, String> prefixed(Properties p, String prefix) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String k : p.stringPropertyNames()) {
            if (k.startsWith(prefix)) m.put(k.substring(prefix.length()), p.getProperty(k).trim());
        }
        return m;
    }
}
