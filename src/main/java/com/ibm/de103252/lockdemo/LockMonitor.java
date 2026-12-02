package com.ibm.de103252.lockdemo;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.SwingUtilities;

/**
 * Runs the lock query repeatedly on a thread of its own, with a connection of
 * its own, and hands a {@link Snapshot} of each changed result to a listener on
 * the event dispatch thread.
 * <p>
 * Only the monitor thread touches JDBC objects. The snapshots are immutable
 * copies, so the Swing components never read a result set that is being
 * refreshed.
 */
final class LockMonitor {

	/** An immutable copy of the result of the lock query. */
	record Snapshot(List<String> columns, List<List<Object>> rows) {
	}

	private static final Logger LOGGER = Logger.getLogger(LockMonitor.class.getName());

	static final int UPDATE_INTERVAL_MS = 250;

	private static final int RECONNECT_INTERVAL_MS = 2000;

	private final String url;
	private final String sql;
	private final Consumer<Snapshot> listener;
	private final Thread thread = new Thread(this::run, "lock-monitor");
	private volatile boolean closed;

	/**
	 * @param url      the JDBC URL of the database to monitor
	 * @param sql      the lock query
	 * @param listener receives a snapshot on the event dispatch thread whenever the
	 *                 result differs from the previous one; not called after
	 *                 {@link #close()}
	 */
	LockMonitor(String url, String sql, Consumer<Snapshot> listener) {
		this.url = url;
		this.sql = sql;
		this.listener = listener;
		thread.setDaemon(true);
	}

	void start() {
		thread.start();
	}

	/** Stops the monitor and closes its connection. Can be called from any thread. */
	void close() {
		closed = true;
		thread.interrupt();
	}

	private void run() {
		String connectError = null;
		while (!closed) {
			try (Connection connection = DriverManager.getConnection(url)) {
				monitor(connection);
			} catch (SQLException e) {
				// Try again, for example when the database is not up yet; report a
				// persistent failure once
				if (!closed && !e.toString().equals(connectError)) {
					LOGGER.log(Level.SEVERE, "Cannot connect to monitor the locks", e);
				}
				connectError = e.toString();
			}
			if (!closed) {
				try {
					Thread.sleep(RECONNECT_INTERVAL_MS);
				} catch (InterruptedException e) {
					return;
				}
			}
		}
	}

	/** Queries until closed. */
	private void monitor(Connection connection) {
		Snapshot previous = null;
		String lastError = null;
		while (!closed) {
			try {
				Snapshot snapshot = query(connection);
				lastError = null;
				if (!snapshot.equals(previous)) {
					previous = snapshot;
					publish(snapshot);
				}
			} catch (SQLException e) {
				// Report a persistent failure once, not every few milliseconds
				if (!closed && !e.toString().equals(lastError)) {
					LOGGER.log(Level.SEVERE, "Error updating lock info", e);
				}
				lastError = e.toString();
				if (isConnectionLost(connection)) {
					// Leave, so that run() connects again
					return;
				}
			}
			try {
				Thread.sleep(UPDATE_INTERVAL_MS);
			} catch (InterruptedException e) {
				// close() interrupts the thread
				return;
			}
		}
	}

	private static boolean isConnectionLost(Connection connection) {
		try {
			return connection.isClosed() || !connection.isValid(2);
		} catch (SQLException e) {
			return true;
		}
	}

	private Snapshot query(Connection connection) throws SQLException {
		try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
			ResultSetMetaData md = rs.getMetaData();
			int columnCount = md.getColumnCount();
			List<String> columns = new ArrayList<>();
			for (int i = 1; i <= columnCount; i++) {
				columns.add(md.getColumnLabel(i));
			}
			List<List<Object>> rows = new ArrayList<>();
			while (rs.next()) {
				List<Object> row = new ArrayList<>();
				for (int i = 1; i <= columnCount; i++) {
					row.add(comparable(rs.getObject(i)));
				}
				rows.add(row);
			}
			return new Snapshot(columns, rows);
		}
	}

	/**
	 * Arrays are equal only if they are the same object, which would make every
	 * snapshot differ from the previous one. Binary values are shown as text.
	 */
	private static Object comparable(Object value) {
		if (value instanceof byte[] bytes) {
			return HexFormat.of().formatHex(bytes);
		}
		return value;
	}

	private void publish(Snapshot snapshot) {
		SwingUtilities.invokeLater(() -> {
			// The monitor may have been closed since the snapshot was taken
			if (!closed) {
				listener.accept(snapshot);
			}
		});
	}
}
