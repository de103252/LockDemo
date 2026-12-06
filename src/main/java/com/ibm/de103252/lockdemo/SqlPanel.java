package com.ibm.de103252.lockdemo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.ActionMap;
import javax.swing.DefaultComboBoxModel;
import javax.swing.Icon;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EtchedBorder;
import javax.swing.event.CaretEvent;
import javax.swing.event.CaretListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.BadLocationException;

import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.CompletionProvider;
import org.fife.ui.autocomplete.DefaultCompletionProvider;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.folding.FoldParserManager;
import org.fife.ui.rtextarea.Gutter;
import org.fife.ui.rtextarea.GutterIconInfo;
import org.fife.ui.rtextarea.RTextScrollPane;

/**
 * SQL Panel component for executing SQL statements and managing database
 * connections. Provides a rich text editor with syntax highlighting,
 * auto-completion, and transaction management.
 * 
 * <p>
 * Features:
 * <ul>
 * <li>SQL syntax highlighting and code folding</li>
 * <li>Auto-completion for SQL keywords</li>
 * <li>Transaction isolation level management</li>
 * <li>Script loading and saving</li>
 * <li>SQL formatting (Ctrl+Shift+F)</li>
 * </ul>
 * 
 * @author IBM
 * @version 2.0
 */
@SuppressWarnings("serial")
public class SqlPanel extends JPanel {

	// Constants
	private final Logger LOGGER = Logger.getGlobal();
	private static final int AUTO_COMPLETION_DELAY_MS = 1000;
	private static final int SQL_EDITOR_ROWS = 20;
	private static final int SQL_EDITOR_COLS = 60;
	private static final String PREF_NODE_NAME = LockDemo.class.getName();
	private static final String PREF_LAST_USED_URL = "lastUsedUrl";
	private static final String PREF_URL_PREFIX = "url.";
	/** Color of the arrow that marks the statement to execute next. */
	private static final Color COLOR_NEXT_ARROW = new Color(0x3B82D4);
	/** Color of the arrow that marks the statement that is running. */
	private static final Color COLOR_RUNNING_ARROW = new Color(0xE8710A);
	/** Rows above the statement to execute next that are kept in view. */
	private static final int EXECUTE_TARGET_CONTEXT_ROWS = 3;

	// Status colors
	private static final Color COLOR_DISCONNECTED = Color.GRAY;
	private static final Color COLOR_CONNECTED = Color.GREEN;
	private static final Color COLOR_IN_TRANSACTION = Color.YELLOW;
	private static final Color COLOR_BUSY = Color.RED;
	private static final Color COLOR_STATUS_TEXT = Color.BLACK;

	// Default JDBC URLs. The H2 URL uses a named in-memory database, which both
	// panels share (DB_CLOSE_DELAY=-1 keeps it alive while no connection is open),
	// and a lock timeout similar to Derby's default of 60 seconds so that blocked
	// statements stay visible in the lock display. The PostgreSQL URL sets the
	// same lock timeout (options=-c lock_timeout=60000, URL-encoded). It names a
	// user but no password: the user has to add the password, and the JDBC driver
	// has to be supplied.
	private static final String[] DEFAULT_URLS = { "jdbc:derby:memory:derbyDB;create=true",
			"jdbc:derby:derbyDB;create=true", "jdbc:derby://localhost:1527/DBIDB",
			"jdbc:h2:mem:lockdemo;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=60000",
			"jdbc:postgresql://localhost:5432/postgres?user=postgres&options=-c%20lock_timeout%3D60000" };

	static {
		FoldParserManager.get().addFoldParserMapping(SyntaxConstants.SYNTAX_STYLE_SQL, new SqlFoldParser(true));
	}

	// Instance fields
	private final Executor executor;
	private final ScriptManager scriptManager = new ScriptManager();
	private final boolean isLeftPanel;

	// UI Components
	private RSyntaxTextArea sqlEditor;
	private JTextArea resultArea;
	private JComboBox<String> urlComboBox;
	private JComboBox<IsolationLevel> isolationLevelComboBox;
	private JLabel statusLabel;
	private AutoCompletion autoCompletion;
	/** The icon area next to the line numbers of the editor. */
	private Gutter gutter;
	/** The arrow at the statement that Execute runs next; null if there is none. */
	private GutterIconInfo executeTargetIcon;
	/** Where the highlighted statement starts; -1 if there is none. */
	private int executeTargetStart = -1;
	/** Whether the statement to execute next is to be scrolled into view when the execution ends. */
	private boolean scrollAfterExecution;
	/** The statements of the running script, positioned in the editor; empty if nothing runs. */
	private List<ScriptManager.StatementSpan> executingSpans = List.of();
	/** The arrow at the statement that is running; null if there is none. */
	private GutterIconInfo executingIcon;

	// Actions
	private Action executeAction;
	private Action nextAction;
	private Action commitAction;
	private Action updateAction;
	private Action rollbackAction;
	private Action connectAction;

	/**
	 * Abstract base class for SQL-related actions with logging support.
	 */
	private abstract class SqlAction extends AbstractAction {
		public SqlAction(String name) {
			super(name);
		}

		protected void logAction(String message, Object... args) {
			String formattedMessage = String.format(message, args);
			LOGGER.info(formattedMessage);
		}
	}

	/**
	 * Creates a new SQL Panel.
	 * 
	 * @param left true if this is the left panel (affects keyboard shortcuts)
	 */
	public SqlPanel(boolean left) {
		this.isLeftPanel = left;
		this.executor = new Executor(left);
		initializeComponents();
		setupLayout();
		setupListeners();
		initializeControls();
		updateControlStates();
	}

	/**
	 * Initialize all UI components.
	 */
	private void initializeComponents() {
		createSqlEditor();
		createResultArea();
		createUrlComboBox();
		createIsolationLevelComboBox();
		createStatusLabel();
		createActions();
	}

	/**
	 * Create and configure the SQL editor.
	 */
	private void createSqlEditor() {
		sqlEditor = new RSyntaxTextArea(SQL_EDITOR_ROWS, SQL_EDITOR_COLS) {
			private boolean initialized = true;

			@Override
			public void updateUI() {
				super.updateUI();
				// RSyntaxTextArea does not follow the look and feel; apply a matching theme
				// (deferred so that it runs after the whole component tree has been updated)
				if (initialized) {
					SwingUtilities.invokeLater(() -> applyEditorTheme(this));
				}
			}
		};
		sqlEditor.setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_SQL);
		sqlEditor.setCodeFoldingEnabled(true);
		sqlEditor.setAntiAliasingEnabled(true);
		sqlEditor.setToolTipText("Enter SQL text here");
		setupSqlFormatting();
		applyEditorTheme(sqlEditor);
	}

	/**
	 * Apply the selected color scheme and font to the given editor. The default
	 * color scheme follows the current look and feel (dark or light).
	 */
	private void applyEditorTheme(RSyntaxTextArea editor) {
		if (editor == null) {
			return;
		}
		Font font = EditorAppearance.font();
		try {
			EditorAppearance.loadTheme(font).apply(editor);
			// Theme.apply() sets the theme's base font, which is the one passed to load
			editor.setFont(font);
		} catch (IOException e) {
			LOGGER.log(Level.WARNING, String.format("Failed to apply editor color scheme %s", EditorAppearance.schemeId()),
					e);
			editor.setFont(font);
		}
	}

	/**
	 * Apply the font and color scheme selected in {@link EditorAppearance} to the
	 * SQL editor and the result area.
	 */
	public void applyEditorAppearance() {
		applyEditorTheme(sqlEditor);
		if (resultArea != null) {
			resultArea.setFont(EditorAppearance.font());
		}
	}

	/**
	 * Create and configure the result display area.
	 */
	private void createResultArea() {
		resultArea = new JTextArea();
		resultArea.setToolTipText("Displays SQL results");
		resultArea.setFont(EditorAppearance.font());
		resultArea.setEditable(false);

		// Clear via context menu and Ctrl+L (works while focus is anywhere in this panel)
		Action clearAction = new AbstractAction("Clear") {
			@Override
			public void actionPerformed(ActionEvent e) {
				resultArea.setText("");
			}
		};
		clearAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_L, KeyEvent.CTRL_DOWN_MASK));
		JPopupMenu popupMenu = new JPopupMenu();
		popupMenu.add(new JMenuItem(clearAction));
		resultArea.setComponentPopupMenu(popupMenu);

		getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
				.put(KeyStroke.getKeyStroke(KeyEvent.VK_L, KeyEvent.CTRL_DOWN_MASK), "clearResult");
		getActionMap().put("clearResult", clearAction);
	}

	/**
	 * Create and configure the URL combo box.
	 */
	private void createUrlComboBox() {
		urlComboBox = new JComboBox<>();
		urlComboBox.setEditable(true);
	}

	/**
	 * Create and configure the isolation level combo box.
	 */
	private void createIsolationLevelComboBox() {
		isolationLevelComboBox = new JComboBox<>();
		isolationLevelComboBox.setToolTipText("Select isolation level for next transaction");
		isolationLevelComboBox.setModel(new DefaultComboBoxModel<>(IsolationLevel.values()));
		isolationLevelComboBox.setSelectedIndex(IsolationLevel.ReadCommitted.ordinal());
	}

	/**
	 * Create and configure the status label.
	 */
	private void createStatusLabel() {
		statusLabel = new JLabel("Disconnected");
		statusLabel.setOpaque(true);
		// The background colors are fixed, so the text color must not follow the (possibly light-on-dark) theme
		statusLabel.setForeground(COLOR_STATUS_TEXT);
		statusLabel.setBackground(COLOR_DISCONNECTED);
		statusLabel.setToolTipText("Not connected to a database. Select a URL and click Connect.");
		statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
	}

	/**
	 * Create all action objects.
	 */
	private void createActions() {
		createConnectAction();
		createExecuteAction();
		createNextAction();
		createCommitAction();
		createUpdateAction();
		createRollbackAction();
	}

	/**
	 * Create the connect/disconnect action.
	 */
	private void createConnectAction() {
		connectAction = new SqlAction("Connect") {
			@Override
			public void actionPerformed(ActionEvent e) {
				String action = executor.isConnected() ? "Disconnect from" : "Connect to";
				String url = getSelectedUrl();
				logAction("%s %s", action, url);
				connectOrDisconnect();
			}
		};
	}

	/**
	 * Create the execute SQL action.
	 */
	private void createExecuteAction() {
		executeAction = new SqlAction("Execute") {
			@Override
			public void actionPerformed(ActionEvent e) {
				IsolationLevel selectedIsolation = getSelectedIsolationLevel();
				String sql = getSelectedSQLStatement();
				int caretAfter = -1;
				int offset = sqlEditor.getSelectionStart();
				if (!isNotBlank(sql)) {
					// Nothing is selected: run the statement at the caret and move the
					// caret to the start of the next one.
					ScriptManager.StatementSpan span = ScriptManager.statementAt(sqlEditor.getText(),
							sqlEditor.getCaretPosition());
					if (span != null) {
						sql = span.text(sqlEditor.getText());
						offset = span.start();
						caretAfter = ScriptManager.nextStatementStart(sqlEditor.getText(), span,
								isLeftPanel ? ScriptManager.Side.LEFT : ScriptManager.Side.RIGHT);
					}
				}

				if (selectedIsolation == null || sql == null) {
					return;
				}

				// Set before the caret moves: scrolling to the next statement waits for the
				// end of the execution.
				executingSpans = locateStatements(sql, offset);
				if (caretAfter >= 0) {
					sqlEditor.setCaretPosition(caretAfter);
				}
				logAction("Run SQL statement in isolation level %s:%n%s", selectedIsolation, sql);
				executor.setIsolationLevel(selectedIsolation.getIsolation());
				// The controls are updated by the executor's events. Updating them here
				// would reset the isolation level combo box to the level that the
				// executor thread has not changed yet.
				executor.execute(sql);
			}
		};
	}

	/**
	 * Create the next row action.
	 */
	private void createNextAction() {
		nextAction = new SqlAction("Next") {
			@Override
			public void actionPerformed(ActionEvent e) {
				logAction("Next");
				executor.next();
				updateControlStates();
			}
		};
	}

	/**
	 * Create the commit action.
	 */
	private void createCommitAction() {
		commitAction = new SqlAction("Commit") {
			@Override
			public void actionPerformed(ActionEvent e) {
				logAction("Commit");
				executor.commit();
			}
		};
	}

	/**
	 * Create the update row action.
	 */
	private void createUpdateAction() {
		updateAction = new SqlAction("Update") {
			@Override
			public void actionPerformed(ActionEvent e) {
				logAction("Update current row");
				updateAction.setEnabled(false);
				executor.update();
			}
		};
	}

	/**
	 * Create the rollback action.
	 */
	private void createRollbackAction() {
		rollbackAction = new SqlAction("Rollback") {
			@Override
			public void actionPerformed(ActionEvent e) {
				logAction("Rollback");
				executor.rollback();
			}
		};
	}

	/**
	 * Setup the panel layout and add all components.
	 */
	private void setupLayout() {
		setLayout(createMainLayout());

		addConnectionPanel();
		addStatusLabel();
		addIsolationPanel();
		addEditorAndResultPanel();
		addButtonPanel();
	}

	/**
	 * Create the main GridBagLayout.
	 */
	private GridBagLayout createMainLayout() {
		GridBagLayout layout = new GridBagLayout();
		layout.columnWidths = new int[] { 600, 0 };
		layout.rowHeights = new int[] { 0, 0, 0, 0, 0, 0 };
		layout.columnWeights = new double[] { 1.0, Double.MIN_VALUE };
		layout.rowWeights = new double[] { 0.0, 0.0, 0.0, 1.0, 0.0, Double.MIN_VALUE };
		return layout;
	}

	/**
	 * Add the connection panel with URL combo box and connect button.
	 */
	private void addConnectionPanel() {
		JPanel panel = new JPanel();
		panel.setBorder(new EtchedBorder(EtchedBorder.LOWERED, null, null));

		GridBagLayout layout = new GridBagLayout();
		layout.columnWidths = new int[] { 201, 86, 0 };
		layout.rowHeights = new int[] { 23, 0 };
		layout.columnWeights = new double[] { 1.0, 0.0, Double.MIN_VALUE };
		layout.rowWeights = new double[] { 0.0, Double.MIN_VALUE };
		panel.setLayout(layout);

		// Add URL combo box
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.weightx = 1.0;
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.anchor = GridBagConstraints.WEST;
		gbc.insets = new Insets(0, 0, 0, 5);
		gbc.gridx = 0;
		gbc.gridy = 0;
		panel.add(urlComboBox, gbc);

		// Add connect button
		JButton connectButton = new JButton(connectAction);
		connectButton.setToolTipText("Connect to the data source");
		gbc = new GridBagConstraints();
		gbc.anchor = GridBagConstraints.NORTHWEST;
		gbc.gridx = 1;
		gbc.gridy = 0;
		panel.add(connectButton, gbc);

		// Add panel to main layout
		gbc = new GridBagConstraints();
		gbc.fill = GridBagConstraints.BOTH;
		gbc.insets = new Insets(0, 0, 5, 0);
		gbc.gridx = 0;
		gbc.gridy = 0;
		add(panel, gbc);
	}

	/**
	 * Add the status label to the layout.
	 */
	private void addStatusLabel() {
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.insets = new Insets(0, 5, 5, 5);
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.gridx = 0;
		gbc.gridy = 1;
		add(statusLabel, gbc);
	}

	/**
	 * Add the isolation level selection panel.
	 */
	private void addIsolationPanel() {
		JPanel panel = new JPanel();

		JLabel label = new JLabel("Isolation");
		label.setDisplayedMnemonic('I');
		label.setLabelFor(isolationLevelComboBox);
		panel.add(label);
		panel.add(isolationLevelComboBox);

		GridBagConstraints gbc = new GridBagConstraints();
		gbc.insets = new Insets(0, 0, 5, 0);
		gbc.fill = GridBagConstraints.BOTH;
		gbc.gridx = 0;
		gbc.gridy = 2;
		add(panel, gbc);
	}

	/**
	 * Add the SQL editor and result panels in a resizable vertical split pane.
	 */
	private void addEditorAndResultPanel() {
		RTextScrollPane editorScrollPane = new RTextScrollPane(sqlEditor);
		editorScrollPane.setLineNumbersEnabled(true);
		editorScrollPane.setIconRowHeaderEnabled(true);
		gutter = editorScrollPane.getGutter();
		editorScrollPane.setFoldIndicatorEnabled(true);
		editorScrollPane.setMinimumSize(new Dimension(50, 50));

		JScrollPane resultScrollPane = new JScrollPane(resultArea);
		resultScrollPane.setMinimumSize(new Dimension(50, 50));

		JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, editorScrollPane, resultScrollPane);
		splitPane.setContinuousLayout(true);
		splitPane.setResizeWeight(0.5);
		splitPane.setOneTouchExpandable(true);

		GridBagConstraints gbc = new GridBagConstraints();
		gbc.weightx = 1.0;
		gbc.weighty = 1.0;
		gbc.fill = GridBagConstraints.BOTH;
		gbc.insets = new Insets(0, 0, 5, 0);
		gbc.gridx = 0;
		gbc.gridy = 3;
		add(splitPane, gbc);
	}

	/**
	 * Add the button panel with all action buttons.
	 */
	private void addButtonPanel() {
		JPanel panel = new JPanel();
		FlowLayout layout = (FlowLayout) panel.getLayout();
		layout.setVgap(3);

		// Add buttons with mnemonics
		panel.add(new JLabel(isLeftPanel ? "Alt-1 … Alt-5" : "Alt-6 … Alt-0"));
		panel.add(createButton(executeAction,
				"Execute the selected SQL, or the statement at the cursor if nothing is selected",
				isLeftPanel ? KeyEvent.VK_1 : KeyEvent.VK_6));
		panel.add(createButton(nextAction, "Move result set to next row", isLeftPanel ? KeyEvent.VK_2 : KeyEvent.VK_7));
		panel.add(createButton(commitAction, "Commit the current transaction",
				isLeftPanel ? KeyEvent.VK_3 : KeyEvent.VK_8));
		panel.add(createButton(updateAction, "Update row that the current result set is positioned on",
				isLeftPanel ? KeyEvent.VK_4 : KeyEvent.VK_9));
		panel.add(createButton(rollbackAction, "Roll the current transaction back",
				isLeftPanel ? KeyEvent.VK_5 : KeyEvent.VK_0));

		GridBagConstraints gbc = new GridBagConstraints();
		gbc.insets = new Insets(0, 0, 5, 0);
		gbc.anchor = GridBagConstraints.SOUTH;
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.gridx = 0;
		gbc.gridy = 4;
		add(panel, gbc);
	}

	/**
	 * Create a button with tooltip and mnemonic.
	 */
	private JButton createButton(Action action, String tooltip, int mnemonic) {
		JButton button = new JButton(action);
		button.setToolTipText(tooltip);
		button.setMnemonic(mnemonic);
		return button;
	}

	/**
	 * Setup all event listeners.
	 */
	private void setupListeners() {
		setupExecutorListener();
		setupCaretListener();
	}

	/**
	 * Setup the executor property change listener.
	 */
	private void setupExecutorListener() {
		executor.addPropertyChangeListener(new PropertyChangeListener() {
			@Override
			public void propertyChange(PropertyChangeEvent evt) {
				if ("result".equals(evt.getPropertyName())) {
					updateResultArea(evt.getOldValue(), evt.getNewValue());
				} else if ("statementIndex".equals(evt.getPropertyName())) {
					markExecutingStatement((int) evt.getNewValue());
				} else if ("connected".equals(evt.getPropertyName()) && (boolean) evt.getNewValue()) {
					// Connecting is asynchronous: only now is it known that it succeeded.
					setupAutoCompletion();
					saveUrlToPreferences(executor.getUrl());
				}
				updateControlStates();
			}
		});
	}

	/**
	 * Setup the caret listener for the SQL editor.
	 */
	private void setupCaretListener() {
		sqlEditor.addCaretListener(new CaretListener() {
			@Override
			public void caretUpdate(CaretEvent e) {
				refreshExecuteTarget();
			}
		});
		// Editing text after the caret changes the statement without moving the caret.
		// The highlighter must not be changed while the document notifies it.
		sqlEditor.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				SwingUtilities.invokeLater(SqlPanel.this::refreshExecuteTarget);
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				SwingUtilities.invokeLater(SqlPanel.this::refreshExecuteTarget);
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
				// attributes only
			}
		});
	}

	/**
	 * Enable Execute if there is something to run, and mark the statement that it
	 * runs if nothing is selected.
	 */
	private void refreshExecuteTarget() {
		String text = sqlEditor.getText();
		boolean selected = isNotBlank(getSelectedSQLStatement());
		ScriptManager.StatementSpan target = selected ? null
				: ScriptManager.statementAt(text, sqlEditor.getCaretPosition());
		executeAction.setEnabled(executor.isConnected() && (selected || target != null));
		markExecuteTarget(target);
	}

	/**
	 * Marks the statement that Execute runs next with an outlined arrow in the icon
	 * area next to the line numbers. The icon follows the statement when the text is
	 * edited.
	 */
	private void markExecuteTarget(ScriptManager.StatementSpan target) {
		if (executeTargetIcon != null) {
			gutter.removeTrackingIcon(executeTargetIcon);
			executeTargetIcon = null;
		}
		boolean moved = target != null && target.start() != executeTargetStart;
		executeTargetStart = target == null ? -1 : target.start();
		if (target == null) {
			return;
		}
		try {
			executeTargetIcon = gutter.addOffsetTrackingIcon(ScriptManager.codeStart(sqlEditor.getText(), target),
					new ArrowIcon(COLOR_NEXT_ARROW, false), "Executes next");
		} catch (BadLocationException e) {
			LOGGER.log(Level.FINE, "Cannot mark the statement to execute", e);
		}
		if (moved) {
			if (executingSpans.isEmpty()) {
				scrollToExecuteTarget(target);
			} else {
				// Scrolling away from the running statement would be distracting
				scrollAfterExecution = true;
			}
		}
	}

	/**
	 * Where the statements of the script that is about to run are in the editor.
	 *
	 * @param sql    the script, as the executor receives it
	 * @param offset where the script starts in the editor
	 */
	private static List<ScriptManager.StatementSpan> locateStatements(String sql, int offset) {
		// The start is where the code starts, because that is where the arrow goes
		return ScriptManager.parseStatementSpans(sql).stream().map(s -> new ScriptManager.StatementSpan(
				ScriptManager.codeStart(sql, s) + offset, s.end() + offset, s.limit() + offset)).toList();
	}

	/**
	 * Marks the statement that is running with a filled arrow in the icon area.
	 *
	 * @param index the position of the statement in the running script, or -1 if the
	 *              script has ended
	 */
	private void markExecutingStatement(int index) {
		if (executingIcon != null) {
			gutter.removeTrackingIcon(executingIcon);
			executingIcon = null;
		}
		if (index < 0) {
			executingSpans = List.of();
			if (scrollAfterExecution) {
				scrollAfterExecution = false;
				ScriptManager.StatementSpan target = isNotBlank(getSelectedSQLStatement()) ? null
						: ScriptManager.statementAt(sqlEditor.getText(), sqlEditor.getCaretPosition());
				if (target != null) {
					scrollToExecuteTarget(target);
				}
			}
			return;
		}
		if (index >= executingSpans.size()) {
			return;
		}
		ScriptManager.StatementSpan span = executingSpans.get(index);
		try {
			executingIcon = gutter.addOffsetTrackingIcon(span.start(), new ArrowIcon(COLOR_RUNNING_ARROW, true),
					"Running");
		} catch (BadLocationException e) {
			LOGGER.log(Level.FINE, "Cannot mark the statement that is running", e);
		}
	}

	/**
		* A right-pointing triangle. The colors are fixed and saturated, so that the
		* arrow can be seen on light and dark gutters alike.
		*/
	private static final class ArrowIcon implements Icon {
		private static final int SIZE = 12;
		private final Color color;
		private final boolean filled;

		ArrowIcon(Color color, boolean filled) {
			this.color = color;
			this.filled = filled;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y) {
			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(color);
				Polygon triangle = new Polygon(new int[] { x + 2, x + 2, x + SIZE - 1 },
						new int[] { y + 1, y + SIZE - 1, y + SIZE / 2 }, 3);
				if (filled) {
					g2.fillPolygon(triangle);
				} else {
					g2.setStroke(new BasicStroke(1.5f));
					g2.drawPolygon(triangle);
				}
			} finally {
				g2.dispose();
			}
		}

		@Override
		public int getIconWidth() {
			return SIZE;
		}

		@Override
		public int getIconHeight() {
			return SIZE;
		}
	}

	/**
		* Scrolls the statement into view, with a few rows above it for context. Nothing
		* happens if the statement and those rows are visible already, so that clicking
		* into a statement does not make the text jump. A statement that is taller than
		* the view is shown from its first row.
		*/
	private void scrollToExecuteTarget(ScriptManager.StatementSpan target) {
		if (!(sqlEditor.getParent() instanceof JViewport viewport) || viewport.getHeight() <= 0) {
			return;
		}
		try {
			Rectangle first = sqlEditor.modelToView2D(target.start()).getBounds();
			Rectangle last = sqlEditor.modelToView2D(Math.max(target.start(), target.end() - 1)).getBounds();
			int top = Math.max(0, first.y - EXECUTE_TARGET_CONTEXT_ROWS * first.height);
			int bottom = Math.min(last.y + last.height, top + viewport.getHeight());
			Rectangle visible = viewport.getViewRect();
			if (top < visible.y || bottom > visible.y + visible.height) {
				int maxY = Math.max(0, sqlEditor.getHeight() - viewport.getHeight());
				viewport.setViewPosition(new Point(visible.x, Math.min(top, maxY)));
			}
		} catch (BadLocationException e) {
			LOGGER.log(Level.FINE, "Cannot scroll to the statement to execute", e);
		}
	}

	/**
	 * Update the result area with new content. Text that was only appended is
	 * appended to the area; replacing all of it again for every row would get slower
	 * with every row.
	 */
	private void updateResultArea(Object oldValue, Object newValue) {
		if (newValue != null) {
			String text = newValue.toString();
			if (oldValue != null && text.startsWith(oldValue.toString())
					&& resultArea.getDocument().getLength() == oldValue.toString().length()) {
				resultArea.append(text.substring(oldValue.toString().length()));
			} else {
				resultArea.setText(text);
			}
			resultArea.setCaretPosition(text.length());
		}
	}

	/**
	 * Connect or disconnect based on current state.
	 */
	private void connectOrDisconnect() {
		if (executor.isConnected()) {
			executor.disconnect();
		} else {
			String url = getSelectedUrl();
			if (url != null) {
				executor.connect(url);
			}
		}
	}

	/**
	 * Save the URL to preferences.
	 */
	private void saveUrlToPreferences(String url) {
		try {
			updatePreferences(url);
		} catch (BackingStoreException e) {
			LOGGER.log(Level.WARNING, "Failed to save URL to preferences", e);
		}
	}

	/**
	 * Update preferences with the selected URL.
	 */
	private void updatePreferences(String selectedUrl) throws BackingStoreException {
		Preferences prefs = Preferences.userRoot().node(PREF_NODE_NAME);

		// Store the most recently used URL
		prefs.put(PREF_LAST_USED_URL, selectedUrl);

		// Check if this URL already exists in the list
		if (!urlExistsInPreferences(prefs, selectedUrl)) {
			addUrlToPreferences(prefs, selectedUrl);
		}

		prefs.flush();
	}

	/**
	 * Check if a URL exists in preferences.
	 */
	private boolean urlExistsInPreferences(Preferences prefs, String url) throws BackingStoreException {
		for (String key : prefs.keys()) {
			if (key.startsWith(PREF_URL_PREFIX)) {
				String storedUrl = prefs.get(key, "");
				if (storedUrl.equals(url)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Add a new URL to preferences.
	 */
	private void addUrlToPreferences(Preferences prefs, String url) throws BackingStoreException {
		int maxIndex = findMaxUrlIndex(prefs);
		prefs.put(PREF_URL_PREFIX + (maxIndex + 1), url);
	}

	/**
	 * Find the maximum URL index in preferences.
	 */
	private int findMaxUrlIndex(Preferences prefs) throws BackingStoreException {
		int maxIndex = 0;
		for (String key : prefs.keys()) {
			if (key.startsWith(PREF_URL_PREFIX)) {
				try {
					int index = Integer.parseInt(key.substring(PREF_URL_PREFIX.length()));
					maxIndex = Math.max(maxIndex, index);
				} catch (NumberFormatException e) {
					LOGGER.log(Level.FINE, String.format("Ignoring malformed preference key: %s", key), e);
				}
			}
		}
		return maxIndex;
	}

	/**
	 * Create completion provider with SQL keywords.
	 */
	private CompletionProvider createCompletionProvider() {
		DefaultCompletionProvider provider = new DefaultCompletionProvider();

		String[] keywords = executor.getSQLKeywords();
		for (String keyword : keywords) {
			provider.addCompletion(new BasicCompletion(provider, keyword.toLowerCase()));
		}

		return provider;
	}

	/**
	 * Create and configure a file chooser for SQL scripts.
	 * 
	 * @return Configured JFileChooser
	 */
	private JFileChooser createFileChooser() {
		JFileChooser fileChooser = new JFileChooser();
		fileChooser.setCurrentDirectory(ScriptManager.getLastDirectory());

		FileNameExtensionFilter filter = new FileNameExtensionFilter("SQL Scripts (*.sql, *.ddl, *.dml)",
				ScriptManager.getSqlFileExtensions());
		fileChooser.setFileFilter(filter);
		fileChooser.setAcceptAllFileFilterUsed(true);

		return fileChooser;
	}

	/**
	 * Format SQL text with basic indentation.
	 */
	private void formatSQL() {
		String text = sqlEditor.getText();
		if (!isNotBlank(text)) {
			return;
		}

		sqlEditor.setText(SqlFormatter.format(text));
		sqlEditor.setCaretPosition(0);
	}

	/**
	 * Get the selected SQL statement from the editor.
	 */
	private String getSelectedSQLStatement() {
		return sqlEditor.getSelectedText();
	}

	/**
	 * Whether Execute has something to run: selected text, or else a statement at or
	 * after the caret.
	 */
	private boolean hasSqlToExecute() {
		return isNotBlank(getSelectedSQLStatement())
				|| ScriptManager.statementAt(sqlEditor.getText(), sqlEditor.getCaretPosition()) != null;
	}

	/**
	 * Get the selected URL from the combo box.
	 */
	private String getSelectedUrl() {
		Object selected = urlComboBox.getSelectedItem();
		return selected != null ? selected.toString() : null;
	}

	/**
	 * Get the selected isolation level.
	 */
	private IsolationLevel getSelectedIsolationLevel() {
		return (IsolationLevel) isolationLevelComboBox.getSelectedItem();
	}

	/**
	 * Initialize controls with saved preferences.
	 */
	private void initializeControls() {
		loadUrlsFromPreferences();
	}

	/**
	 * Load URLs from preferences into the combo box.
	 */
	private void loadUrlsFromPreferences() {
		Preferences prefs = Preferences.userRoot().node(PREF_NODE_NAME);
		DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
		String lastUsedUrl = null;

		// The default URLs are always offered
		for (String url : DEFAULT_URLS) {
			model.addElement(url);
		}

		try {
			lastUsedUrl = prefs.get(PREF_LAST_USED_URL, null);

			// Add the saved URLs that are not default URLs
			for (String key : prefs.keys()) {
				if (key.startsWith(PREF_URL_PREFIX)) {
					String url = prefs.get(key, "");
					if (model.getIndexOf(url) < 0) {
						model.addElement(url);
					}
				}
			}
		} catch (BackingStoreException e) {
			LOGGER.log(Level.WARNING, "Failed to load URLs from preferences", e);
		}

		urlComboBox.setModel(model);

		// Select the last used URL if it exists
		selectLastUsedUrl(model, lastUsedUrl);
	}

	/**
	 * Select the last used URL in the combo box.
	 */
	private void selectLastUsedUrl(DefaultComboBoxModel<String> model, String lastUsedUrl) {
		if (lastUsedUrl != null) {
			for (int i = 0; i < model.getSize(); i++) {
				if (lastUsedUrl.equals(model.getElementAt(i))) {
					urlComboBox.setSelectedIndex(i);
					break;
				}
			}
		}
	}

	/**
	 * Create a new empty script.
	 */
	public void newScript() {
		if (!checkUnsavedChanges("creating a new file")) {
			return;
		}

		sqlEditor.setText("");
		scriptManager.clearCurrentFile();
	}

	/**
	 * Open a SQL script file and load it into the editor.
	 */
	public void openScript() {
		if (!checkUnsavedChanges("opening a new file")) {
			return;
		}

		File file = chooseScriptFile();
		if (file != null) {
			loadScriptFile(file);
		}
	}

	/**
	 * Let the user choose a SQL script file in a file dialog.
	 *
	 * @return the chosen file, or {@code null} if the user cancelled
	 */
	File chooseScriptFile() {
		JFileChooser fileChooser = createFileChooser();
		fileChooser.setDialogTitle("Open SQL Script");

		return fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION ? fileChooser.getSelectedFile() : null;
	}

	/**
	 * Let the user choose one of the example scripts packaged in the jar in a regular
	 * file dialog and load it into the editor. The dialog shows copies of the scripts
	 * in a temporary directory.
	 */
	public void openResourceScript() {
		if (!checkUnsavedChanges("opening a new file")) {
			return;
		}

		File file = chooseExampleFile();
		if (file != null) {
			loadExampleFile(file);
		}
	}

	/**
	 * Let the user choose one of the example scripts in a file dialog that shows copies
	 * of the packaged scripts in a temporary directory.
	 *
	 * @return the chosen file, or {@code null} if the user cancelled or the scripts
	 *         could not be prepared
	 */
	File chooseExampleFile() {
		Path examples;
		try {
			examples = ScriptManager.extractResources();
		} catch (IOException e) {
			showErrorDialog(String.format("Error preparing the example scripts: %s", e.getMessage()));
			LOGGER.log(Level.SEVERE, "Failed to extract the packaged scripts", e);
			return null;
		}

		JFileChooser fileChooser = createFileChooser();
		fileChooser.setCurrentDirectory(examples.toFile());
		fileChooser.setDialogTitle("Open Example Script");

		return fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION ? fileChooser.getSelectedFile() : null;
	}

	/**
	 * Load a file chosen with {@link #chooseExampleFile()} into the editor.
	 */
	void loadExampleFile(File file) {
		try {
			setEditorText(scriptManager.loadCopy(file));
		} catch (IOException e) {
			showErrorDialog(String.format("Error loading script: %s", e.getMessage()));
			LOGGER.log(Level.SEVERE, String.format("Failed to load example script: %s", file), e);
		}
	}

	/**
	 * Load a script file into the editor.
	 */
	void loadScriptFile(File file) {
		try {
			setEditorText(scriptManager.loadScript(file));
		} catch (IOException e) {
			showErrorDialog(String.format("Error loading script: %s", e.getMessage()));
			LOGGER.log(Level.SEVERE, String.format("Failed to load script file: %s", file), e);
		}
	}

	/**
	 * Replace the script and put the caret on the first statement that this panel
	 * executes, which is not necessarily the first statement of the script.
	 */
	private void setEditorText(String content) {
		sqlEditor.setText(content);
		sqlEditor.setCaretPosition(ScriptManager.firstStatementStart(content,
				isLeftPanel ? ScriptManager.Side.LEFT : ScriptManager.Side.RIGHT));
	}

	/**
	 * Save the current SQL script to a file.
	 */
	public void saveScript() {
		if (scriptManager.getCurrentFile() == null) {
			saveScriptAs();
		} else {
			saveCurrentScript();
		}
	}

	/**
	 * Save the current script to its file.
	 */
	private void saveCurrentScript() {
		try {
			scriptManager.save(sqlEditor.getText());
			showInfoDialog(String.format("Script saved successfully: %s", scriptManager.getCurrentFileName()));
		} catch (IOException e) {
			showErrorDialog(String.format("Error saving script: %s", e.getMessage()));
			LOGGER.log(Level.SEVERE, "Failed to save script", e);
		}
	}

	/**
	 * Save the current SQL script to a new file.
	 */
	public void saveScriptAs() {
		JFileChooser fileChooser = createFileChooser();
		fileChooser.setDialogTitle("Save SQL Script As");

		// Suggest a default name if current file exists
		if (scriptManager.getCurrentFile() != null) {
			fileChooser.setSelectedFile(scriptManager.getCurrentFile());
		}

		if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
			saveScriptToFile(fileChooser.getSelectedFile());
		}
	}

	/**
	 * Save the script to a specific file.
	 */
	private void saveScriptToFile(File file) {
		// Add .sql extension if not present
		if (!ScriptManager.isSqlFile(file)) {
			file = new File(file.getAbsolutePath() + ".sql");
		}

		// Check if file exists
		if (file.exists() && !confirmOverwrite()) {
			return;
		}

		try {
			scriptManager.saveScript(file, sqlEditor.getText());
			showInfoDialog(String.format("Script saved successfully: %s", file.getName()));
		} catch (IOException e) {
			showErrorDialog(String.format("Error saving script: %s", e.getMessage()));
			LOGGER.log(Level.SEVERE, String.format("Failed to save script to file: %s", file), e);
		}
	}

	/**
	 * Check for unsaved changes and prompt user.
	 * 
	 * @param action The action being performed (e.g., "opening a new file")
	 * @return true if it's safe to proceed, false if user cancelled
	 */
	boolean checkUnsavedChanges(String action) {
		if (!scriptManager.isModified(sqlEditor.getText())) {
			return true;
		}

		int result = JOptionPane.showConfirmDialog(this,
				String.format("Current script has unsaved changes. Do you want to save before %s?", action),
				"Unsaved Changes",
				JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);

		if (result == JOptionPane.YES_OPTION) {
			saveScript();
			// The user may have cancelled the file chooser or declined to overwrite, or
			// saving may have failed: proceed only if the changes are really saved.
			return !scriptManager.isModified(sqlEditor.getText());
		}

		return result != JOptionPane.CANCEL_OPTION;
	}

	/**
	 * Confirm file overwrite.
	 */
	private boolean confirmOverwrite() {
		int result = JOptionPane.showConfirmDialog(this, "File already exists. Do you want to overwrite it?",
				"Confirm Overwrite", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
		return result == JOptionPane.YES_OPTION;
	}

	/**
	 * Show an error dialog.
	 */
	private void showErrorDialog(String message) {
		JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
	}

	/**
	 * Show an info dialog.
	 */
	private void showInfoDialog(String message) {
		JOptionPane.showMessageDialog(this, message, "Success", JOptionPane.INFORMATION_MESSAGE);
	}

	/**
	 * Setup auto-completion for SQL keywords.
	 */
	private void setupAutoCompletion() {
		if (autoCompletion != null) {
			return; // already installed by an earlier connect
		}
		CompletionProvider provider = createCompletionProvider();
		autoCompletion = new AutoCompletion(provider);
		autoCompletion.install(sqlEditor);
		autoCompletion.setAutoActivationEnabled(true);
		autoCompletion.setAutoActivationDelay(AUTO_COMPLETION_DELAY_MS);
	}

	/**
	 * Setup SQL formatting keyboard shortcut (Ctrl+Shift+F).
	 */
	private void setupSqlFormatting() {
		InputMap inputMap = sqlEditor.getInputMap();
		ActionMap actionMap = sqlEditor.getActionMap();

		KeyStroke formatKey = KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK);

		inputMap.put(formatKey, "formatSQL");
		actionMap.put("formatSQL", new AbstractAction() {
			@Override
			public void actionPerformed(ActionEvent e) {
				formatSQL();
			}
		});
	}

	/**
	 * Shutdown the panel and clean up resources.
	 */
	public void shutdown() {
		if (executor != null) {
			executor.shutdown();
		}
	}

	/**
	 * Update UI control states based on connection and transaction status.
	 */
	private void updateControlStates() {
		ConnectionState state = determineConnectionState();
		applyConnectionState(state);
	}

	/**
	 * Determine the current connection state.
	 */
	private ConnectionState determineConnectionState() {
		if (executor.isBusy()) {
			return ConnectionState.BUSY;
		} else if (executor.isInTransaction()) {
			return ConnectionState.IN_TRANSACTION;
		} else if (executor.isConnected()) {
			return ConnectionState.CONNECTED;
		} else {
			return ConnectionState.DISCONNECTED;
		}
	}

	/**
	 * Apply the connection state to UI controls.
	 */
	private void applyConnectionState(ConnectionState state) {
		switch (state) {
		case BUSY:
			applyBusyState();
			break;
		case IN_TRANSACTION:
			applyInTransactionState();
			break;
		case CONNECTED:
			applyConnectedState();
			break;
		case DISCONNECTED:
			applyDisconnectedState();
			break;
		}
	}

	/**
	 * Apply busy state to controls.
	 */
	private void applyBusyState() {
		urlComboBox.setEnabled(false);
		statusLabel.setBackground(COLOR_BUSY);
		statusLabel.setText(String.format("Busy: %s", executor.getCurrentXid()));
		statusLabel.setToolTipText("""
				A statement is currently executing in transaction %s. \
				Actions are disabled until it completes (it may be waiting for a lock).\
				""".formatted(executor.getCurrentXid()));
		setAllActionsEnabled(false);
		isolationLevelComboBox.setEnabled(false);
	}

	/**
	 * Apply in-transaction state to controls.
	 */
	private void applyInTransactionState() {
		urlComboBox.setEnabled(false);
		statusLabel.setBackground(COLOR_IN_TRANSACTION);
		statusLabel.setText(String.format("In Tx: %s", executor.getCurrentXid()));
		statusLabel.setToolTipText("""
				Transaction %s is open and may hold locks. \
				Commit or roll back to release them.\
				""".formatted(executor.getCurrentXid()));

		nextAction.setEnabled(executor.isResultSetOpen());
		updateAction.setEnabled(executor.isResultSetPositioned());
		executeAction.setEnabled(hasSqlToExecute());
		commitAction.setEnabled(true);
		rollbackAction.setEnabled(true);
		connectAction.setEnabled(true);
		isolationLevelComboBox.setEnabled(false);
	}

	/**
	 * Apply connected state to controls.
	 */
	private void applyConnectedState() {
		urlComboBox.setEnabled(false);
		statusLabel.setBackground(COLOR_CONNECTED);
		statusLabel.setText("Connected");
		statusLabel.setToolTipText("Connected to the database; no transaction is active.");

		commitAction.setEnabled(false);
		rollbackAction.setEnabled(false);
		nextAction.setEnabled(false);
		updateAction.setEnabled(false);
		executeAction.setEnabled(hasSqlToExecute());

		IsolationLevel level = executor.getIsolationLevel();
		if (level != null) {
			isolationLevelComboBox.setSelectedItem(level);
		}
		isolationLevelComboBox.setEnabled(true);

		connectAction.putValue(Action.NAME, "Disconnect");
		connectAction.setEnabled(true);
	}

	/**
	 * Apply disconnected state to controls.
	 */
	private void applyDisconnectedState() {
		urlComboBox.setEnabled(true);
		statusLabel.setBackground(COLOR_DISCONNECTED);
		statusLabel.setText("Disconnected");
		statusLabel.setToolTipText("Not connected to a database. Select a URL and click Connect.");

		commitAction.setEnabled(false);
		rollbackAction.setEnabled(false);
		nextAction.setEnabled(false);
		executeAction.setEnabled(false);
		updateAction.setEnabled(false);
		isolationLevelComboBox.setEnabled(false);

		connectAction.putValue(Action.NAME, "Connect");
		connectAction.setEnabled(isNotBlank(getSelectedUrl()));
	}

	/**
	 * Enable or disable all actions.
	 */
	private void setAllActionsEnabled(boolean enabled) {
		nextAction.setEnabled(enabled);
		executeAction.setEnabled(enabled);
		commitAction.setEnabled(enabled);
		rollbackAction.setEnabled(enabled);
		updateAction.setEnabled(enabled);
		connectAction.setEnabled(enabled);
	}

	/**
	 * Check if a string is not blank.
	 */
	private static boolean isNotBlank(String s) {
		return s != null && !s.trim().isEmpty();
	}

	// Public getters for external access

	public Executor getExecutor() {
		return executor;
	}

	public ScriptManager getScriptManager() {
		return scriptManager;
	}

	public RSyntaxTextArea getSqlTextArea() {
		return sqlEditor;
	}

	public JComboBox<String> getUrlComboBox() {
		return urlComboBox;
	}

	public JComboBox<IsolationLevel> getIsolationLevel() {
		return isolationLevelComboBox;
	}

	public JLabel getBusy() {
		return statusLabel;
	}

	/**
	 * Enum representing connection states.
	 */
	private enum ConnectionState {
		DISCONNECTED, CONNECTED, IN_TRANSACTION, BUSY
	}
}

// Made with Bob
