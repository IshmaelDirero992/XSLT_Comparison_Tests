package com.qa.ocp.xslt.transform;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.xml.XMLConstants;
import javax.xml.transform.ErrorListener;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * L1: applies a stylesheet to an input file with the JDK's built-in XSLT 1.0 processor - no ACE needed.
 *
 * Note: ACE's XSLTransform node uses its own processor, so tiny differences (e.g. attribute order,
 * number formatting) are possible. L1 proves the mapping logic and that the .xsl files are intact;
 * the golden files captured from ACE remain the final reference for L2/L3.
 */
public final class XsltTransformer {

    private static final Logger LOG = LoggerFactory.getLogger(XsltTransformer.class);

    private final TransformerFactory factory;
    private final Map<String, CachedTemplates> cache = new ConcurrentHashMap<>();

    public XsltTransformer() {
        // newDefaultInstance() = always the JDK processor, even if another XSLT engine is on the classpath
        this.factory = TransformerFactory.newDefaultInstance();
        try {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        } catch (TransformerConfigurationException e) {
            throw new IllegalStateException(e);
        }
        // Block external DTDs; allow xsl:import / xsl:include / document() from local files only
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "file");
    }

    /**
     * @return the raw output bytes, exactly as the stylesheet's xsl:output encoding wrote them
     */
    public byte[] transform(Path stylesheet, Path input, Map<String, String> params) {
        if (!Files.exists(stylesheet)) {
            throw new XsltException("Stylesheet not found: " + stylesheet, List.of());
        }
        CollectingErrorListener errors = new CollectingErrorListener();
        try {
            Transformer t = templates(stylesheet).newTransformer();
            t.setErrorListener(errors);
            params.forEach(t::setParameter);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            t.transform(new StreamSource(input.toFile()), new StreamResult(out));
            return out.toByteArray();
        } catch (TransformerException e) {
            throw new XsltException("XSLT failed for " + stylesheet.getFileName() + " on " + input + ": "
                    + e.getMessageAndLocation(), errors.messages, e);
        }
    }

    private Templates templates(Path stylesheet) throws TransformerConfigurationException {
        String key = stylesheet.toAbsolutePath().normalize().toString();
        long modified;
        try {
            modified = Files.getLastModifiedTime(stylesheet).toMillis();
        } catch (IOException e) {
            throw new TransformerConfigurationException(e);
        }
        CachedTemplates cached = cache.get(key);
        if (cached != null && cached.modified == modified) {
            return cached.templates;
        }
        CollectingErrorListener errors = new CollectingErrorListener();
        factory.setErrorListener(errors);
        try {
            Templates t = factory.newTemplates(new StreamSource(stylesheet.toFile()));
            cache.put(key, new CachedTemplates(t, modified));
            LOG.debug("Compiled stylesheet {}", stylesheet);
            return t;
        } catch (TransformerConfigurationException e) {
            throw new XsltException("Stylesheet does not compile: " + stylesheet + " - " + e.getMessageAndLocation(),
                    errors.messages, e);
        }
    }

    private record CachedTemplates(Templates templates, long modified) { }

    private static final class CollectingErrorListener implements ErrorListener {
        final List<String> messages = new ArrayList<>();

        @Override public void warning(TransformerException e) { messages.add("WARNING: " + e.getMessageAndLocation()); }
        @Override public void error(TransformerException e) { messages.add("ERROR: " + e.getMessageAndLocation()); }
        @Override public void fatalError(TransformerException e) throws TransformerException {
            messages.add("FATAL: " + e.getMessageAndLocation());
            throw e;
        }
    }

    /** Thrown when a stylesheet is missing, does not compile, or fails at runtime. */
    public static final class XsltException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient List<String> details;

        XsltException(String message, List<String> details) {
            super(message);
            this.details = List.copyOf(details);
        }

        XsltException(String message, List<String> details, Throwable cause) {
            super(message + (details.isEmpty() ? "" : "\n  " + String.join("\n  ", details)), cause);
            this.details = List.copyOf(details);
        }

        public List<String> details() { return details; }
    }
}
