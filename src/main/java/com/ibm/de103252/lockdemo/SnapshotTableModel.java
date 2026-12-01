package com.ibm.de103252.lockdemo;

import javax.swing.table.AbstractTableModel;

/**
 * Table model that shows a {@link LockMonitor.Snapshot}. It holds a copy of the
 * data and is only used on the event dispatch thread.
 */
@SuppressWarnings("serial")
final class SnapshotTableModel extends AbstractTableModel {
	private LockMonitor.Snapshot snapshot;

	SnapshotTableModel(LockMonitor.Snapshot snapshot) {
		this.snapshot = snapshot;
	}

	/**
	 * Shows another snapshot. The columns of the table are only rebuilt if the
	 * column names differ, so that the user's column widths and order are kept.
	 */
	void update(LockMonitor.Snapshot newSnapshot) {
		boolean sameColumns = snapshot.columns().equals(newSnapshot.columns());
		snapshot = newSnapshot;
		if (sameColumns) {
			fireTableDataChanged();
		} else {
			fireTableStructureChanged();
		}
	}

	@Override
	public int getRowCount() {
		return snapshot.rows().size();
	}

	@Override
	public int getColumnCount() {
		return snapshot.columns().size();
	}

	@Override
	public String getColumnName(int column) {
		return snapshot.columns().get(column);
	}

	@Override
	public Object getValueAt(int row, int column) {
		return snapshot.rows().get(row).get(column);
	}
}
