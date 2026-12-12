# XSLT_Comparison_Tests
Every ACE flow that uses XSLT must produce the same output on OCP as it does on the current platform, for the same input. Messages that fail must also land in the right error path, with no loss


In ACE, the XSLTransform node applies the stylesheet within the flow. A typical flow is MQInput → XSLTransform → MQOutput / FileOutput (FTP). The stylesheet can be fixed on the node, deployed in the BAR file, or chosen at runtime from message properties. ESQL usually handles routing, headers and enrichment, while XSLT reshapes the message body.
Why XSLT is used in the flows
• Each partner or system needs its own format, and each mapping is its own .xsl file.
• Mapping logic stays separate from transport, routing and error handling.
• It is an open standard. Many stylesheets date from earlier Message Broker or IIB platforms and carried forward unchanged.
• Mapping specialists can maintain it without ACE development skills.
• It supports canonical-model designs: partner format → canonical → target format.
Why this matters for testing
• The .xsl files should move to OCP unchanged, so identical output is a clear pass/fail test.
• Stylesheets can be tested outside ACE with standard Java, which separates mapping defects from environment defects.
• The OCP risks sit around the stylesheet: packaging, file paths, encoding, timezone, restarts and scaling.
