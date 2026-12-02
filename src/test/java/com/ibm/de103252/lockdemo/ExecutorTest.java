package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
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
	void allNumericTypesAreRightAligned() {
		for (int type : new int[] { Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT, Types.REAL,
				Types.FLOAT, Types.DOUBLE, Types.DECIMAL, Types.NUMERIC }) {
			assertTrue(Executor.isNumericType(type), "type " + type);
		}
		assertFalse(Executor.isNumericType(Types.VARCHAR));
		assertFalse(Executor.isNumericType(Types.DATE));
	}

	@Test
	void numericColumnsAreRightAlignedInTheResult() throws InterruptedException {
		connectToH2();
		executor.execute("select cast(1 as tinyint) a, cast(2 as real) b, cast(3 as numeric(5,1)) c, 'x' d");
		// The statement only shows the header; the rows are fetched one at a time
		await(executor::isResultSetOpen);
		executor.next();
		await(() -> executor.getResult().lines().anyMatch(l -> l.matches(".*3\\.0 +x\\s*")));
		String row = executor.getResult().lines().filter(l -> l.matches(".*3\\.0 +x\\s*")).findFirst().get();
		// Right-aligned: the numbers are padded on the left, so each of the three
		// numeric columns is preceded by blanks (left-aligned, the row would start
		// with "1" and the text column would be directly after "3.0 ")
		assertTrue(row.matches(" +1 +2\\.0 +3\\.0 +x\\s*"), row);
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
	void scriptStopsAtTheFirstError() throws InterruptedException {
		connectToH2();
		executor.execute("create table s (id int); insert into nosuchtable values (1); insert into s values (1);");
		await(() -> executor.getResult().contains("Script stopped"));
		assertFalse(executor.getResult().contains("insert into s"));
		assertFalse(executor.isInTransaction());
	}

	@Test
	void connectingTwiceKeepsTheFirstConnection() throws InterruptedException, SQLException {
		String url = "jdbc:h2:mem:" + UUID.randomUUID();
		executor.connect(url);
		executor.connect(url);
		await(executor::isConnected);
		java.sql.Connection first = executor.getConnection();
		// The second request is queued after the first one; once this statement has
		// run, it has been handled too
		executor.execute("select 1");
		await(() -> executor.getResultSet() != null);
		assertSame(first, executor.getConnection());
		assertFalse(first.isClosed());
	}

	@Test
	void failedCommitKeepsTheTransaction() throws InterruptedException, SQLException {
		connectToH2();
		executor.execute("create table c (id int primary key)");
		await(() -> executor.getResult().contains("rows affected"));
		executor.execute("insert into c values (1)");
		await(() -> executor.isInTransaction());
		// Closing the connection behind the executor's back makes the commit fail
		executor.getConnection().close();
		executor.commit();
		await(() -> executor.getResult().contains("Exception"));
		assertTrue(executor.isInTransaction());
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
