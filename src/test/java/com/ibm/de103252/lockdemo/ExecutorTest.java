package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExecutorTest {

	private Executor executor;

	@BeforeEach
	void createExecutor() {
		executor = new Executor(true);
	}

	@AfterEach
	void shutdownExecutor() {
		executor.shutdown();
	}

	/** The executor works asynchronously: wait for a condition. */
	private static void await(BooleanSupplier condition) throws InterruptedException {
		long end = System.nanoTime() + 10_000_000_000L;
		while (!condition.getAsBoolean()) {
			assertTrue(System.nanoTime() < end, "timeout");
			Thread.sleep(10);
		}
	}

	private void connectToH2() throws InterruptedException {
		executor.connect("jdbc:h2:mem:" + UUID.randomUUID());
		await(executor::isConnected);
	}

	@Test
	void resultEndsWithNewline() {
		executor.setResult("a");
		assertEquals("a\n", executor.getResult());
		executor.setResult("b\n");
		assertEquals("b\n", executor.getResult());
	}

	@Test
	void nullOrEmptyResultClearsTheResult() {
		executor.setResult("a");
		executor.setResult(null);
		assertEquals("", executor.getResult());
		executor.setResult("a");
		executor.setResult("");
		assertEquals("", executor.getResult());
	}

	@Test
	void unexpectedErrorIsShownInTheResult() throws InterruptedException {
		// Not connected: running a statement fails with a NullPointerException
		executor.execute("select 1");
		await(() -> executor.getResult().contains("Unexpected error"));
	}

	@Test
	void disconnectRunsOnTheExecutorThread() throws InterruptedException {
		connectToH2();
		executor.disconnect();
		await(() -> executor.getIsolationLevel() == null);
		assertFalse(executor.isConnected());
		// Disconnecting when not connected is harmless
		executor.disconnect();
		executor.execute("select 1");
		await(() -> executor.getResult().contains("Unexpected error"));
	}

	@Test
	void isolationLevelIsSetBeforeTheNextStatement() throws InterruptedException {
		connectToH2();
		await(() -> executor.getIsolationLevel() != null);
		assertEquals(IsolationLevel.ReadCommitted, executor.getIsolationLevel());
		executor.setIsolationLevel(IsolationLevel.Serializable.getIsolation());
		await(() -> executor.getIsolationLevel() == IsolationLevel.Serializable);
	}

	@Test
	void newStatementClosesPreviousResultSet() throws InterruptedException, SQLException {
		connectToH2();
		executor.execute("select 1");
		await(() -> executor.getResultSet() != null);
		ResultSet first = executor.getResultSet();
		assertNotNull(first);

		executor.execute("select 2");
		await(() -> executor.getResultSet() != null && executor.getResultSet() != first);
		assertTrue(first.isClosed());

		ResultSet second = executor.getResultSet();
		executor.execute("create table t (id int)");
		await(() -> executor.getResult().contains("rows affected"));
		assertTrue(second.isClosed());
		assertNull(executor.getResultSet());
	}
}
