package com.qa.ocp.xslt.compare;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

public class ComparisonResultTest {

    @Test
    public void passResultHasNoDifferencesAndHasHumanReadableReport() {
        ComparisonResult result = ComparisonResult.pass();

        Assert.assertTrue(result.passed());
        Assert.assertTrue(result.differences().isEmpty());
        Assert.assertEquals(result.totalDifferences(), 0);
        Assert.assertTrue(result.report().contains("MATCH"));
        Assert.assertEquals(result.toString(), result.report());
    }

    @Test
    public void failureReportListsDifferencesAndKeepsReportedCount() {
        ComparisonResult result = ComparisonResult.fail(List.of("first", "second"), 4);

        Assert.assertFalse(result.passed());
        Assert.assertEquals(result.differences(), List.of("first", "second"));
        Assert.assertEquals(result.totalDifferences(), 4);
        Assert.assertTrue(result.report().contains("4 difference(s) found (first 2 shown)"));
        Assert.assertTrue(result.report().contains("1. first"));
        Assert.assertTrue(result.report().contains("2. second"));
    }

    @Test
    public void failureTotalCannotBeLessThanDifferenceListSize() {
        List<String> differences = new ArrayList<>(List.of("missing element", "changed value"));
        ComparisonResult result = ComparisonResult.fail(differences, 1);
        differences.add("later mutation");

        Assert.assertEquals(result.totalDifferences(), 2);
        Assert.assertEquals(result.differences(), List.of("missing element", "changed value"));
        Assert.assertTrue(result.report().contains("2 difference(s) found"));
        Assert.assertThrows(UnsupportedOperationException.class, () -> result.differences().add("another"));
    }

    @Test
    public void singleReasonFailureContainsOneDifference() {
        ComparisonResult result = ComparisonResult.fail("file missing");

        Assert.assertFalse(result.passed());
        Assert.assertEquals(result.totalDifferences(), 1);
        Assert.assertEquals(result.differences(), List.of("file missing"));
        Assert.assertTrue(result.report().contains("file missing"));
    }
}
