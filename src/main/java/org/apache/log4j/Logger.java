package org.apache.log4j;

import org.slf4j.LoggerFactory;

/**
 * Private stand-in for the log4j 1.x logger, containing only what JSBML uses. Messages go to SLF4J, but
 * debug is always reported as off.
 * <p>
 * Cytoscape's root log level is ALL, so through pax-logging JSBML sees debug as enabled. JSBML 1.6.1 then
 * builds debug messages while it parses MathML, and for any expression with two or more operands that throws
 * a LevelVersionError, which makes the whole import fail. Building the messages also makes large models slow.
 * pax-logging ignores Logger.setLevel(), so the level cannot be lowered from here.
 * <p>
 * The bundle must not import org.apache.log4j (see Import-Package in pom.xml), or this class is not used.
 */
public class Logger {

	private final org.slf4j.Logger delegate;

	private Logger(org.slf4j.Logger delegate) {
		this.delegate = delegate;
	}

	public static Logger getLogger(Class<?> type) {
		return new Logger(LoggerFactory.getLogger(type));
	}

	public boolean isDebugEnabled() {
		return false;
	}

	public void debug(Object message) {
	}

	public void debug(Object message, Throwable t) {
	}

	public void info(Object message) {
		delegate.info(String.valueOf(message));
	}

	public void warn(Object message) {
		delegate.warn(String.valueOf(message));
	}

	public void warn(Object message, Throwable t) {
		delegate.warn(String.valueOf(message), t);
	}

	public void error(Object message) {
		delegate.error(String.valueOf(message));
	}

	public void error(Object message, Throwable t) {
		delegate.error(String.valueOf(message), t);
	}

	public void fatal(Object message) {
		delegate.error(String.valueOf(message));
	}

	public void log(Priority priority, Object message) {
		delegate.info(String.valueOf(message));
	}
}
