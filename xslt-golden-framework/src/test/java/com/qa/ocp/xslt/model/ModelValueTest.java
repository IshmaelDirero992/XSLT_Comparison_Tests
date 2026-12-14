package com.qa.ocp.xslt.model;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class ModelValueTest {

    @Test
    public void flowDefinitionExposesConfigurationAndImmutableCollections() {
        Map<String, String> stylesheetParams = new LinkedHashMap<>();
        stylesheetParams.put("partner", "ACME");
        Map<String, String> namespaces = new LinkedHashMap<>();
        namespaces.put("p", "urn:partner");
        List<String> maskedElements = new ArrayList<>(List.of("GeneratedAt"));
        Properties raw = new Properties();
        raw.setProperty("queue", "  SAMPLE.IN  ");

        FlowDefinition flow = new FlowDefinition("Shipment", Path.of("golden/Shipment"),
                Path.of("styles/shipment.xsl"), stylesheetParams, FlowDefinition.OutputType.XML,
                maskedElements, List.of("runId"), List.of("/Shipment/Id"), namespaces,
                List.of("\\d+"), "LF", "UTF-8", true, false, raw);

        maskedElements.add("LaterMutation");

        Assert.assertEquals(flow.name(), "Shipment");
        Assert.assertEquals(flow.folder(), Path.of("golden/Shipment"));
        Assert.assertEquals(flow.stylesheet(), Path.of("styles/shipment.xsl"));
        Assert.assertEquals(flow.stylesheetParams(), Map.of("partner", "ACME"));
        Assert.assertEquals(flow.outputType(), FlowDefinition.OutputType.XML);
        Assert.assertEquals(flow.maskedElements(), List.of("GeneratedAt"));
        Assert.assertEquals(flow.maskedAttributes(), List.of("runId"));
        Assert.assertEquals(flow.maskedXPaths(), List.of("/Shipment/Id"));
        Assert.assertEquals(flow.namespaces(), Map.of("p", "urn:partner"));
        Assert.assertEquals(flow.textMasks(), List.of("\\d+"));
        Assert.assertEquals(flow.lineEnding(), "LF");
        Assert.assertEquals(flow.outputEncoding(), "UTF-8");
        Assert.assertTrue(flow.ignoreComments());
        Assert.assertFalse(flow.ignoreElementOrder());
        Assert.assertEquals(flow.property("queue"), "SAMPLE.IN");
        Assert.assertEquals(flow.property("missing"), null);
        Assert.assertEquals(flow.property("missing", "fallback"), "fallback");
        Assert.assertEquals(flow.toString(), "Shipment");
        Assert.assertThrows(UnsupportedOperationException.class, () -> flow.stylesheetParams().put("x", "y"));
        Assert.assertThrows(UnsupportedOperationException.class, () -> flow.maskedElements().add("x"));
    }

    @Test
    public void testCaseUsesCasePropertiesBeforeFlowProperties() {
        Properties flowProperties = new Properties();
        flowProperties.setProperty("mq.queue", "FLOW.QUEUE");
        Properties caseProperties = new Properties();
        caseProperties.setProperty("mq.queue", "  CASE.QUEUE  ");
        caseProperties.setProperty("description.only", "case setting");
        FlowDefinition flow = new FlowDefinition("Shipment", Path.of("golden/Shipment"),
                Path.of("shipment.xsl"), Map.of("partner", "ACME"), FlowDefinition.OutputType.XML,
                List.of(), List.of(), List.of(), Map.of(), List.of(), "ANY", "UTF-8", true, false,
                flowProperties);
        TestCase testCase = new TestCase(flow, "TC90_negative", Path.of("golden/Shipment/TC90_negative"),
                Path.of("input.xml"), null, true, "invalid namespace",
                Map.of("partner", "OVERRIDE"), caseProperties);

        Assert.assertEquals(testCase.flow(), flow);
        Assert.assertEquals(testCase.id(), "TC90_negative");
        Assert.assertEquals(testCase.folder(), Path.of("golden/Shipment/TC90_negative"));
        Assert.assertEquals(testCase.input(), Path.of("input.xml"));
        Assert.assertNull(testCase.expectedOutput());
        Assert.assertTrue(testCase.expectsError());
        Assert.assertEquals(testCase.description(), "invalid namespace");
        Assert.assertEquals(testCase.stylesheetParams(), Map.of("partner", "OVERRIDE"));
        Assert.assertEquals(testCase.property("mq.queue"), "CASE.QUEUE");
        Assert.assertEquals(testCase.property("description.only"), "case setting");
        Assert.assertEquals(testCase.displayName(), "Shipment / TC90_negative");
        Assert.assertEquals(testCase.toString(), "Shipment / TC90_negative");
        Assert.assertThrows(UnsupportedOperationException.class,
                () -> testCase.stylesheetParams().put("new", "value"));
    }
}
