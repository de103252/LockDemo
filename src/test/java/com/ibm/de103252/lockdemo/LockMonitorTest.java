package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class LockMonitorTest {

	private static final String SQL = "SELECT ID, NAME FROM T ORDER BY ID";

	@Test
	void publishesChangedSnapshotsOnTheEventThreadAndStopsAfterClose() throws Exception {
		String url = "jdbc:h2:mem:lockmonitor;DB_CLOSE_DELAY=-1";
		try (Connection setup = DriverManager.getConnection(url); Statement st = setup.createStatement()) {
			st.execute("CREATE TABLE T (ID INT, NAME VARCHAR(10))");
			st.execute("INSERT INTO T VALUES (1, 'a')");

			BlockingQueue<LockMonitor.Snapshot> snapshots = new LinkedBlockingQueue<>();
			BlockingQueue<Boolean> onEventThread = new LinkedBlockingQueue<>();
			LockMonitor monitor = new LockMonitor(url, SQL, s -> {
				onEventThread.add(SwingUtilities.isEventDispatchThread());
				snapshots.add(s);
			});
			monitor.start();
			try {
				LockMonitor.Snapshot first = snapshots.poll(5, TimeUnit.SECONDS);
				assertNotNull(first);
				assertEquals(List.of("ID", "NAME"), first.columns());
				assertEquals(List.of(List.of(1, "a")), first.rows());
				assertTrue(onEventThread.poll());

				// An unchanged result is not published again
				assertNull(snapshots.poll(3 * LockMonitor.UPDATE_INTERVAL_MS, TimeUnit.MILLISECONDS));

				st.execute("INSERT INTO T VALUES (2, 'b')");
				LockMonitor.Snapshot second = snapshots.poll(5, TimeUnit.SECONDS);
				assertNotNull(second);
				assertEquals(2, second.rows().size());
			} finally {
				monitor.close();
			}

			// Nothing is delivered after close(), even if the data changes
			SwingUtilities.invokeAndWait(() -> {
			});
			snapshots.clear();
			st.execute("INSERT INTO T VALUES (3, 'c')");
			assertNull(snapshots.poll(3 * LockMonitor.UPDATE_INTERVAL_MS, TimeUnit.MILLISECONDS));
		}
	}
}
