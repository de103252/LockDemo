package com.ibm.de103252.lockdemo;

import java.awt.Color;
import java.awt.Component;
import java.util.HashSet;
import java.util.Set;

import javax.swing.JTable;
import javax.swing.event.TableModelListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableModel;

/**
 * Custom table cell renderer that highlights lock conflicts. Rows with
 * conflicting locks are highlighted in different colors.
 */
public class LockStateRenderer extends DefaultTableCellRenderer {
	private static final long serialVersionUID = 1L;

	// Color scheme for highlighting
	static final Color CONFLICT_COLOR = Color.RED;
	static final Color WAITING_COLOR = Color.ORANGE;
	static final Color EXCLUSIVE_COLOR = new Color(255, 100, 100);
	static final Color INTENT_EXCLUSIVE_COLOR = new Color(255, 180, 180);
	static final Color SHARED_COLOR = Color.GREEN;
	static final Color INTENT_SHARED_COLOR = SHARED_COLOR.brighter();
	static final Color UPDATE_COLOR = new Color(150, 150, 255);
	static final Color HIGHLIGHT_FOREGROUND = Color.BLACK;

	private int modeColumn = -1;
	private int stateColumn = -1;
	private int tableColumn = -1;
	private int locknameColumn = -1;

	/**
	 * The resources that a lock request waits for. It is needed for every cell, but
	 * only changes with the data, so it is computed once per change of the model.
	 */
	private Set<String> resourcesWithWaiters;
	private TableModel observedModel;
	private final TableModelListener invalidator = e -> resourcesWithWaiters = null;

	@Override
	public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus,
			int row, int column) {

		Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);

		// Don't override selection color
		if (isSelected) {
			return c;
		}
		findColumnIndices(table);
		observe(table.getModel());
		if (resourcesWithWaiters == null) {
			resourcesWithWaiters = findResourcesWithWaiters(table);
		}

		String resource = getResourceKey(table, row);
		String mode = getColumnValue(table, row, modeColumn).toUpperCase();
		String state = getColumnValue(table, row, stateColumn).toUpperCase();

		Color col;
		boolean highlighted = true;
		if (state.equals("WAIT")) {
			col = WAITING_COLOR;
		} else if (resource != null && resourcesWithWaiters.contains(resource)) {
			col = CONFLICT_COLOR;
		} else {
			col = switch (mode) {
			case "IX" -> INTENT_EXCLUSIVE_COLOR;
			case "X" -> EXCLUSIVE_COLOR;
			case "IS" -> INTENT_SHARED_COLOR;
			case "S" -> SHARED_COLOR;
			case "U" -> UPDATE_COLOR;
			default -> table.getBackground();
			};
			highlighted = col != table.getBackground();
		}
		c.setBackground(col);
		if (highlighted) {
			// The highlight colors are light/saturated; dark themes use a light
			// default foreground that is unreadable on them.
			c.setForeground(HIGHLIGHT_FOREGROUND);
		}
		return c;
	}

	/**
	 * Forget the cached resources when the data of the model changes. The renderer
	 * outlives the model, so it follows the model that the table has now.
	 */
	private void observe(TableModel model) {
		if (model != observedModel) {
			if (observedModel != null) {
				observedModel.removeTableModelListener(invalidator);
			}
			model.addTableModelListener(invalidator);
			observedModel = model;
			resourcesWithWaiters = null;
		}
	}

	private Set<String> findResourcesWithWaiters(JTable table) {
		Set<String> resources = new HashSet<>();
		for (int r = 0; r < table.getRowCount(); r++) {
			if (getColumnValue(table, r, stateColumn).equalsIgnoreCase("WAIT")) {
				String resource = getResourceKey(table, r);
				if (resource != null) {
					resources.add(resource);
				}
			}
		}
		return resources;
	}

	/**
	 * Find the indices of important columns. This is done on every call and not
	 * cached: the renderer outlives the table model (a reconnect to another
	 * database installs a model with different columns), and the user can move
	 * columns, which changes their view indices.
	 */
	private void findColumnIndices(JTable table) {
		modeColumn = -1;
		stateColumn = -1;
		tableColumn = -1;
		locknameColumn = -1;
		for (int i = 0; i < table.getColumnCount(); i++) {
			String colName = table.getColumnName(i).toUpperCase();
			if (colName.contains("MODE")) {
				modeColumn = i;
			} else if (colName.equals("STATE")) {
				stateColumn = i;
			} else if (colName.contains("TABLENAME") || colName.contains("OBJECT")) {
				tableColumn = i;
			} else if (colName.contains("LOCKNAME") || colName.contains("RID") || colName.contains("PAGENUM")) {
				locknameColumn = i;
			}
		}
		// Db2 has no MODE column: its STATE column holds the lock mode (IS, IX, S, ...)
		if (modeColumn == -1) {
			modeColumn = stateColumn;
		}
	}

	/**
	 * Get a unique key for the resource being locked.
	 *
	 * @return the key, or null if the table has no column that names the resource
	 */
	private String getResourceKey(JTable table, int row) {
		if (tableColumn == -1) {
			return null;
		}
		String tableName = getColumnValue(table, row, tableColumn);
		String lockName = getColumnValue(table, row, locknameColumn);

		// Combine table and lock name for unique resource identifier
		if (!lockName.isEmpty()) {
			return String.format("%s:%s", tableName, lockName);
		}
		return tableName;
	}

	/**
	 * Get the value of a column as a string.
	 */
	private String getColumnValue(JTable table, int row, int column) {
		if (column == -1 || row >= table.getRowCount())
			return "";
		Object value = table.getValueAt(row, column);
		return value != null ? value.toString().trim() : "";
	}
}

// Made with Bob
