# XSLT Golden-File Test Framework (ACE to OCP migration)

This framework compares the output of the XSLT flows with **golden files** captured on the current ACE platform. It is Phase 2 of the *XSLT flows test approach*, and it supports the Phase 3 negative tests on OCP.

| Level | What runs | Needs | Command |
|---|---|---|---|
| **L1** stylesheet | The `.xsl` file on its own, using the JDK's built-in XSLT 1.0 processor | Only Java and Maven | `run.bat` |
| **L2** flow on OCP | Golden input is put on the flow's MQ input queue, and the output is read from MQ | OCP queue manager access | `run.bat l2 "" sit` |
| **L3** end to end | Same as L2, but the output is picked up from the FTP server | FTP access | Same as L2, with `l2.output=FTP` in the flow |

---

## 1. Prerequisites

- **JDK 17 or later**. Check with `java -version`.
- **Maven 3.8 or later**. Check with `mvn -version`.
- Internet access to Maven Central for the first run, which downloads XMLUnit, TestNG, the IBM MQ client and commons-net. If your company uses Nexus or Artifactory, see *Troubleshooting*.

## 2. First run (about 2 minutes)

```bat
cd xslt-golden-framework
run.bat
```
On macOS, Linux or Git Bash, use `./run.sh`. You can also run `mvn test` directly.

**Expected result:** 20 tests run, 19 pass and 1 is skipped (`TC90_wrong_namespace_negative` runs at L2 only). Then open:

- `target/xslt-results/summary.html`: one row per case, with a link to its evidence
- `target/xslt-results/L1/<Flow>/<Case>/diff.txt` and `actual_output.*`: the evidence used for triage

In IntelliJ or Eclipse, right-click `testng-l1.xml` and choose **Run**.

## 3. Folder layout

```
config/            default.properties, sit.properties, uat.properties
stylesheets/       the .xsl files copied from the ACE project (keep their folder structure for imports)
golden/
  <FlowName>/
    flow.properties                 stylesheet, parameters, masks, queues
    TC01_<what_it_covers>/
      input.xml                     message sent into the flow
      expected_output.xml|txt|csv   CAPTURED FROM THE CURRENT ACE PLATFORM - never hand-written
      case.properties               optional: description, parameter overrides, expect=error
  _template_flow/                   copy this to add a flow (folders starting with _ are ignored)
target/xslt-results/                summary.html, summary.csv, evidence per case
```

The two `Sample` flows are working examples. Delete them once your real flows are in.

## 4. Adding a real flow

1. Copy `golden/_template_flow` to `golden/<FlowName>`, using the flow name from the inventory sheet.
2. Copy the flow's `.xsl` file and any imported or included files into `stylesheets/<FlowName>/`. Keep their relative paths, so `xsl:import href="..."` still resolves.
3. Fill in `flow.properties`:
   - `stylesheet` is the path to the main `.xsl` file.
   - Add one `stylesheet.param.<name>=` line for each parameter the flow passes.
   - `output.type` is `XML` or `TEXT`. Use `TEXT` for CSV and fixed-width output.
   - The **masks** are the SME-approved dynamic fields only (see section 5).
   - The **MQ queues** are needed for L2.
4. For each test case, create a `TCnn_<name>` folder containing `input.xml` and the `expected_output` **captured from ACE**. Use dmpmqmsg, ACE Record & Replay, or the FTP output file. Mask any personal data in both files the same way.
5. Run the new flow on its own: `run.bat l1 <FlowName>`. To run a single case, use `mvn test -Dflow=<FlowName> -Dcase=TC03`.

## 5. Masking rules (agree these with the SME)

| Setting | Example | Effect |
|---|---|---|
| `masked.elements` | `GeneratedAt, MessageId` | Ignores these element names anywhere in the document |
| `masked.attributes` | `runId` | Ignores these attribute names anywhere |
| `masked.xpaths` | `/Partner/Header/MsgId ;; //Audit/@id` | Ignores only these exact nodes. Separate entries with `;;`. Declare prefixes as `namespace.p=urn:...` |
| `text.masks` (TEXT) | `\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}` | Replaces regex matches with `<MASKED>` on both sides. Escape backslashes twice in `.properties` files |

Everything that isn't masked is compared. Whitespace and namespace prefixes are ignored. Namespace URIs, values, attributes, element order and missing or extra elements are all checked.

For TEXT output, set `text.line.ending=CRLF` or `LF` to catch a change in line endings between the servers and the containers, and `output.encoding` to catch encoding problems (negative test N6).

## 6. L2 on OCP

1. Fill in `config/sit.properties` (host, port, channel, queue manager, TLS cipher) from the OCP handover.
2. Set the credentials as **environment variables**, never in files:
   ```bat
   set MQ_USER=yourUser
   set MQ_PASSWORD=yourPassword
   ```
3. Run `run.bat l2 "" sit`.

For each case, the framework:
1. drains the output queue
2. puts `input.xml` with CCSID 1208 and format MQSTR (both configurable)
3. waits for the output: by default the next message, or a correlated one if `mq.correlate=MSGID_TO_CORRELID`
4. compares the output with the golden file
5. checks the MQMD CCSID and Format when `mq.expected.ccsid` and `mq.expected.format` are set

The bytes are read without MQ data conversion, so encoding defects aren't hidden.

**Negative cases (N1 to N5):** put `expect=error` in `case.properties` and set `mq.error.queue` (the backout queue or DLQ) in `flow.properties`. The test passes only if the message reaches the error queue and no output is produced. See `TC90_wrong_namespace_negative`.

L2 runs one case at a time, because the flows share queues. Don't run L2 at the same time as someone else testing the same flows.

## 7. Reading failures (Step 5 triage)

Every difference shows the XPath, the expected value and the actual value, for example:
```
Expected text value 'Pmb' but was 'Pietermaritzburg' - at /PartnerUpdate[1]/Events[1]/Event[2]/Location[1]/text()[1]
```
Classify each one as follows:
- **Defect:** raise a bug and attach `diff.txt` and `actual_output.*`.
- **Expected:** the SME approves it, you re-capture the golden file from ACE, and you add a note to `case.properties`.
- **Environment:** the problem is in configuration or connectivity, so it goes to DevOps.

An `ERROR` result means the case could not run, for example because a stylesheet was missing (N1/N3), there was an MQ timeout, or a connection failed.

## 8. Command reference

| Command | What it does |
|---|---|
| `mvn test` | L1 (default suite `testng-l1.xml`) |
| `mvn test -Dsuite=testng-l2.xml -Denv=sit` | L2 against SIT |
| `mvn test -Dsuite=testng-all.xml -Denv=sit` | Self-tests, L1 and L2 |
| `-Dflow=<Flow>` / `-Dcase=TC01` | Runs a single flow or case |
| `-Dmq.host=...` | Overrides any setting for one run |
| `-Dgolden.dir=D:\golden` | Uses golden files stored elsewhere, for example a shared drive |

## 9. Troubleshooting

| Symptom | Fix |
|---|---|
| `Could not resolve dependencies` / `PKIX path building failed` | Your company blocks Maven Central. Add your Nexus or Artifactory mirror to `%USERPROFILE%\.m2\settings.xml`; your DevOps team has the URL. |
| `Config file not found: ...config\default.properties` | Run from the project folder, or pass `-Dproject.root=<path>`. |
| `Golden folder not found` | Check `golden.dir` in `config/default.properties`. |
| `Stylesheet does not compile` | The stylesheet may use XSLT 2.0 features, which the ACE XSLTransform node does not support either, or an imported file is missing. |
| L1 output differs from ACE only in formatting or number format | This is a known difference between processors. Confirm at L2, and record it as "Expected" if the SME agrees. |
| `Cannot connect to queue manager (reason 2035)` | Not authorised: check MQ_USER, MQ_PASSWORD and the channel authentication rules. |
| `reason 2538 / 2059` | Host, port or listener can't be reached. Check the OCP route and port. |
| `reason 2393` | TLS problem: check `mq.ssl.cipher` and that the truststore holds the OCP certificate (`-Djavax.net.ssl.trustStore=...`). |
| No message on the output queue | The flow may be stopped, or the message is on the backout queue or DLQ. This is also how N1 to N4 show up. |
