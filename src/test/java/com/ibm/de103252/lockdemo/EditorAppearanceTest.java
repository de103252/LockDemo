package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.util.List;

import org.junit.jupiter.api.Test;

class EditorAppearanceTest {

	@Test
	void everySchemeLoadsAndValidatesAgainstTheDtd() throws Exception {
		Font font = new Font(Font.MONOSPACED, Font.PLAIN, 14);
		for (EditorAppearance.Scheme scheme : EditorAppearance.schemes()) {
			assertNotNull(EditorAppearance.loadTheme(scheme, font), scheme.id());
		}
	}

	@Test
	void autoSchemeFollowsLookAndFeel() {
		assertEquals("lockdemo-dark", EditorAppearance.resolveScheme(EditorAppearance.SCHEME_AUTO, true).id());
		assertEquals("lockdemo-light", EditorAppearance.resolveScheme(EditorAppearance.SCHEME_AUTO, false).id());
	}

	@Test
	void explicitSchemeIgnoresLookAndFeel() {
		assertEquals("monokai", EditorAppearance.resolveScheme("monokai", false).id());
		assertEquals("lockdemo-dark", EditorAppearance.resolveScheme("unknown", true).id());
	}

	@Test
	void availableFamiliesKeepsPreferenceOrderAndAlwaysIncludesMonospaced() {
		List<String> result = EditorAppearance.availableFamilies(List.of("Consolas", "Cascadia Mono", "Arial"));
		assertEquals(List.of("Cascadia Mono", "Consolas", Font.MONOSPACED), result);
		assertEquals(List.of(Font.MONOSPACED), EditorAppearance.availableFamilies(List.of()));
	}

	@Test
	void fontSizeIsLimitedToAllowedRange() {
		int saved = EditorAppearance.fontSize();
		try {
			EditorAppearance.setFontSize(1000);
			assertEquals(EditorAppearance.MAX_FONT_SIZE, EditorAppearance.fontSize());
			EditorAppearance.setFontSize(1);
			assertEquals(EditorAppearance.MIN_FONT_SIZE, EditorAppearance.fontSize());
		} finally {
			EditorAppearance.setFontSize(saved);
		}
	}

	@Test
	void fontFamilyIsAlwaysAvailable() {
		assertTrue(EditorAppearance.fontFamilies().contains(EditorAppearance.fontFamily()));
	}
}
