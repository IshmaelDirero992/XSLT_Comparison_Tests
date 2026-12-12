package com.qa.ocp.xslt;

import com.qa.ocp.xslt.compare.ComparisonResult;
import com.qa.ocp.xslt.compare.GoldenComparator;
import com.qa.ocp.xslt.config.FrameworkConfig;
import com.qa.ocp.xslt.discovery.GoldenCaseLoader;
import com.qa.ocp.xslt.model.TestCase;
import com.qa.ocp.xslt.report.ResultRecorder;
import com.qa.ocp.xslt.transport.FtpOutputFetcher;
import com.qa.ocp.xslt.transport.MqClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * L2 / L3 - the real flow running on OCP.
 *   1. drain the output queue (so we only see our own message)
 *   2. put golden input.xml on the flow's input queue
 *   3. capture the output from MQ (L2) or from the FTP server (L3, l2.output=FTP)
 *   4. compare with the golden file, then assert MQMD CCSID / Format if configured
 *
 * Negative cases (case.properties: expect=error): the message must arrive on mq.error.queue
 * (backout queue or DLQ) and NO output may be produced.
 *
 * Cases are skipped when MQ is not configured (mq.host empty) or the flow has no mq.input.queue.
 * Tests run one at a time on purpose: the flows share queues.
 */
public class L2FlowOnOcpTest {

    private static final Logger LOG = LoggerFactory.getLogger(L2FlowOnOcpTest.class);

    private final FrameworkConfig cfg = FrameworkConfig.get();
    private final GoldenComparator comparator = new GoldenComparator();
    private MqClient mq;

    @DataProvider(name = "goldenCases")
    public Object[][] goldenCases() {
        return new GoldenCaseLoader(cfg).loadCases().stream()
                .map(tc -> new Object[]{tc})
                .toArray(Object[][]::new);
    }

    @Test(dataProvider = "goldenCases", description = "L2: flow on OCP produces the golden output")
    public void flowOnOcpMatchesGolden(TestCase tc) throws Exception {
        String inputQueue = tc.property("mq.input.queue");
        if (cfg.get("mq.host", "").isEmpty()) {
            throw new SkipException("L2 skipped: mq.host is not set (see config/sit.properties)");
        }
        if (inputQueue == null || inputQueue.isEmpty()) {
            throw new SkipException(tc.displayName() + ": no mq.input.queue in flow.properties");
        }
        long start = System.currentTimeMillis();
        try {
            if (tc.expectsError()) {
                runNegative(tc, inputQueue, start);
            } else {
                runPositive(tc, inputQueue, start);
            }
        } catch (AssertionError | SkipException e) {
            throw e;
        } catch (RuntimeException e) {
            ResultRecorder.get().recordError("L2", tc, e, System.currentTimeMillis() - start);
            throw e;
        }
    }

    private void runPositive(TestCase tc, String inputQueue, long start) throws Exception {
        String output = tc.property("l2.output") == null ? "MQ" : tc.property("l2.output").toUpperCase();
        long timeout = cfg.getInt("mq.get.timeout.ms", 30_000);
        MqClient client = mq();

        String outputQueue = tc.property("mq.output.queue");
        if ("MQ".equals(output)) {
            Assert.assertNotNull(outputQueue, tc.displayName() + ": mq.output.queue is required when l2.output=MQ");
            if (cfg.getBoolean("mq.drain.before", true)) client.drain(outputQueue);
        }

        Instant sent = Instant.now();
        byte[] msgId = client.put(inputQueue, Files.readAllBytes(tc.input()),
                Integer.parseInt(prop(tc, "mq.input.ccsid", "1208")), prop(tc, "mq.input.format", "MQSTR"));

        byte[] actual;
        List<String> mqmdProblems = new ArrayList<>();
        String info;
        if ("FTP".equals(output)) {
            FtpOutputFetcher.RemoteFile file = new FtpOutputFetcher(cfg)
                    .await(tc.property("ftp.remote.dir"), prop(tc, "ftp.file.pattern", "*"), sent,
                            cfg.getInt("ftp.timeout.ms", 60_000))
                    .orElseThrow(() -> new AssertionError(tc.displayName() + ": no output file appeared in "
                            + tc.property("ftp.remote.dir") + " within the timeout"));
            actual = file.content();
            info = "Output file: " + file.name();
        } else {
            byte[] correl = "MSGID_TO_CORRELID".equalsIgnoreCase(prop(tc, "mq.correlate", "NONE")) ? msgId : null;
            MqClient.MqResponse resp = client.get(outputQueue, correl, timeout);
            if (resp == null) {
                AssertionError e = new AssertionError(tc.displayName() + ": no message on " + outputQueue
                        + " within " + timeout + " ms. Check the flow is running and look at its backout queue / DLQ.");
                ResultRecorder.get().recordError("L2", tc, e, System.currentTimeMillis() - start);
                throw e;
            }
            actual = resp.body();
            info = "MQMD: CCSID=" + resp.ccsid() + " Encoding=" + resp.encoding() + " Format=" + resp.format();
            String expCcsid = tc.property("mq.expected.ccsid");
            if (expCcsid != null && !expCcsid.isEmpty() && Integer.parseInt(expCcsid) != resp.ccsid()) {
                mqmdProblems.add("MQMD CCSID expected " + expCcsid + " but was " + resp.ccsid());
            }
            String expFormat = tc.property("mq.expected.format");
            if (expFormat != null && !expFormat.isEmpty() && !expFormat.equals(resp.format())) {
                mqmdProblems.add("MQMD Format expected " + expFormat + " but was " + resp.format());
            }
        }

        ComparisonResult result = comparator.compare(tc.flow(), Files.readAllBytes(tc.expectedOutput()), actual);
        if (!mqmdProblems.isEmpty()) {
            List<String> all = new ArrayList<>(mqmdProblems);
            all.addAll(result.differences());
            result = ComparisonResult.fail(all, result.totalDifferences() + mqmdProblems.size());
        }
        ResultRecorder.get().record("L2", tc, actual, result, info, System.currentTimeMillis() - start);
        LOG.info("{} -> {} ({})", tc.displayName(), result.passed() ? "PASS" : "FAIL", info);
        Assert.assertTrue(result.passed(), "\n" + tc.displayName() + "\n" + info + "\n" + result.report());
    }

    private void runNegative(TestCase tc, String inputQueue, long start) throws Exception {
        String errorQueue = tc.property("mq.error.queue");
        Assert.assertNotNull(errorQueue, tc.displayName() + ": negative cases need mq.error.queue (backout queue or DLQ)");
        String outputQueue = tc.property("mq.output.queue");
        MqClient client = mq();
        client.drain(errorQueue);
        if (outputQueue != null) client.drain(outputQueue);

        client.put(inputQueue, Files.readAllBytes(tc.input()),
                Integer.parseInt(prop(tc, "mq.input.ccsid", "1208")), prop(tc, "mq.input.format", "MQSTR"));

        List<String> problems = new ArrayList<>();
        MqClient.MqResponse err = client.get(errorQueue, null, cfg.getInt("mq.error.timeout.ms", 60_000));
        if (err == null) {
            problems.add("Message did NOT reach the error path " + errorQueue + " - it may be lost or stuck");
        }
        if (outputQueue != null) {
            MqClient.MqResponse out = client.get(outputQueue, null, cfg.getInt("mq.no.output.wait.ms", 5_000));
            if (out != null) {
                problems.add("Output WAS produced on " + outputQueue + " (" + out.body().length
                        + " bytes) - bad data would reach the partner");
            }
        }
        ComparisonResult result = problems.isEmpty() ? ComparisonResult.pass() : ComparisonResult.fail(problems, problems.size());
        ResultRecorder.get().record("L2", tc, err == null ? null : err.body(), result,
                "Negative case: expect message on " + errorQueue, System.currentTimeMillis() - start);
        Assert.assertTrue(result.passed(), "\n" + tc.displayName() + "\n" + result.report());
    }

    private MqClient mq() {
        if (mq == null) mq = new MqClient(cfg);
        return mq;
    }

    private static String prop(TestCase tc, String key, String def) {
        String v = tc.property(key);
        return v == null || v.isEmpty() ? def : v;
    }

    @AfterClass(alwaysRun = true)
    public void disconnect() {
        if (mq != null) mq.close();
    }
}
