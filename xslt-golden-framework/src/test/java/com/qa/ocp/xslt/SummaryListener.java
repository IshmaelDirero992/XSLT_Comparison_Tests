package com.qa.ocp.xslt;

import com.qa.ocp.xslt.report.ResultRecorder;
import org.testng.ISuite;
import org.testng.ISuiteListener;

/** Writes target/xslt-results/summary.csv and summary.html when the suite finishes. */
public class SummaryListener implements ISuiteListener {

    @Override
    public void onFinish(ISuite suite) {
        ResultRecorder.get().writeSummary();
    }
}
