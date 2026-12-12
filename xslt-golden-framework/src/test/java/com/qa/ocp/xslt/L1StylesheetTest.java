package com.qa.ocp.xslt;

import com.qa.ocp.xslt.compare.ComparisonResult;
import com.qa.ocp.xslt.compare.GoldenComparator;
import com.qa.ocp.xslt.config.FrameworkConfig;
import com.qa.ocp.xslt.discovery.GoldenCaseLoader;
import com.qa.ocp.xslt.model.TestCase;
import com.qa.ocp.xslt.report.ResultRecorder;
import com.qa.ocp.xslt.transform.XsltTransformer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.nio.file.Files;

/**
 * L1 - stylesheet only, no ACE, no MQ. Runs on any laptop.
 * Applies each flow's .xsl to every golden input and compares with the golden output captured from ACE.
 */
public class L1StylesheetTest {

    private static final Logger LOG = LoggerFactory.getLogger(L1StylesheetTest.class);

    private final XsltTransformer transformer = new XsltTransformer();
    private final GoldenComparator comparator = new GoldenComparator();

    @DataProvider(name = "goldenCases")
    public Object[][] goldenCases() {
        return new GoldenCaseLoader(FrameworkConfig.get()).loadCases().stream()
                .map(tc -> new Object[]{tc})
                .toArray(Object[][]::new);
    }

    @Test(dataProvider = "goldenCases", description = "L1: stylesheet output matches the ACE golden file")
    public void stylesheetMatchesGolden(TestCase tc) throws Exception {
        if (tc.expectsError()) {
            throw new SkipException(tc.displayName() + " is a negative case (expect=error) - it runs at L2 only");
        }
        long start = System.currentTimeMillis();
        byte[] actual;
        try {
            actual = transformer.transform(tc.flow().stylesheet(), tc.input(), tc.stylesheetParams());
        } catch (RuntimeException e) {
            ResultRecorder.get().recordError("L1", tc, e, System.currentTimeMillis() - start);
            throw e;
        }
        byte[] expected = Files.readAllBytes(tc.expectedOutput());
        ComparisonResult result = comparator.compare(tc.flow(), expected, actual);
        ResultRecorder.get().record("L1", tc, actual, result, null, System.currentTimeMillis() - start);
        LOG.info("{} -> {}", tc.displayName(), result.passed() ? "PASS" : "FAIL");
        Assert.assertTrue(result.passed(), "\n" + tc.displayName() + "\n" + result.report());
    }
}
