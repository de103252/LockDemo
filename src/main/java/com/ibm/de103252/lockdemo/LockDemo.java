package com.ibm.de103252.lockdemo;

import com.formdev.flatlaf.FlatDarculaLaf;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;

import javax.swing.*;
import javax.swing.UIManager.LookAndFeelInfo;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumnModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.Logger;
import java.util.prefs.Preferences;

import static java.awt.event.InputEvent.ALT_DOWN_MASK;
import static java.awt.event.InputEvent.CTRL_DOWN_MASK;
import static java.awt.event.InputEvent.SHIFT_DOWN_MASK;
import static java.awt.event.KeyEvent.*;

public class LockDemo {
	private static final String LOCKDEMO_VERSION = "3.4";

	private static final Logger LOGGER;

	private static final String PREF_LOOK_AND_FEEL = "lookAndFeel";

	private JFrame frmDatabaseLockDemo;
	private SqlPanel leftSqlPanel;
	private SqlPanel rightSqlPanel;
	private JTable lockDisplay;
	/** Reads the locks while the left panel is connected; volatile for {@link #shutdown()}. */
	private volatile LockMonitor lockMonitor;
	/** The model of {@link #lockDisplay} while the monitor runs; event dispatch thread only. */
	private SnapshotTableModel lockModel;
	private Path helpFilePath;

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
		});
	}

	/**
	 * Start reading the locks of the database that the left panel is connected to.
	 * Must be called on the event dispatch thread.
	 */
	private void startLockMonitor() {
		stopLockMonitor();
		Executor executor = leftSqlPanel.getExecutor();
		String sql = executor.getLockSQL();
		if (sql == null) {
			LOGGER.info("The locks of this database cannot be shown: it is not supported");
			return;
		}
		lockMonitor = new LockMonitor(executor.getUrl(), sql, this::showLocks);
		lockMonitor.start();
	}

	/**
	 * Stop reading the locks and clear the lock display. Must be called on the
	 * event dispatch thread.
	 */
	private void stopLockMonitor() {
		LockMonitor monitor = lockMonitor;
		if (monitor != null) {
			monitor.close();
			lockMonitor = null;
			lockModel = null;
			lockDisplay.setModel(new DefaultTableModel());
		}
	}

	private void showLocks(LockMonitor.Snapshot snapshot) {
		if (lockModel == null) {
			lockModel = new SnapshotTableModel(snapshot);
			lockDisplay.setModel(lockModel);
		} else {
			lockModel.update(snapshot);
		}
	}

	/**
	 * Shutdown the application and clean up resources.
	 */
	public void shutdown() {
		LockMonitor monitor = lockMonitor;
		if (monitor != null) {
			monitor.close();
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
		// The executor notifies on the event dispatch thread
		leftSqlPanel.getExecutor().addPropertyChangeListener(evt -> {
			if (evt.getPropertyName().equals("connected")) {
				if ((boolean) evt.getNewValue()) {
					startLockMonitor();
				} else {
					stopLockMonitor();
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

		// File menu acting on both panels
		menuBar.add(createCommonFileMenu());

		// File menu for left panel
		menuBar.add(createFileMenu(true, leftSqlPanel));

		// File menu for right panel
		menuBar.add(createFileMenu(false, rightSqlPanel));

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

		menuBar.add(createEditorMenu());

		menuBar.add(createHelpMenu());

		frmDatabaseLockDemo.setJMenuBar(menuBar);
	}

	/**
	 * Create the Editor menu to choose the font family, the font size and the
	 * syntax color scheme of both SQL panels. The choices are persisted.
	 *
	 * @return the configured JMenu
	 */
	private JMenu createEditorMenu() {
		JMenu editorMenu = new JMenu("Editor");
		editorMenu.setMnemonic(VK_E);

		JMenu fontMenu = new JMenu("Font");
		ButtonGroup fontGroup = new ButtonGroup();
		String currentFont = EditorAppearance.fontFamily();
		for (String family : EditorAppearance.fontFamilies()) {
			JRadioButtonMenuItem item = new JRadioButtonMenuItem(
					Font.MONOSPACED.equals(family) ? "System default (monospaced)" : family);
			item.setSelected(family.equals(currentFont));
			item.addActionListener(e -> {
				EditorAppearance.setFontFamily(family);
				applyEditorAppearance();
			});
			fontGroup.add(item);
			fontMenu.add(item);
		}
		editorMenu.add(fontMenu);

		JMenuItem larger = new JMenuItem("Increase Font Size");
		larger.setAccelerator(KeyStroke.getKeyStroke(VK_PLUS, CTRL_DOWN_MASK));
		larger.addActionListener(e -> changeFontSize(1));
		editorMenu.add(larger);

		JMenuItem smaller = new JMenuItem("Decrease Font Size");
		smaller.setAccelerator(KeyStroke.getKeyStroke(VK_MINUS, CTRL_DOWN_MASK));
		smaller.addActionListener(e -> changeFontSize(-1));
		editorMenu.add(smaller);

		JMenuItem reset = new JMenuItem("Reset Font Size");
		reset.setAccelerator(KeyStroke.getKeyStroke(VK_0, CTRL_DOWN_MASK));
		reset.addActionListener(e -> {
			EditorAppearance.setFontSize(EditorAppearance.DEFAULT_FONT_SIZE);
			applyEditorAppearance();
		});
		editorMenu.add(reset);

		editorMenu.addSeparator();

		JMenu schemeMenu = new JMenu("Color Scheme");
		ButtonGroup schemeGroup = new ButtonGroup();
		String currentScheme = EditorAppearance.schemeId();
		schemeMenu.add(createSchemeItem(schemeGroup, EditorAppearance.SCHEME_AUTO, "Automatic (follow theme)",
				currentScheme));
		schemeMenu.addSeparator();
		for (EditorAppearance.Scheme scheme : EditorAppearance.schemes()) {
			schemeMenu.add(createSchemeItem(schemeGroup, scheme.id(), scheme.label(), currentScheme));
		}
		editorMenu.add(schemeMenu);

		return editorMenu;
	}

	/**
		* Create the Help menu with User Guide and About items.
		*
		* @return the configured JMenu
		*/
	JMenu createHelpMenu() {
		JMenu helpMenu = new JMenu("Help");
		helpMenu.setMnemonic(VK_H);

		JMenuItem helpItem = new JMenuItem("User Guide");
		helpItem.setMnemonic(VK_U);
		helpItem.setAccelerator(KeyStroke.getKeyStroke(VK_F1, 0));
		helpItem.addActionListener(e -> openHelp());
		helpMenu.add(helpItem);

		helpMenu.addSeparator();

		JMenuItem aboutItem = new JMenuItem("About...");
		aboutItem.setMnemonic(VK_A);
		aboutItem.addActionListener(e -> showAboutDialog());
		helpMenu.add(aboutItem);

		return helpMenu;
	}

	/**
		* Open the HTML user guide in the default web browser.
		*/
	void openHelp() {
		try {
			if (helpFilePath == null || !Files.exists(helpFilePath)) {
				try (InputStream in = getClass().getResourceAsStream("/help/USER_GUIDE.html")) {
					if (in == null) {
						JOptionPane.showMessageDialog(frmDatabaseLockDemo,
								"The User Guide is not available (/help/USER_GUIDE.html).",
								"Help", JOptionPane.WARNING_MESSAGE);
						return;
					}
					Path temp = Files.createTempFile("lockdemo-user-guide-", ".html");
					temp.toFile().deleteOnExit();
					Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
					helpFilePath = temp;
				}
			}
			if (Desktop.isDesktopSupported()) {
				Desktop desktop = Desktop.getDesktop();
				if (desktop.isSupported(Desktop.Action.BROWSE)) {
					desktop.browse(helpFilePath.toUri());
					return;
				} else if (desktop.isSupported(Desktop.Action.OPEN)) {
					desktop.open(helpFilePath.toFile());
					return;
				}
			}
			JOptionPane.showMessageDialog(frmDatabaseLockDemo,
					"Opening a browser is not supported on this platform.\nThe file is located at:\n" + helpFilePath.toAbsolutePath(),
					"Help", JOptionPane.INFORMATION_MESSAGE);
		} catch (Exception e) {
			LOGGER.log(Level.WARNING, "Failed to open user guide in browser", e);
			JOptionPane.showMessageDialog(frmDatabaseLockDemo,
					"Could not open user guide: " + e.getMessage(),
					"Help Error", JOptionPane.ERROR_MESSAGE);
		}
	}

	/**
	 * Create the About dialog with application details, lock icon, and IBM logo on top right.
	 *
	 * @return the configured modal JDialog
	 */
	JDialog createAboutDialog() {
		JDialog dialog = new JDialog(frmDatabaseLockDemo, "About Database Lock Demo", true);
		dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);

		JPanel mainPanel = new JPanel(new BorderLayout(16, 0));
		mainPanel.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

		Icon lockIcon = createAboutIcon();
		if (lockIcon != null) {
			JLabel iconLabel = new JLabel(lockIcon);
			iconLabel.setOpaque(true);
			iconLabel.setBackground(Color.white);
			iconLabel.setVerticalAlignment(SwingConstants.TOP);
			mainPanel.add(iconLabel, BorderLayout.WEST);
		}

		JPanel rightPanel = new JPanel(new BorderLayout(0, 12));
		rightPanel.setOpaque(false);

		JPanel headerPanel = new JPanel(new BorderLayout(16, 0));
		headerPanel.setOpaque(false);

		JLabel titleLabel = new JLabel("<html><h2 style='margin:0 0 2px 0;'>Database Lock Demo</h2>"
				+ "<p style='margin:0 0 4px 0;'><b>Version " + getVersion() + "</b></p></html>");
		titleLabel.setVerticalAlignment(SwingConstants.TOP);
		headerPanel.add(titleLabel, BorderLayout.CENTER);

		Icon ibmLogo = createIbmLogoIcon();
		if (ibmLogo != null) {
			JLabel logoLabel = new JLabel(ibmLogo);
			logoLabel.setVerticalAlignment(SwingConstants.TOP);
			headerPanel.add(logoLabel, BorderLayout.EAST);
		}
		rightPanel.add(headerPanel, BorderLayout.NORTH);

		JLabel descLabel = new JLabel("<html>"
				+ "<p style='margin:0 0 6px 0;'>A graphical tool for demonstrating and exploring database locking<br>"
				+ "and transaction isolation with <b>Apache Derby</b>, <b>H2</b>, <b>PostgreSQL</b>, and <b>Db2 for z/OS</b>.</p>"
				+ "<p style='margin:0;'>Execute concurrent SQL statements across dual connection panels<br>"
				+ "and monitor active lock states in real time.</p>"
				+ "</html>");
		rightPanel.add(descLabel, BorderLayout.CENTER);

		JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		buttonPanel.setOpaque(false);
		JButton okButton = new JButton("OK");
		okButton.addActionListener(e -> dialog.dispose());
		buttonPanel.add(okButton);
		rightPanel.add(buttonPanel, BorderLayout.SOUTH);

		mainPanel.add(rightPanel, BorderLayout.CENTER);

		dialog.setContentPane(mainPanel);
		dialog.getRootPane().setDefaultButton(okButton);
		dialog.getRootPane().registerKeyboardAction(
				e -> dialog.dispose(),
				KeyStroke.getKeyStroke(VK_ESCAPE, 0),
				JComponent.WHEN_IN_FOCUSED_WINDOW);
		dialog.setResizable(false);
		dialog.pack();
		dialog.setLocationRelativeTo(frmDatabaseLockDemo);
		return dialog;
	}

	/**
	 * Display the About dialog with application details, lock icon, and IBM logo.
	 */
	void showAboutDialog() {
		createAboutDialog().setVisible(true);
	}

	static Icon createAboutIcon() {
		URL imageUrl = LockDemo.class.getResource("/lock.png");
		if (imageUrl != null) {
			ImageIcon rawIcon = new ImageIcon(imageUrl);
			Image scaledImage = rawIcon.getImage().getScaledInstance(64, 64, Image.SCALE_SMOOTH);
			return new ImageIcon(scaledImage);
		}
		return null;
	}

	static Icon createIbmLogoIcon() {
		URL logoUrl = LockDemo.class.getResource("/ibm-logo.png");
		if (logoUrl != null) {
			ImageIcon rawIcon = new ImageIcon(logoUrl);
			int width = 80;
			int height = (int) Math.round((double) rawIcon.getIconHeight() * width / rawIcon.getIconWidth());
			Image scaledImage = rawIcon.getImage().getScaledInstance(width, height, Image.SCALE_SMOOTH);
			return new ImageIcon(scaledImage);
		}
		return null;
	}

	static String getVersion() {
		String version = LockDemo.class.getPackage() != null ? LockDemo.class.getPackage().getImplementationVersion() : null;
		return version != null ? version : LOCKDEMO_VERSION;
	}

	static String getAboutMessage() {
		return "<html>"
				+ "<h2 style='margin:0 0 4px 0;'>Database Lock Demo</h2>"
				+ "<p style='margin:0 0 8px 0;'><b>Version " + getVersion() + "</b></p>"
				+ "<p style='margin:0 0 6px 0;'>A graphical tool for demonstrating and exploring database locking<br>"
				+ "and transaction isolation with <b>Apache Derby</b>, <b>H2</b>, <b>PostgreSQL</b>, and <b>Db2 for z/OS</b>.</p>"
				+ "<p style='margin:0;'>Execute concurrent SQL statements across dual connection panels<br>"
				+ "and monitor active lock states in real time.</p>"
				+ "</html>";
	}

	JFrame getFrame() {
		return frmDatabaseLockDemo;
	}

	private JRadioButtonMenuItem createSchemeItem(ButtonGroup group, String id, String label, String currentId) {
		JRadioButtonMenuItem item = new JRadioButtonMenuItem(label);
		item.setSelected(id.equals(currentId));
		item.addActionListener(e -> {
			EditorAppearance.setSchemeId(id);
			applyEditorAppearance();
		});
		group.add(item);
		return item;
	}

	private void changeFontSize(int delta) {
		EditorAppearance.setFontSize(EditorAppearance.fontSize() + delta);
		applyEditorAppearance();
	}

	private void applyEditorAppearance() {
		leftSqlPanel.applyEditorAppearance();
		rightSqlPanel.applyEditorAppearance();
	}

	/**
	 * Create the File menu whose New, Open and Open Example items act on both panels,
	 * the left panel first, and which contains Exit.
	 *
	 * @return the configured JMenu
	 */
	private JMenu createCommonFileMenu() {
		JMenu fileMenu = new JMenu("File");
		fileMenu.setMnemonic(VK_F);

		JMenuItem newItem = new JMenuItem("New");
		newItem.addActionListener(e -> {
			leftSqlPanel.newScript();
			rightSqlPanel.newScript();
		});
		fileMenu.add(newItem);

		JMenuItem openItem = new JMenuItem("Open...");
		openItem.addActionListener(e -> {
			if (!confirmDiscardChangesInBothPanels()) {
				return;
			}
			File file = leftSqlPanel.chooseScriptFile();
			if (file != null) {
				leftSqlPanel.loadScriptFile(file);
				rightSqlPanel.loadScriptFile(file);
			}
		});
		fileMenu.add(openItem);

		JMenuItem openExampleItem = new JMenuItem("Open Example...");
		openExampleItem.addActionListener(e -> {
			if (!confirmDiscardChangesInBothPanels()) {
				return;
			}
			File file = leftSqlPanel.chooseExampleFile();
			if (file != null) {
				leftSqlPanel.loadExampleFile(file);
				rightSqlPanel.loadExampleFile(file);
			}
		});
		fileMenu.add(openExampleItem);

		JMenuItem exitItem = new JMenuItem("Exit");
		exitItem.addActionListener(e -> exitApplication());
		fileMenu.add(exitItem);

		return fileMenu;
	}

	/**
	 * Check both panels for unsaved changes before a file is opened in both of them.
	 *
	 * @return {@code false} if the user cancelled in either panel
	 */
	private boolean confirmDiscardChangesInBothPanels() {
		return leftSqlPanel.checkUnsavedChanges("opening a new file")
				&& rightSqlPanel.checkUnsavedChanges("opening a new file");
	}

	/**
	 * Helper method to create a File menu for a given SqlPanel, reducing code duplication.
	 *
	 * @param left       {@code true} to create the left menu (mnemonic L, Ctrl accelerators),
	 *                   {@code false} to create the right menu (mnemonic R, Ctrl+Alt accelerators)
	 * @param sqlPanel   the panel on which the New, Open, Save and Save As actions operate
	 * @return the configured JMenu
	 */
	private JMenu createFileMenu(boolean left, SqlPanel sqlPanel) {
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

		JMenuItem openExampleItem = new JMenuItem("Open Example...");
		openExampleItem.addActionListener(e -> sqlPanel.openResourceScript());
		fileMenu.add(openExampleItem);

		JMenuItem saveItem = new JMenuItem("Save");
		saveItem.setAccelerator(KeyStroke.getKeyStroke(VK_S, vk_mask));
		saveItem.addActionListener(e -> sqlPanel.saveScript());
		fileMenu.add(saveItem);

		JMenuItem saveAsItem = new JMenuItem("Save As...");
		saveAsItem.setAccelerator(KeyStroke.getKeyStroke(VK_S, vk_mask | SHIFT_DOWN_MASK));
		saveAsItem.addActionListener(e -> sqlPanel.saveScriptAs());
		fileMenu.add(saveAsItem);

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

}
