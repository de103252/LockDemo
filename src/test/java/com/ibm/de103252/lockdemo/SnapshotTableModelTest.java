package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayList;
import java.util.List;

import javax.swing.event.TableModelEvent;

import org.junit.jupiter.api.Test;

class SnapshotTableModelTest {

	private static LockMonitor.Snapshot snapshot(List<String> columns, Object... values) {
		List<List<Object>> rows = new ArrayList<>();
		for (int i = 0; i < values.length; i += columns.size()) {
			rows.add(List.of(values).subList(i, i + columns.size()));
		}
		return new LockMonitor.Snapshot(columns, rows);
	}

	@Test
	void exposesTheSnapshot() {
		SnapshotTableModel model = new SnapshotTableModel(snapshot(List.of("A", "B"), 1, "x", 2, "y"));
		assertEquals(2, model.getRowCount());
		assertEquals(2, model.getColumnCount());
		assertEquals("B", model.getColumnName(1));
		assertEquals("y", model.getValueAt(1, 1));
	}

	@Test
	void sameColumnsFireDataChangeOnly() {
		SnapshotTableModel model = new SnapshotTableModel(snapshot(List.of("A")));
		List<TableModelEvent> events = new ArrayList<>();
		model.addTableModelListener(events::add);

		model.update(snapshot(List.of("A"), 1));

		assertEquals(1, events.size());
		assertNotEquals(TableModelEvent.HEADER_ROW, events.get(0).getFirstRow(), "must not be a structure change");
		assertEquals(1, model.getRowCount());
	}

	@Test
	void differentColumnsFireStructureChange() {
		SnapshotTableModel model = new SnapshotTableModel(snapshot(List.of("A")));
		List<TableModelEvent> events = new ArrayList<>();
		model.addTableModelListener(events::add);

		model.update(snapshot(List.of("A", "B")));

		assertEquals(1, events.size());
		assertEquals(TableModelEvent.HEADER_ROW, events.get(0).getFirstRow());
		assertEquals(2, model.getColumnCount());
	}
}
