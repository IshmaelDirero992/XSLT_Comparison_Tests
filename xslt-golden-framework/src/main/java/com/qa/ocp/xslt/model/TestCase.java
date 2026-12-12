package com.qa.ocp.xslt.model;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;

/**
 * One golden test case: golden/&lt;Flow&gt;/&lt;TCnn_name&gt;/
 *   input.xml                      message sent into the flow
 *   expected_output.xml|.txt|.csv  output captured on the CURRENT ACE platform (never hand-written)
 *   case.properties   (optional)   description, stylesheet.param.* overrides, expected MQMD values,
 *                                  expect=error for negative cases (message must reach the error path)
 */
public final class TestCase {

    private final FlowDefinition flow;
    private final String id;
    private final Path folder;
    private final Path input;
    private final Path expectedOutput;
    private final boolean expectsError;
    private final String description;
    private final Map<String, String> stylesheetParams;
    private final Properties caseProps;

    public TestCase(FlowDefinition flow, String id, Path folder, Path input, Path expectedOutput,
                    boolean expectsError, String description, Map<String, String> stylesheetParams, Properties caseProps) {
        this.flow = flow;
        this.id = id;
        this.folder = folder;
        this.input = input;
        this.expectedOutput = expectedOutput;
        this.expectsError = expectsError;
        this.description = description;
        this.stylesheetParams = Collections.unmodifiableMap(stylesheetParams);
        this.caseProps = caseProps;
    }

    public FlowDefinition flow() { return flow; }
    public String id() { return id; }
    public Path folder() { return folder; }
    public Path input() { return input; }
    /** May be null for negative (expect=error) cases. */
    public Path expectedOutput() { return expectedOutput; }
    /** Negative case: the flow must route this message to its error path and produce no output. */
    public boolean expectsError() { return expectsError; }
    public String description() { return description; }
    /** Flow-level parameters merged with this case's overrides. */
    public Map<String, String> stylesheetParams() { return stylesheetParams; }

    /** Case setting, falling back to the flow setting. */
    public String property(String key) {
        String v = caseProps.getProperty(key);
        if (v != null && !v.isBlank()) return v.trim();
        return flow.property(key);
    }

    public String displayName() {
        return flow.name() + " / " + id;
    }

    @Override
    public String toString() {
        return displayName();
    }
}
