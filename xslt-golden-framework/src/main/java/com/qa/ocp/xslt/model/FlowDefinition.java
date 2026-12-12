package com.qa.ocp.xslt.model;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Everything the framework needs to know about one ACE flow, read from golden/&lt;Flow&gt;/flow.properties.
 */
public final class FlowDefinition {

    public enum OutputType { XML, TEXT }

    private final String name;
    private final Path folder;
    private final Path stylesheet;
    private final Map<String, String> stylesheetParams;
    private final OutputType outputType;
    private final List<String> maskedElements;
    private final List<String> maskedAttributes;
    private final List<String> maskedXPaths;
    private final Map<String, String> namespaces;
    private final List<String> textMasks;
    private final String lineEnding;          // ANY | CRLF | LF
    private final String outputEncoding;      // e.g. UTF-8
    private final boolean ignoreComments;
    private final boolean ignoreElementOrder;
    private final Properties raw;

    public FlowDefinition(String name, Path folder, Path stylesheet, Map<String, String> stylesheetParams,
                          OutputType outputType, List<String> maskedElements, List<String> maskedAttributes,
                          List<String> maskedXPaths, Map<String, String> namespaces, List<String> textMasks,
                          String lineEnding, String outputEncoding, boolean ignoreComments,
                          boolean ignoreElementOrder, Properties raw) {
        this.name = name;
        this.folder = folder;
        this.stylesheet = stylesheet;
        this.stylesheetParams = Collections.unmodifiableMap(stylesheetParams);
        this.outputType = outputType;
        this.maskedElements = List.copyOf(maskedElements);
        this.maskedAttributes = List.copyOf(maskedAttributes);
        this.maskedXPaths = List.copyOf(maskedXPaths);
        this.namespaces = Collections.unmodifiableMap(namespaces);
        this.textMasks = List.copyOf(textMasks);
        this.lineEnding = lineEnding;
        this.outputEncoding = outputEncoding;
        this.ignoreComments = ignoreComments;
        this.ignoreElementOrder = ignoreElementOrder;
        this.raw = raw;
    }

    public String name() { return name; }
    public Path folder() { return folder; }
    public Path stylesheet() { return stylesheet; }
    public Map<String, String> stylesheetParams() { return stylesheetParams; }
    public OutputType outputType() { return outputType; }
    public List<String> maskedElements() { return maskedElements; }
    public List<String> maskedAttributes() { return maskedAttributes; }
    public List<String> maskedXPaths() { return maskedXPaths; }
    public Map<String, String> namespaces() { return namespaces; }
    public List<String> textMasks() { return textMasks; }
    public String lineEnding() { return lineEnding; }
    public String outputEncoding() { return outputEncoding; }
    public boolean ignoreComments() { return ignoreComments; }
    public boolean ignoreElementOrder() { return ignoreElementOrder; }

    /** Any other flow setting (MQ queues, FTP folders ...). */
    public String property(String key) {
        String v = raw.getProperty(key);
        return v == null ? null : v.trim();
    }

    public String property(String key, String defaultValue) {
        String v = property(key);
        return (v == null || v.isEmpty()) ? defaultValue : v;
    }

    @Override
    public String toString() {
        return name;
    }
}
