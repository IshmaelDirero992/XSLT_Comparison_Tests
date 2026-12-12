package com.qa.ocp.xslt.config;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Framework-wide settings.
 *
 * Resolution order for every key (highest wins):
 *   1. JVM system property         -Dmq.host=...
 *   2. Environment variable         MQ_HOST=...   (dots become underscores, upper case)
 *   3. The environment config file  config/&lt;env&gt;.properties   (env chosen with -Denv=sit)
 *   4. config/default.properties
 *
 * Secrets (MQ / FTP passwords) should come from environment variables, never from files in Git.
 */
public final class FrameworkConfig {

    private static volatile FrameworkConfig instance;

    private final Properties props = new Properties();
    private final Path projectRoot;

    private FrameworkConfig() {
        this.projectRoot = Paths.get(System.getProperty("project.root", ".")).toAbsolutePath().normalize();
        load(projectRoot.resolve("config/default.properties"), true);
        String env = System.getProperty("env", System.getenv().getOrDefault("TEST_ENV", ""));
        if (!env.isBlank()) {
            load(projectRoot.resolve("config/" + env.trim() + ".properties"), true);
        }
    }

    public static FrameworkConfig get() {
        if (instance == null) {
            synchronized (FrameworkConfig.class) {
                if (instance == null) {
                    instance = new FrameworkConfig();
                }
            }
        }
        return instance;
    }

    /** For framework self-tests only. */
    public static synchronized void reset() {
        instance = null;
    }

    private void load(Path file, boolean required) {
        if (!Files.exists(file)) {
            if (required) {
                throw new IllegalStateException("Config file not found: " + file
                        + " (run from the project root, or pass -Dproject.root=<path>)");
            }
            return;
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(r);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read config file " + file, e);
        }
    }

    public String get(String key) {
        String sys = System.getProperty(key);
        if (sys != null && !sys.isBlank()) return sys.trim();
        String env = System.getenv(key.replace('.', '_').toUpperCase());
        if (env != null && !env.isBlank()) return env.trim();
        String val = props.getProperty(key);
        return val == null ? null : val.trim();
    }

    public String get(String key, String defaultValue) {
        String v = get(key);
        return (v == null || v.isEmpty()) ? defaultValue : v;
    }

    public String require(String key) {
        String v = get(key);
        if (v == null || v.isEmpty()) {
            throw new IllegalStateException("Missing required setting '" + key + "'. Set it in config/*.properties, "
                    + "as -D" + key + "=..., or as environment variable " + key.replace('.', '_').toUpperCase());
        }
        return v;
    }

    public int getInt(String key, int defaultValue) {
        String v = get(key);
        return (v == null || v.isEmpty()) ? defaultValue : Integer.parseInt(v);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String v = get(key);
        return (v == null || v.isEmpty()) ? defaultValue : Boolean.parseBoolean(v);
    }

    public Path projectRoot() {
        return projectRoot;
    }

    public Path resolvePath(String key, String defaultValue) {
        Path p = Paths.get(get(key, defaultValue));
        return p.isAbsolute() ? p : projectRoot.resolve(p).normalize();
    }

    public Path goldenDir() {
        return resolvePath("golden.dir", "golden");
    }

    public Path resultsDir() {
        return resolvePath("results.dir", "target/xslt-results");
    }

    /** Optional filter: run only one flow, e.g. -Dflow=ShipmentStatusREC */
    public String flowFilter() {
        return get("flow", "");
    }

    /** Optional filter: run only test cases whose folder name contains this text, e.g. -Dcase=TC01 */
    public String caseFilter() {
        return get("case", "");
    }
}
