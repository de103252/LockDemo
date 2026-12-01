package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Date;
import java.util.Properties;

import org.junit.jupiter.api.Test;

class LoggingConfigurationTest {

	private static Properties load() throws IOException {
		Properties properties = new Properties();
		try (InputStream in = LockDemo.class.getResourceAsStream("/logging.properties")) {
			assertNotNull(in, "logging.properties is not on the class path");
			properties.load(in);
		}
		return properties;
	}

	/** An illegal format makes SimpleFormatter silently fall back to its default. */
	@Test
	void simpleFormatterFormatIsValid() throws IOException {
		String format = load().getProperty("java.util.logging.SimpleFormatter.format");
		String line = String.format(format, new Date(0), "source", "logger", "INFO", "message", null);
		assertTrue(line.contains("logger message"), line);
	}
}
