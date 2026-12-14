package com.qa.ocp.xslt.discovery;

import com.qa.ocp.xslt.config.FrameworkConfig;
import com.qa.ocp.xslt.model.FlowDefinition;
import com.qa.ocp.xslt.model.TestCase;
import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public class GoldenCaseLoaderTest {

    private static final String[] PROPERTY_KEYS = {"project.root", "env", "flow", "case", "golden.dir"};

    private final Map<String, String> originalProperties = new LinkedHashMap<>();
    private Path root;
    private Path golden;

    @BeforeMethod
    public void setUp() throws IOException {
        originalProperties.clear();
        for (String key : PROPERTY_KEYS) {
            originalProperties.put(key, System.getProperty(key));
            System.clearProperty(key);
        }

        root = Files.createTempDirectory("golden-loader-test");
        Path configDir = Files.createDirectories(root.resolve("config"));
        Files.writeString(configDir.resolve("default.properties"), "golden.dir=golden\n");
        Files.writeString(configDir.resolve("sit.properties"), "");
        System.setProperty("project.root", root.toString());
        System.setProperty("env", "sit");
        FrameworkConfig.reset();

        golden = Files.createDirectories(root.resolve("golden"));
        Files.createDirectories(golden.resolve("_template_flow"));
        Files.createDirectories(golden.resolve(".hidden_flow"));
        Files.createDirectories(golden.resolve("SkippedWithoutProperties"));

        Path flowDir = Files.createDirectories(golden.resolve("Shipment"));
        Files.writeString(flowDir.resolve("flow.properties"),
                "flow.name=ShipmentFlow\n"
                        + "stylesheet=styles/shipment.xsl\n"
                        + "stylesheet.param.partner=base-partner\n"
                        + "output.type=TEXT\n"
                        + "masked.elements=GeneratedAt, MessageId\n"
                        + "masked.attributes=runId\n"
                        + "masked.xpaths=/Partner/Header/MsgId ;; //Audit/@id\n"
                        + "namespace.p=urn:partner\n"
                        + "text.masks=\\\\d{4}-\\\\d{2}-\\\\d{2} ;; token=[^,]+\n"
                        + "text.line.ending=CRLF\n"
                        + "output.encoding=UTF-8\n"
                        + "ignore.comments=false\n"
                        + "ignore.element.order=true\n");

        Path case01 = Files.createDirectories(flowDir.resolve("TC01_delivered"));
        Files.writeString(case01.resolve("input.xml"), "<Shipment/>");
        Files.writeString(case01.resolve("expected_output.csv"), "HDR,1\n");
        Files.writeString(case01.resolve("case.properties"),
                "description=delivered shipment\nstylesheet.param.partner=case-partner\ncase.flag= case-value \n");

        Path case02 = Files.createDirectories(flowDir.resolve("TC02_negative"));
        Files.writeString(case02.resolve("input.xml"), "<Invalid/>");
        Files.writeString(case02.resolve("case.properties"), "expect=ERROR\ndescription=invalid input\n");

        Path skipped = Files.createDirectories(flowDir.resolve("TC03_missing_expected"));
        Files.writeString(skipped.resolve("input.xml"), "<Shipment/>");
        Files.createDirectories(flowDir.resolve("_ignored_case"));
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        FrameworkConfig.reset();
        for (Map.Entry<String, String> entry : originalProperties.entrySet()) {
            if (entry.getValue() == null) {
                System.clearProperty(entry.getKey());
            } else {
                System.setProperty(entry.getKey(), entry.getValue());
            }
        }
    }

    @Test
    public void loadsFlowSettingsAndResolvesStylesheetAgainstProjectRoot() {
        FlowDefinition flow = new GoldenCaseLoader(FrameworkConfig.get()).loadFlows().get(0);

        Assert.assertEquals(flow.name(), "ShipmentFlow");
        Assert.assertEquals(flow.folder(), golden.resolve("Shipment"));
        Assert.assertEquals(flow.stylesheet(), root.resolve("styles/shipment.xsl"));
        Assert.assertEquals(flow.outputType(), FlowDefinition.OutputType.TEXT);
        Assert.assertEquals(flow.stylesheetParams().get("partner"), "base-partner");
        Assert.assertEquals(flow.maskedElements(), java.util.List.of("GeneratedAt", "MessageId"));
        Assert.assertEquals(flow.maskedAttributes(), java.util.List.of("runId"));
        Assert.assertEquals(flow.maskedXPaths(), java.util.List.of("/Partner/Header/MsgId", "//Audit/@id"));
        Assert.assertEquals(flow.namespaces().get("p"), "urn:partner");
        Assert.assertEquals(flow.lineEnding(), "CRLF");
        Assert.assertEquals(flow.outputEncoding(), "UTF-8");
        Assert.assertFalse(flow.ignoreComments());
        Assert.assertTrue(flow.ignoreElementOrder());
        Assert.assertEquals(flow.property("flow.name"), "ShipmentFlow");
        Assert.assertEquals(flow.property("missing", "fallback"), "fallback");
    }

    @Test
    public void loadsExpectedAndNegativeCasesAndMergesCaseParameters() {
        java.util.List<TestCase> cases = new GoldenCaseLoader(FrameworkConfig.get()).loadCases();

        Assert.assertEquals(cases.size(), 2);
        TestCase delivered = cases.get(0);
        Assert.assertEquals(delivered.id(), "TC01_delivered");
        Assert.assertEquals(delivered.expectedOutput().getFileName().toString(), "expected_output.csv");
        Assert.assertEquals(delivered.description(), "delivered shipment");
        Assert.assertEquals(delivered.stylesheetParams().get("partner"), "case-partner");
        Assert.assertEquals(delivered.property("case.flag"), "case-value");
        Assert.assertEquals(delivered.property("stylesheet.param.partner"), "case-partner");
        Assert.assertEquals(delivered.displayName(), "ShipmentFlow / TC01_delivered");

        TestCase negative = cases.get(1);
        Assert.assertTrue(negative.expectsError());
        Assert.assertNull(negative.expectedOutput());
        Assert.assertEquals(negative.description(), "invalid input");
    }

    @Test
    public void appliesFlowAndCaseFilters() {
        System.setProperty("flow", "shipment");
        Assert.assertEquals(new GoldenCaseLoader(FrameworkConfig.get()).loadFlows().size(), 1);

        System.setProperty("case", "negative");
        java.util.List<TestCase> cases = new GoldenCaseLoader(FrameworkConfig.get()).loadCases();
        Assert.assertEquals(cases.size(), 1);
        Assert.assertEquals(cases.get(0).id(), "TC02_negative");
    }

    @Test(expectedExceptions = IllegalStateException.class,
            expectedExceptionsMessageRegExp = "(?s).*Golden folder not found.*")
    public void missingGoldenDirectoryFailsClearly() {
        System.setProperty("golden.dir", "does-not-exist");
        new GoldenCaseLoader(FrameworkConfig.get()).loadFlows();
    }

    @Test(expectedExceptions = IllegalStateException.class,
            expectedExceptionsMessageRegExp = "(?s).*No flow named.*")
    public void unknownFlowFilterFailsClearly() {
        System.setProperty("flow", "unknown");
        new GoldenCaseLoader(FrameworkConfig.get()).loadFlows();
    }
}
