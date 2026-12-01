package com.ibm.de103252.lockdemo;

import com.formdev.flatlaf.FlatDarculaLaf;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;

import javax.sql.rowset.JdbcRowSet;
import javax.sql.rowset.RowSetProvider;
import javax.swing.*;
import javax.swing.UIManager.LookAndFeelInfo;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumnModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.Logger;
import java.util.prefs.Preferences;

import static java.awt.event.InputEvent.ALT_DOWN_MASK;
import static java.awt.event.InputEvent.CTRL_DOWN_MASK;
import static java.awt.event.InputEvent.SHIFT_DOWN_MASK;
import static java.awt.event.KeyEvent.*;

public class LockDemo {
	private static final Logger LOGGER;

	private static final int LOCK_UPDATE_INTERVAL_MS = 250;
	private static final String PREF_LOOK_AND_FEEL = "lookAndFeel";

	private JFrame frmDatabaseLockDemo;
	private SqlPanel leftSqlPanel;
	private SqlPanel rightSqlPanel;
	private JTable lockDisplay;
	private JdbcRowSet lockRowSet;
	private volatile boolean running = true;

	static {
		// Read the configuration as a stream: the resource is not a file when the
		// application runs from a jar, and a file path would be URL-encoded.
		try (InputStream config = LockDemo.class.getResourceAsStream("/logging.properties")) {
			if (config != null) {
				LogManager.getLogManager().readConfiguration(config);
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
		LOGGER = Logger.getLogger(LockDemo.class.getName());
	}

	/**
	 * Launch the application.
	 */
	public static void main(String[] args) throws Exception {
		Preferences prefs = Preferences.userRoot().node(LockDemo.class.getName());
		prefs.keys();

		// Swing components must be created and shown on the event dispatch thread.
		EventQueue.invokeLater(() -> {
			final LockDemo window = new LockDemo();

			// Add shutdown hook for cleanup
			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				LOGGER.info("Shutting down LockDemo...");
				window.shutdown();
			}));

			try {
				window.frmDatabaseLockDemo.setVisible(true);
			} catch (Exception e) {
				LOGGER.log(Level.SEVERE, "Problem setting window visibility", e);
			}
			try {
				window.initLockDisplay();
			} catch (SQLException e) {
				LOGGER.log(Level.SEVERE, "Failed to initialize lock display", e);
			}
		});
		prefs.flush();
	}

	private void initLockDisplay() throws SQLException {
		new Thread(this::updateLockInfo).start();
	}

	private void updateLockInfo() {
		while (running) {
			if (lockRowSet != null) {
				try {
					lockRowSet.execute();
					// Analyze locks for conflict highlighting after each update
					if (lockDisplay != null) {
						SwingUtilities.invokeLater(() -> lockDisplay.repaint());
					}
				} catch (SQLException e) {
					LOGGER.log(Level.SEVERE, "Error updating lock info", e);
				}
			}
			try {
				Thread.sleep(LOCK_UPDATE_INTERVAL_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				break;
			}
		}
	}

	/**
	 * Shutdown the application and clean up resources.
	 */
	public void shutdown() {
		running = false;

		// Close lock rowset
		if (lockRowSet != null) {
			try {
				lockRowSet.close();
			} catch (SQLException e) {
				LOGGER.log(Level.SEVERE, "Error closing lock rowset", e);
			}
		}

		// Shutdown executors and close connections
		if (leftSqlPanel != null) {
			leftSqlPanel.shutdown();
		}
		if (rightSqlPanel != null) {
			rightSqlPanel.shutdown();
		}

		LOGGER.info("LockDemo shutdown complete");
	}

	/**
	 * Create the application.
	 */
	public LockDemo() {
		initialize();
	}

	/**
	 * Initialize the contents of the frame.
	 */
	private void initialize() {
		setLookAndFeel();
		frmDatabaseLockDemo = new JFrame();
		try {
			URL image = getClass().getResource("/lock.png");
			frmDatabaseLockDemo.setIconImage(Toolkit.getDefaultToolkit().getImage(image));
		} catch (Exception e) {
			LOGGER.log(Level.SEVERE, "Error initializing GUI", e);
		}
		frmDatabaseLockDemo.setTitle("Database lock demo");
		frmDatabaseLockDemo.setBounds(100, 100, 915, 572);
		frmDatabaseLockDemo.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

		GridBagLayout gridBagLayout = new GridBagLayout();
		gridBagLayout.columnWidths = new int[] { 0, 0 };
		gridBagLayout.rowHeights = new int[] { 0, 0 };
		gridBagLayout.columnWeights = new double[] { 1.0, Double.MIN_VALUE };
		gridBagLayout.rowWeights = new double[] { 1.0, Double.MIN_VALUE };
		frmDatabaseLockDemo.getContentPane().setLayout(gridBagLayout);
		JSplitPane splitPane = new JSplitPane();
		splitPane.setContinuousLayout(true);
		splitPane.setResizeWeight(0.8);
		splitPane.setOneTouchExpandable(true);
		splitPane.setOrientation(JSplitPane.VERTICAL_SPLIT);
		GridBagConstraints gbc_splitPane = new GridBagConstraints();
		gbc_splitPane.weighty = 70.0;
		gbc_splitPane.fill = GridBagConstraints.BOTH;
		gbc_splitPane.gridx = 0;
		gbc_splitPane.gridy = 0;
		frmDatabaseLockDemo.getContentPane().add(splitPane, gbc_splitPane);
		JPanel panel = new JPanel();
		splitPane.setLeftComponent(panel);
		GridBagLayout gbl_panel = new GridBagLayout();
		gbl_panel.columnWidths = new int[] { 0, 0, 0 };
		gbl_panel.rowHeights = new int[] { 0, 0 };
		gbl_panel.columnWeights = new double[] { 1.0, 1.0, Double.MIN_VALUE };
		gbl_panel.rowWeights = new double[] { 1.0, Double.MIN_VALUE };
		panel.setLayout(gbl_panel);
		leftSqlPanel = new SqlPanel(true);
		GridBagConstraints gbc_leftSqlPanel = new GridBagConstraints();
		gbc_leftSqlPanel.weighty = 70.0;
		gbc_leftSqlPanel.fill = GridBagConstraints.BOTH;
		gbc_leftSqlPanel.insets = new Insets(0, 0, 0, 5);
		gbc_leftSqlPanel.gridx = 0;
		gbc_leftSqlPanel.gridy = 0;
		panel.add(leftSqlPanel, gbc_leftSqlPanel);
		rightSqlPanel = new SqlPanel(false);
		GridBagConstraints gbc_rightSqlPanel = new GridBagConstraints();
		gbc_rightSqlPanel.weighty = 70.0;
		gbc_rightSqlPanel.fill = GridBagConstraints.BOTH;
		gbc_rightSqlPanel.gridx = 1;
		gbc_rightSqlPanel.gridy = 0;
		panel.add(rightSqlPanel, gbc_rightSqlPanel);

		// Mirror the URL selected or entered on the left to the right (not vice versa)
		leftSqlPanel.getUrlComboBox().addActionListener(
				e -> rightSqlPanel.getUrlComboBox().setSelectedItem(leftSqlPanel.getUrlComboBox().getSelectedItem()));

		// Create menu bar (requires the SQL panels to exist)
		createMenuBar();
		JScrollPane scrollPane = new JScrollPane();
		scrollPane.addComponentListener(new ComponentAdapter() {
			@Override
			public void componentResized(ComponentEvent e) {
				resizeColumnWidth(lockDisplay);
				lockDisplay.repaint();
			}
		});

		// Prevent vertical resizing beyond content size
		scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
		scrollPane.setMinimumSize(new java.awt.Dimension(0, 100));

		// Create a panel to hold the legend and lock display
		JPanel lockPanel = new JPanel(new BorderLayout());

		if (false) {
			lockPanel.add(createLegendPanel(), BorderLayout.NORTH);
		}

		lockDisplay = new JTable();
		lockDisplay.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
		lockDisplay.setFillsViewportHeight(true);
		lockDisplay.setFocusable(false);

		// Prevent table from growing beyond its preferred size
		lockDisplay.addPropertyChangeListener("model", evt -> {
			// Update preferred size based on content
			int rowHeight = lockDisplay.getRowHeight();
			int rowCount = lockDisplay.getRowCount();
			int headerHeight = lockDisplay.getTableHeader() != null
					? lockDisplay.getTableHeader().getPreferredSize().height
					: 0;
			int preferredHeight = (rowCount * rowHeight) + headerHeight;

			// Set maximum height to prevent excessive vertical growth
			int maxHeight = Math.min(preferredHeight, 400);
			scrollPane.setPreferredSize(new java.awt.Dimension(scrollPane.getPreferredSize().width, maxHeight));
			scrollPane.revalidate();
		});

		// Set up lock highlighting
		lockDisplay.setDefaultRenderer(Object.class, new LockStateRenderer());
		lockDisplay.setToolTipText(createLockTooltip());

		scrollPane.setViewportView(lockDisplay);
		lockPanel.add(scrollPane, BorderLayout.CENTER);

		splitPane.setRightComponent(lockPanel);
		leftSqlPanel.getExecutor().addPropertyChangeListener(new PropertyChangeListener() {
			@Override
			public void propertyChange(PropertyChangeEvent evt) {
				if (evt.getPropertyName().equals("connected")) {
					connected((boolean) evt.getNewValue());
				}
			}

			private void connected(boolean connected) {
				try {
					if (connected) {
						lockRowSet = RowSetProvider.newFactory().createJdbcRowSet();
						Object selectedItem = leftSqlPanel.getUrlComboBox().getSelectedItem();
						if (selectedItem != null) {
							lockRowSet.setUrl(selectedItem.toString());
						}
						lockRowSet.setCommand(leftSqlPanel.getExecutor().getLockSQL());
						lockRowSet.execute();
						lockDisplay.setModel(new RowSetTableModel(lockRowSet));
					} else {
						lockRowSet.close();
						lockRowSet = null;
					}
				} catch (SQLException e) {
					LOGGER.log(Level.SEVERE, "Error closing lock rowset", e);
				}
			}
		});
	}

	/**
	 * Build the HTML tool tip that explains the row colors of the lock display.
	 * The colors are taken from {@link LockStateRenderer} so both stay in sync.
	 */
	private static String createLockTooltip() {
		return """
				<html>
				<b>Current locks</b><br>
				Row colors are evaluated in this order:
				<table cellspacing="2">
				%s%s%s%s%s%s%s</table>
				</html>
				""".formatted(
				tooltipRow(LockStateRenderer.WAITING_COLOR, "Waiting",
						"This lock request is blocked (state WAIT) until another transaction releases the resource."),
				tooltipRow(LockStateRenderer.CONFLICT_COLOR, "Conflict",
						"Lock held on a resource that another transaction is waiting for. This is the blocker."),
				tooltipRow(LockStateRenderer.EXCLUSIVE_COLOR, "Exclusive (X)",
						"Exclusive lock; no other transaction can read or write the resource."),
				tooltipRow(LockStateRenderer.INTENT_EXCLUSIVE_COLOR, "Intent exclusive (IX)",
						"Transaction intends to hold exclusive locks on finer-grained resources, e.g. rows."),
				tooltipRow(LockStateRenderer.SHARED_COLOR, "Shared (S)",
						"Shared lock; others can read but not modify the resource."),
				tooltipRow(LockStateRenderer.INTENT_SHARED_COLOR, "Intent shared (IS)",
						"Transaction intends to hold shared locks on finer-grained resources."),
				tooltipRow(LockStateRenderer.UPDATE_COLOR, "Update (U)",
						"Update lock; read lock that is about to be upgraded to exclusive."));
	}

	private static String tooltipRow(Color color, String name, String description) {
		return """
				<tr><td bgcolor="#%06x">&nbsp;&nbsp;&nbsp;&nbsp;</td><td><b>%s</b>: %s</td></tr>
				""".formatted(color.getRGB() & 0xFFFFFF, name, description);
	}

	private JPanel createLegendPanel() {
		// Create legend panel
		JPanel legendPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
		legendPanel.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));

		// Add legend items
		legendPanel.add(createLegendItem("Conflict", LockStateRenderer.CONFLICT_COLOR));
		legendPanel.add(createLegendItem("Exclusive", LockStateRenderer.EXCLUSIVE_COLOR));
		legendPanel.add(createLegendItem("Shared", LockStateRenderer.SHARED_COLOR));
		legendPanel.add(createLegendItem("Waiting", LockStateRenderer.WAITING_COLOR));
		return legendPanel;
	}

	private void setLookAndFeel() {
		Preferences prefs = Preferences.userRoot().node(LockDemo.class.getName());
		String savedLaf = prefs.get(PREF_LOOK_AND_FEEL, null);
		FlatLightLaf.installLafInfo();
		FlatDarkLaf.installLafInfo();
		FlatMacLightLaf.installLafInfo();
		FlatDarculaLaf.installLafInfo();
		if (savedLaf != null) {
			try {
				UIManager.setLookAndFeel(savedLaf);
				return;
			} catch (ClassNotFoundException | InstantiationException | IllegalAccessException
					| UnsupportedLookAndFeelException e) {
				LOGGER.log(Level.INFO, String.format("Cannot restore look and feel %s", savedLaf), e);
			}
		}
		FlatLightLaf.setup();
	}

	private void exitApplication() {
		frmDatabaseLockDemo.setVisible(false);
		frmDatabaseLockDemo.dispose();
		System.exit(0);
	}

	/**
	 * Create and configure the menu bar with File menu for script operations.
	 */
	private void createMenuBar() {
		JMenuBar menuBar = new JMenuBar();

		AbstractAction exitAction = new AbstractAction("Exit") {
			@Override
			public void actionPerformed(ActionEvent e) { exitApplication(); }
		};

		// File menu for left panel
        menuBar.add(createFileMenu(true, leftSqlPanel, exitAction));

		// File menu for right panel
        menuBar.add(createFileMenu(false, rightSqlPanel, exitAction));

		// View menu for theme selection
		JMenu themeMenu = new JMenu("Theme");
		themeMenu.setMnemonic(VK_T);

		ButtonGroup themeGroup = new ButtonGroup();
		String currentLaf = UIManager.getLookAndFeel().getClass().getName();
		for (LookAndFeelInfo laf : UIManager.getInstalledLookAndFeels()) {
			JRadioButtonMenuItem lafItem = createLafItem(laf);
			lafItem.setSelected(laf.getClassName().equals(currentLaf));
			themeGroup.add(lafItem);
			themeMenu.add(lafItem);
		}
		menuBar.add(themeMenu);

		frmDatabaseLockDemo.setJMenuBar(menuBar);
	}

	/**
	 * Helper method to create a File menu for a given SqlPanel, reducing code duplication.
	 *
	 * @param left       {@code true} to create the left menu (mnemonic L, Ctrl accelerators),
	 *                   {@code false} to create the right menu (mnemonic R, Ctrl+Alt accelerators)
	 * @param sqlPanel   the panel on which the New, Open, Save and Save As actions operate
	 * @param exitAction the action added as the last menu entry to exit the application
	 * @return the configured JMenu
	 */
	private JMenu createFileMenu(boolean left, SqlPanel sqlPanel, AbstractAction exitAction) {
		JMenu fileMenu = new JMenu(left ? "File (Left)" : "File (Right)");
		fileMenu.setMnemonic(left ? VK_L : VK_R);
		fileMenu.setDisplayedMnemonicIndex(6);

		int vk_mask = CTRL_DOWN_MASK | (left ? 0 : ALT_DOWN_MASK);
		JMenuItem newItem = new JMenuItem("New");
		newItem.setAccelerator(KeyStroke.getKeyStroke(VK_N, vk_mask));
		newItem.addActionListener(e -> sqlPanel.newScript());
		fileMenu.add(newItem);

		JMenuItem openItem = new JMenuItem("Open...");
		openItem.setAccelerator(KeyStroke.getKeyStroke(VK_O, vk_mask));
		openItem.addActionListener(e -> sqlPanel.openScript());
		fileMenu.add(openItem);

		JMenuItem saveItem = new JMenuItem("Save");
		saveItem.setAccelerator(KeyStroke.getKeyStroke(VK_S, vk_mask));
		saveItem.addActionListener(e -> sqlPanel.saveScript());
		fileMenu.add(saveItem);

		JMenuItem saveAsItem = new JMenuItem("Save As...");
		saveAsItem.setAccelerator(KeyStroke.getKeyStroke(VK_S, vk_mask | SHIFT_DOWN_MASK));
		saveAsItem.addActionListener(e -> sqlPanel.saveScriptAs());
		fileMenu.add(saveAsItem);

		fileMenu.add(exitAction);

		return fileMenu;
	}

	private JRadioButtonMenuItem createLafItem(LookAndFeelInfo laf) {
		JRadioButtonMenuItem lafItem = new JRadioButtonMenuItem(laf.getName());
		lafItem.setAction(new AbstractAction(laf.getName()) {
			@Override
			public void actionPerformed(ActionEvent e) {
				try {
					UIManager.setLookAndFeel(laf.getClassName());
					SwingUtilities.updateComponentTreeUI(frmDatabaseLockDemo);
					Preferences prefs = Preferences.userRoot().node(LockDemo.class.getName());
					prefs.put(PREF_LOOK_AND_FEEL, laf.getClassName());
				} catch (IllegalAccessException | InstantiationException | ClassNotFoundException
						| UnsupportedLookAndFeelException e1) {
					LOGGER.log(Level.INFO, "Error switching look and feel", e1);
				}
			}
		});
		return lafItem;
	}

	public static void resizeColumnWidth(JTable table) {
		final TableColumnModel columnModel = table.getColumnModel();
		for (int column = 0; column < table.getColumnCount(); column++) {
			int width = 15; // Min width
			for (int row = 0; row < table.getRowCount(); row++) {
				TableCellRenderer renderer = table.getCellRenderer(row, column);
				Component comp = table.prepareRenderer(renderer, row, column);
				width = Math.max(comp.getPreferredSize().width + 1, width);
				width = Math.max(table.getColumnModel().getColumn(column).getPreferredWidth(), width);
			}
			width = Math.min(width, 300);
			columnModel.getColumn(column).setPreferredWidth(width);
		}
	}

	/**
	 * Create a legend item showing a color and label.
	 */
	private JLabel createLegendItem(String text, Color color) {
		JLabel label = new JLabel(String.format("  %s  ", text));
		label.setOpaque(true);
		label.setBackground(color);
		label.setBorder(BorderFactory.createLineBorder(Color.GRAY, 1));
		return label;
	}
}
