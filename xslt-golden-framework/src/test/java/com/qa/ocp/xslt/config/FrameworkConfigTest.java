package com.qa.ocp.xslt.config;

import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public class FrameworkConfigTest {

    private static final String[] PROPERTY_KEYS = {
            "project.root", "env", "unit.test.value", "unit.test.override", "unit.test.number",
            "unit.test.boolean", "golden.dir", "results.dir"
    };

    private final Map<String, String> originalProperties = new LinkedHashMap<>();
    private Path root;

    @BeforeMethod
    public void setUp() throws IOException {
        originalProperties.clear();
        for (String key : PROPERTY_KEYS) {
            originalProperties.put(key, System.getProperty(key));
            System.clearProperty(key);
        }

        root = Files.createTempDirectory("framework-config-test");
        Path configDir = Files.createDirectories(root.resolve("config"));
        Files.writeString(configDir.resolve("default.properties"),
                "unit.test.value=default\n"
                        + "unit.test.override=default\n"
                        + "unit.test.number=17\n"
                        + "unit.test.boolean=true\n"
                        + "golden.dir=data/golden\n"
                        + "results.dir=target/reports\n");
        Files.writeString(configDir.resolve("sit.properties"),
                "unit.test.value=sit\nunit.test.override=sit\n");
        System.setProperty("project.root", root.toString());
        System.setProperty("env", "sit");
        FrameworkConfig.reset();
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
    public void loadsDefaultAndEnvironmentFilesAndAppliesSystemPropertyOverride() {
        FrameworkConfig config = FrameworkConfig.get();
        Assert.assertEquals(config.get("unit.test.value"), "sit");
        Assert.assertEquals(config.get("unit.test.number"), "17");

        System.setProperty("unit.test.override", "  system  ");
        Assert.assertEquals(config.get("unit.test.override"), "system");
        Assert.assertEquals(config.projectRoot(), root.toAbsolutePath().normalize());
    }

    @Test
    public void typedAccessorsAndPathResolutionUseConfiguredDefaults() {
        FrameworkConfig config = FrameworkConfig.get();
        Assert.assertEquals(config.getInt("unit.test.number", 0), 17);
        Assert.assertTrue(config.getBoolean("unit.test.boolean", false));
        Assert.assertEquals(config.get("not.configured", "fallback"), "fallback");
        Assert.assertEquals(config.goldenDir(), root.resolve("data/golden").normalize());
        Assert.assertEquals(config.resultsDir(), root.resolve("target/reports").normalize());
        Assert.assertEquals(config.resolvePath("absolute.path", root.toString()), root);
    }

    @Test(expectedExceptions = IllegalStateException.class,
            expectedExceptionsMessageRegExp = "(?s).*Missing required setting.*")
    public void requireExplainsMissingSettings() {
        FrameworkConfig.get().require("unit.test.missing");
    }

    @Test(expectedExceptions = NumberFormatException.class)
    public void invalidIntegerIsNotSilentlyDefaulted() {
        System.setProperty("unit.test.number", "not-a-number");
        FrameworkConfig.get().getInt("unit.test.number", 17);
    }

    @Test(expectedExceptions = IllegalStateException.class,
            expectedExceptionsMessageRegExp = "(?s).*Config file not found.*")
    public void missingDefaultConfigurationFailsFast() throws IOException {
        Files.delete(root.resolve("config/default.properties"));
        FrameworkConfig.reset();
        FrameworkConfig.get();
    }
}
