package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Color;

import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

import org.junit.jupiter.api.Test;

class LockStateRendererTest {

	private static Color background(LockStateRenderer renderer, JTable table, int row, int column) {
		return renderer.getTableCellRendererComponent(table, table.getValueAt(row, column), false, false, row, column)
				.getBackground();
	}

	/**
	 * The renderer outlives the table model: after a reconnect to another database
	 * the columns are different, and the highlighting must follow them.
	 */
	@Test
	void followsColumnsOfANewModel() {
		LockStateRenderer renderer = new LockStateRenderer();
		JTable table = new JTable(new DefaultTableModel(new Object[][] { { "1", "X", "T", "TABLE", "GRANT" } },
				new Object[] { "XID", "MODE", "TABLENAME", "LOCKNAME", "STATE" }));
		assertEquals(LockStateRenderer.EXCLUSIVE_COLOR, background(renderer, table, 0, 0));

		table.setModel(new DefaultTableModel(new Object[][] { { "GRANT", "1", "S", "T", "TABLE" } },
				new Object[] { "STATE", "XID", "MODE", "TABLENAME", "LOCKNAME" }));
		assertEquals(LockStateRenderer.SHARED_COLOR, background(renderer, table, 0, 0));
	}

	/** A column that the new model does not have must not keep its old index. */
	@Test
	void forgetsColumnsMissingInANewModel() {
		LockStateRenderer renderer = new LockStateRenderer();
		JTable table = new JTable(new DefaultTableModel(new Object[][] { { "1", "X", "T", "TABLE", "GRANT" } },
				new Object[] { "XID", "MODE", "TABLENAME", "LOCKNAME", "STATE" }));
		assertEquals(LockStateRenderer.EXCLUSIVE_COLOR, background(renderer, table, 0, 0));

		table.setModel(new DefaultTableModel(new Object[][] { { "1", "T", "TABLE", "GRANT" } },
				new Object[] { "XID", "TABLENAME", "LOCKNAME", "STATE" }));
		assertEquals(table.getBackground(), background(renderer, table, 0, 0));
	}

	/** The Db2 query has no MODE column; STATE holds the lock mode. */
	@Test
	void usesStateAsModeWithoutModeColumn() {
		LockStateRenderer renderer = new LockStateRenderer();
		JTable table = new JTable(new DefaultTableModel(
				new Object[][] { { "1", "IX", "T" }, { "1", "X", "T" }, { "1", "S", "T" } },
				new Object[] { "LUWID", "STATE", "OBJECT" }));
		assertEquals(LockStateRenderer.INTENT_EXCLUSIVE_COLOR, background(renderer, table, 0, 0));
		assertEquals(LockStateRenderer.EXCLUSIVE_COLOR, background(renderer, table, 1, 0));
		assertEquals(LockStateRenderer.SHARED_COLOR, background(renderer, table, 2, 0));
	}

	/** Without a column that names the resource, a waiter must not color every row. */
	@Test
	void waiterWithoutResourceColumnConflictsWithNothing() {
		LockStateRenderer renderer = new LockStateRenderer();
		JTable table = new JTable(new DefaultTableModel(new Object[][] { { "1", "S", "GRANT" }, { "2", "S", "WAIT" } },
				new Object[] { "XID", "MODE", "STATE" }));
		assertEquals(LockStateRenderer.SHARED_COLOR, background(renderer, table, 0, 0));
		assertEquals(LockStateRenderer.WAITING_COLOR, background(renderer, table, 1, 0));
	}

	/** The waiters are cached, but a change of the data must be noticed. */
	@Test
	void followsChangedData() {
		LockStateRenderer renderer = new LockStateRenderer();
		DefaultTableModel model = new DefaultTableModel(
				new Object[][] { { "1", "X", "T", "TABLE", "GRANT" }, { "2", "X", "T", "TABLE", "GRANT" } },
				new Object[] { "XID", "MODE", "TABLENAME", "LOCKNAME", "STATE" });
		JTable table = new JTable(model);
		assertEquals(LockStateRenderer.EXCLUSIVE_COLOR, background(renderer, table, 0, 0));

		model.setValueAt("WAIT", 1, 4);
		assertEquals(LockStateRenderer.CONFLICT_COLOR, background(renderer, table, 0, 0));
		assertEquals(LockStateRenderer.WAITING_COLOR, background(renderer, table, 1, 0));
	}

	@Test
	void followsMovedColumns() {
		LockStateRenderer renderer = new LockStateRenderer();
		JTable table = new JTable(new DefaultTableModel(new Object[][] { { "1", "X", "T", "TABLE", "GRANT" } },
				new Object[] { "XID", "MODE", "TABLENAME", "LOCKNAME", "STATE" }));
		assertEquals(LockStateRenderer.EXCLUSIVE_COLOR, background(renderer, table, 0, 0));

		table.moveColumn(1, 4);
		assertEquals(LockStateRenderer.EXCLUSIVE_COLOR, background(renderer, table, 0, 0));
	}
}
