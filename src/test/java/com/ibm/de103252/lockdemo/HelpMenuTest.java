package com.ibm.de103252.lockdemo;

import static java.awt.event.KeyEvent.VK_A;
import static java.awt.event.KeyEvent.VK_F1;
import static java.awt.event.KeyEvent.VK_H;
import static java.awt.event.KeyEvent.VK_U;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;

import javax.swing.Icon;
import javax.swing.JDialog;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JSeparator;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;

class HelpMenuTest {

	@Test
	void helpMenuHasExpectedStructureAndShortcuts() {
		LockDemo lockDemo = new LockDemo();
		JMenu helpMenu = lockDemo.createHelpMenu();

		assertEquals("Help", helpMenu.getText());
		assertEquals(VK_H, helpMenu.getMnemonic());

		assertEquals(3, helpMenu.getItemCount());

		JMenuItem userGuideItem = helpMenu.getItem(0);
		assertEquals("User Guide", userGuideItem.getText());
		assertEquals(VK_U, userGuideItem.getMnemonic());
		assertEquals(KeyStroke.getKeyStroke(VK_F1, 0), userGuideItem.getAccelerator());

		assertTrue(helpMenu.getMenuComponent(1) instanceof JSeparator);

		JMenuItem aboutItem = helpMenu.getItem(2);
		assertEquals("About...", aboutItem.getText());
		assertEquals(VK_A, aboutItem.getMnemonic());
	}

	@Test
	void aboutIconLoadsAndScales() {
		Icon icon = LockDemo.createAboutIcon();
		assertNotNull(icon, "About icon should load successfully");
		assertEquals(64, icon.getIconWidth());
		assertEquals(64, icon.getIconHeight());
	}

	@Test
	void ibmLogoLoadsAndScales() {
		Icon icon = LockDemo.createIbmLogoIcon();
		assertNotNull(icon, "IBM logo should load successfully");
		assertEquals(80, icon.getIconWidth());
		assertEquals(30, icon.getIconHeight());
	}

	@Test
	void aboutDialogConstructsProperly() {
		LockDemo lockDemo = new LockDemo();
		JDialog dialog = lockDemo.createAboutDialog();
		assertNotNull(dialog);
		assertEquals("About Database Lock Demo", dialog.getTitle());
		assertTrue(dialog.isModal());
		assertNotNull(dialog.getRootPane().getDefaultButton());
		assertEquals("OK", dialog.getRootPane().getDefaultButton().getText());
	}

	@Test
	void aboutMessageContainsExpectedDetails() {
		String message = LockDemo.getAboutMessage();
		assertNotNull(message);
		assertTrue(message.contains("Database Lock Demo"));
		assertTrue(message.contains("Apache Derby"));
		assertTrue(message.contains("H2"));
		assertTrue(message.contains("PostgreSQL"));
		assertTrue(message.contains("Db2 for z/OS"));
	}

	@Test
	void resourcesExistOnClasspath() throws Exception {
		try (InputStream helpIn = LockDemo.class.getResourceAsStream("/help/USER_GUIDE.html")) {
			assertNotNull(helpIn, "Help HTML resource should be present on classpath");
			assertTrue(helpIn.readAllBytes().length > 0);
		}

		try (InputStream lockIn = LockDemo.class.getResourceAsStream("/lock.png")) {
			assertNotNull(lockIn, "Lock PNG resource should be present on classpath");
			assertTrue(lockIn.readAllBytes().length > 0);
		}

		try (InputStream ibmLogoIn = LockDemo.class.getResourceAsStream("/ibm-logo.png")) {
			assertNotNull(ibmLogoIn, "IBM logo PNG resource should be present on classpath");
			assertTrue(ibmLogoIn.readAllBytes().length > 0);
		}
	}
}
