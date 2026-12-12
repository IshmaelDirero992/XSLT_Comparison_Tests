package com.qa.ocp.xslt.compare;

import com.qa.ocp.xslt.model.FlowDefinition;

/** Picks the right comparator for the flow's output.type. */
public final class GoldenComparator {

    private final XmlComparator xml = new XmlComparator();
    private final TextComparator text = new TextComparator();

    public ComparisonResult compare(FlowDefinition flow, byte[] expected, byte[] actual) {
        return flow.outputType() == FlowDefinition.OutputType.TEXT
                ? text.compare(flow, expected, actual)
                : xml.compare(flow, expected, actual);
    }
}
