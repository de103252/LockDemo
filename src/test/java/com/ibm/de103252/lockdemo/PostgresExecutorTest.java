package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Runs the {@link Executor} against a PostgreSQL server. Like the PostgreSQL
 * part of {@link EmbeddedDialectTest}, it runs only if the system property
 * {@value EmbeddedDialectTest#POSTGRES_URL_PROPERTY} holds the JDBC URL and the
 * JDBC driver is on the class path.
 */
@EnabledIfSystemProperty(named = EmbeddedDialectTest.POSTGRES_URL_PROPERTY, matches = ".+")
class PostgresExecutorTest {

	private static final String URL = System.getProperty(EmbeddedDialectTest.POSTGRES_URL_PROPERTY);

	private Executor left;
	private Executor right;

	@BeforeEach
	void createTable() throws SQLException {
		try (Connection c = DriverManager.getConnection(URL); Statement s = c.createStatement()) {
			s.execute("drop table if exists locktest");
			s.execute("create table locktest (id int primary key, v int)");
			s.execute("insert into locktest values (1, 1)");
		}
		left = new Executor(true);
		right = new Executor(false);
	}

	@AfterEach
	void cleanUp() throws SQLException {
		left.shutdown();
		right.shutdown();
		try (Connection c = DriverManager.getConnection(URL); Statement s = c.createStatement()) {
			s.execute("drop table if exists locktest");
		}
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		long end = System.nanoTime() + 10_000_000_000L;
		while (!condition.getAsBoolean()) {
			assertTrue(System.nanoTime() < end, "timeout");
			Thread.sleep(10);
		}
	}

	/**
	 * The Execute action sets the isolation level before every statement, also
	 * while connected, with {@code autocommit} off.
	 */
	@Test
	void isolationLevelCanBeChanged() throws InterruptedException {
		left.connect(URL);
		await(left::isConnected);
		assertEquals(IsolationLevel.ReadCommitted, left.getIsolationLevel());

		for (IsolationLevel level : new IsolationLevel[] { IsolationLevel.Serializable, IsolationLevel.RepeatableRead,
				IsolationLevel.ReadCommitted }) {
			left.setIsolationLevel(level.getIsolation());
			left.execute("select count(*) from locktest");
			await(() -> left.getCurrentXid() != null);
			assertEquals(level, left.getIsolationLevel());
			assertFalse(left.getResult().contains("Exception"), left.getResult());
			left.rollback();
			await(() -> left.getCurrentXid() == null);
		}
	}

	/**
	 * A statement that waits for a row lock is listed as WAIT, together with the
	 * lock of its blocker, and is shown under the transaction id of its panel.
	 */
	@Test
	void waitingForRowLockIsListed() throws Exception {
		left.connect(URL);
		right.connect(URL);
		await(left::isConnected);
		await(right::isConnected);

		left.execute("update locktest set v = 2 where id = 1");
		await(() -> left.getCurrentXid() != null);
		right.execute("update locktest set v = 3 where id = 1");
		await(right::isBusy);

		try (Connection c = DriverManager.getConnection(URL)) {
			c.setAutoCommit(false);
			PreparedStatement ps = c.prepareStatement(left.getLockSQL());
			boolean waiting = false;
			boolean granted = false;
			long end = System.nanoTime() + 10_000_000_000L;
			while (!(waiting && granted) && System.nanoTime() < end) {
				waiting = false;
				granted = false;
				try (ResultSet rs = ps.executeQuery()) {
					while (rs.next()) {
						if (rs.getString("XID").equals(left.getCurrentXid())) {
							granted |= rs.getString("STATE").equals("GRANT");
						} else {
							waiting |= rs.getString("STATE").equals("WAIT");
						}
					}
				}
				c.rollback();
				Thread.sleep(50);
			}
			assertTrue(granted, "no lock of the holder");
			assertTrue(waiting, "no waiting row");
		}
		left.commit();
		await(() -> !right.isBusy());
		right.rollback();
	}
}
