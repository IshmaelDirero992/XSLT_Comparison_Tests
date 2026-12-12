package com.qa.ocp.xslt;

import com.qa.ocp.xslt.compare.ComparisonResult;
import com.qa.ocp.xslt.compare.TextComparator;
import com.qa.ocp.xslt.compare.XmlComparator;
import com.qa.ocp.xslt.model.FlowDefinition;
import com.qa.ocp.xslt.transform.XsltTransformer;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Proves the framework itself works: masking hides only what it should, real differences are caught,
 * empty output and encoding / line-ending problems are reported. Run these first after any framework change.
 */
public class FrameworkSelfTest {

    private final XmlComparator xml = new XmlComparator();
    private final TextComparator text = new TextComparator();

    private static FlowDefinition flow(FlowDefinition.OutputType type, List<String> maskedElements,
                                       List<String> maskedAttrs, List<String> xpaths, List<String> textMasks,
                                       String lineEnding, String encoding) {
        return new FlowDefinition("SelfTest", Path.of("."), Path.of("none.xsl"), Map.of(), type,
                maskedElements, maskedAttrs, xpaths, Map.of(), textMasks, lineEnding, encoding, true, false,
                new Properties());
    }

    private static FlowDefinition xmlFlow(List<String> maskedElements) {
        return flow(FlowDefinition.OutputType.XML, maskedElements, List.of(), List.of(), List.of(), "ANY", "UTF-8");
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    public void identicalXmlPasses() {
        String x = "<a><b>1</b></a>";
        Assert.assertTrue(xml.compare(xmlFlow(List.of()), b(x), b(x)).passed());
    }

    @Test
    public void whitespaceAndPrefixDifferencesAreIgnored() {
        String exp = "<p:a xmlns:p='urn:x'>\n   <p:b>1</p:b>\n</p:a>";
        String act = "<q:a xmlns:q='urn:x'><q:b>1</q:b></q:a>";
        ComparisonResult r = xml.compare(xmlFlow(List.of()), b(exp), b(act));
        Assert.assertTrue(r.passed(), r.report());
    }

    @Test
    public void valueChangeIsCaught() {
        ComparisonResult r = xml.compare(xmlFlow(List.of()), b("<a><State>DELIVERED</State></a>"),
                b("<a><State>IN_TRANSIT</State></a>"));
        Assert.assertFalse(r.passed());
        Assert.assertTrue(r.report().contains("DELIVERED"), r.report());
    }

    @Test
    public void missingElementIsCaught() {
        ComparisonResult r = xml.compare(xmlFlow(List.of()), b("<a><b>1</b><c>2</c></a>"), b("<a><b>1</b></a>"));
        Assert.assertFalse(r.passed());
    }

    @Test
    public void namespaceChangeIsCaught() {
        ComparisonResult r = xml.compare(xmlFlow(List.of()), b("<a xmlns='urn:v1'/>"), b("<a xmlns='urn:v2'/>"));
        Assert.assertFalse(r.passed(), "A different namespace URI must fail");
    }

    @Test
    public void maskedElementIsIgnoredButOthersStillChecked() {
        FlowDefinition f = xmlFlow(List.of("Timestamp"));
        Assert.assertTrue(xml.compare(f, b("<a><Timestamp>2026-01-01</Timestamp><b>1</b></a>"),
                b("<a><Timestamp>2026-12-12</Timestamp><b>1</b></a>")).passed());
        Assert.assertFalse(xml.compare(f, b("<a><Timestamp>x</Timestamp><b>1</b></a>"),
                b("<a><Timestamp>y</Timestamp><b>2</b></a>")).passed(), "Masking must not hide other fields");
    }

    @Test
    public void maskedAttributeAndXPathAreIgnored() {
        FlowDefinition f = flow(FlowDefinition.OutputType.XML, List.of(), List.of("runId"),
                List.of("/a/Header/MsgId", "//Audit/@id"), List.of(), "ANY", "UTF-8");
        ComparisonResult r = xml.compare(f,
                b("<a runId='1'><Header><MsgId>AAA</MsgId></Header><MsgId>KEEP</MsgId><Audit id='7' by='x'/></a>"),
                b("<a runId='2'><Header><MsgId>BBB</MsgId></Header><MsgId>KEEP</MsgId><Audit id='9' by='x'/></a>"));
        Assert.assertTrue(r.passed(), r.report());
        // the same element name outside the XPath is still compared
        Assert.assertFalse(xml.compare(f,
                b("<a><Header><MsgId>A</MsgId></Header><MsgId>KEEP</MsgId></a>"),
                b("<a><Header><MsgId>B</MsgId></Header><MsgId>CHANGED</MsgId></a>")).passed());
    }

    @Test
    public void emptyOutputFailsWithHint() {
        ComparisonResult r = xml.compare(xmlFlow(List.of()), b("<a/>"), new byte[0]);
        Assert.assertFalse(r.passed());
        Assert.assertTrue(r.report().contains("EMPTY"));
    }

    @Test
    public void malformedOutputFails() {
        ComparisonResult r = xml.compare(xmlFlow(List.of()), b("<a/>"), b("<a><b></a>"));
        Assert.assertFalse(r.passed());
        Assert.assertTrue(r.report().contains("not well-formed"));
    }

    @Test
    public void textCompareCatchesLineDifferenceAndMasks() {
        FlowDefinition f = flow(FlowDefinition.OutputType.TEXT, List.of(), List.of(), List.of(),
                List.of("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}"), "ANY", "UTF-8");
        Assert.assertTrue(text.compare(f, b("H,2026-01-01T10:00:00\nSH1,DLV\n"),
                b("H,2026-12-12T20:49:00\nSH1,DLV\n")).passed());
        ComparisonResult r = text.compare(f, b("SH1,DLV\n"), b("SH1,TRN\n"));
        Assert.assertFalse(r.passed());
        Assert.assertTrue(r.report().contains("Line 1"), r.report());
    }

    @Test
    public void textCompareEnforcesLineEndings() {
        FlowDefinition f = flow(FlowDefinition.OutputType.TEXT, List.of(), List.of(), List.of(), List.of(),
                "CRLF", "UTF-8");
        Assert.assertTrue(text.compare(f, b("a\r\nb\r\n"), b("a\r\nb\r\n")).passed());
        ComparisonResult r = text.compare(f, b("a\r\nb\r\n"), b("a\nb\n"));
        Assert.assertFalse(r.passed());
        Assert.assertTrue(r.report().contains("Line endings"), r.report());
    }

    @Test
    public void textCompareCatchesWrongEncoding() {
        FlowDefinition f = flow(FlowDefinition.OutputType.TEXT, List.of(), List.of(), List.of(), List.of(),
                "ANY", "UTF-8");
        byte[] latin1 = "café".getBytes(StandardCharsets.ISO_8859_1);
        ComparisonResult r = text.compare(f, b("café"), latin1);
        Assert.assertFalse(r.passed());
        Assert.assertTrue(r.report().contains("encoding"), r.report());
    }

    @Test
    public void missingStylesheetGivesClearError() {
        XsltTransformer t = new XsltTransformer();
        try {
            t.transform(Path.of("does-not-exist.xsl"), Path.of("pom.xml"), Map.of());
            Assert.fail("Expected an exception");
        } catch (XsltTransformer.XsltException e) {
            Assert.assertTrue(e.getMessage().contains("not found"));
        }
    }

    @Test
    public void transformerAppliesParametersAndImports() throws Exception {
        Path dir = Files.createTempDirectory("xsltself");
        Files.writeString(dir.resolve("common.xsl"),
                "<xsl:stylesheet version='1.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
                        + "<xsl:template name='tag'><Src>COMMON</Src></xsl:template></xsl:stylesheet>");
        Files.writeString(dir.resolve("main.xsl"),
                "<xsl:stylesheet version='1.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
                        + "<xsl:import href='common.xsl'/><xsl:param name='partner'/>"
                        + "<xsl:template match='/in'><out><P><xsl:value-of select='$partner'/></P>"
                        + "<xsl:call-template name='tag'/></out></xsl:template></xsl:stylesheet>");
        Files.writeString(dir.resolve("in.xml"), "<in/>");
        byte[] out = new XsltTransformer().transform(dir.resolve("main.xsl"), dir.resolve("in.xml"),
                Map.of("partner", "ACME"));
        Assert.assertTrue(xml.compare(xmlFlow(List.of()), b("<out><P>ACME</P><Src>COMMON</Src></out>"), out).passed(),
                new String(out, StandardCharsets.UTF_8));
    }
}
