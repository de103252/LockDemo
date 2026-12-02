package com.ibm.de103252.lockdemo;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.prefs.Preferences;

import com.formdev.flatlaf.FlatLaf;

import org.fife.ui.rsyntaxtextarea.Theme;

/**
 * Font and syntax color scheme used by the SQL editors and result areas of both
 * panels. The choices are persisted in the user preferences.
 *
 * <p>
 * The font is chosen from a list of fixed-width fonts that ship with the major
 * operating systems; the first one that is installed is the default. The color
 * scheme defaults to {@link #SCHEME_AUTO}, which picks a light or dark scheme
 * matching the current look and feel.
 */
public final class EditorAppearance {

	/** Scheme id that selects a light or dark scheme following the look and feel. */
	public static final String SCHEME_AUTO = "auto";

	/** Smallest allowed font size. */
	public static final int MIN_FONT_SIZE = 8;
	/** Largest allowed font size. */
	public static final int MAX_FONT_SIZE = 48;
	/** Default font size. */
	public static final int DEFAULT_FONT_SIZE = 14;

	/**
	 * A syntax color scheme.
	 *
	 * @param id       the id stored in the preferences
	 * @param label    the name shown in the menu
	 * @param resource the classpath location of the RSyntaxTextArea theme file
	 */
	public record Scheme(String id, String label, String resource) {
	}

	private static final String RSTA_THEMES = "/org/fife/ui/rsyntaxtextarea/themes/";
	private static final Scheme LIGHT = new Scheme("lockdemo-light", "LockDemo Light", "/themes/lockdemo-light.xml");
	private static final Scheme DARK = new Scheme("lockdemo-dark", "LockDemo Dark", "/themes/lockdemo-dark.xml");

	/** The selectable schemes, not including {@link #SCHEME_AUTO}. */
	private static final List<Scheme> SCHEMES = List.of(LIGHT, DARK,
			new Scheme("monokai", "Monokai", RSTA_THEMES + "monokai.xml"),
			new Scheme("vs", "Visual Studio", RSTA_THEMES + "vs.xml"),
			new Scheme("idea", "IntelliJ IDEA", RSTA_THEMES + "idea.xml"),
			new Scheme("eclipse", "Eclipse", RSTA_THEMES + "eclipse.xml"),
			new Scheme("default", "RSyntaxTextArea Default", RSTA_THEMES + "default.xml"),
			new Scheme("dark", "RSyntaxTextArea Dark", RSTA_THEMES + "dark.xml"));

	/**
	 * Fixed-width font families in order of preference: Windows, cross-platform,
	 * macOS, Linux. {@link Font#MONOSPACED} is the last resort.
	 */
	static final List<String> FONT_CANDIDATES = List.of("Cascadia Mono", "JetBrains Mono", "Consolas", "Menlo",
			"DejaVu Sans Mono", "Liberation Mono", "Noto Sans Mono", "Monaco", "Courier New", Font.MONOSPACED);

	private static final Preferences PREFS = Preferences.userRoot().node(LockDemo.class.getName());
	private static final String PREF_FONT = "editorFont";
	private static final String PREF_FONT_SIZE = "editorFontSize";
	private static final String PREF_SCHEME = "editorScheme";

	private static Set<String> installedFamilies;

	private EditorAppearance() {
	}

	/**
	 * @return the fixed-width font families that can be selected on this system
	 */
	public static List<String> fontFamilies() {
		return availableFamilies(installedFamilies());
	}

	/**
	 * @param installed the installed font families
	 * @return the candidates among {@code installed}, in order of preference; the
	 *         logical font {@link Font#MONOSPACED} is always included
	 */
	static List<String> availableFamilies(Collection<String> installed) {
		List<String> result = new ArrayList<>();
		for (String candidate : FONT_CANDIDATES) {
			if (candidate.equals(Font.MONOSPACED) || installed.contains(candidate)) {
				result.add(candidate);
			}
		}
		return result;
	}

	/**
	 * @return the selected font family, or the best installed default
	 */
	public static String fontFamily() {
		List<String> families = fontFamilies();
		String saved = PREFS.get(PREF_FONT, null);
		return saved != null && families.contains(saved) ? saved : families.get(0);
	}

	/**
	 * @return the selected font size
	 */
	public static int fontSize() {
		return clampSize(PREFS.getInt(PREF_FONT_SIZE, DEFAULT_FONT_SIZE));
	}

	/**
	 * @return the selected font
	 */
	public static Font font() {
		return new Font(fontFamily(), Font.PLAIN, fontSize());
	}

	/**
	 * @param family the font family to use from now on
	 */
	public static void setFontFamily(String family) {
		PREFS.put(PREF_FONT, family);
	}

	/**
	 * @param size the font size to use from now on, limited to the allowed range
	 */
	public static void setFontSize(int size) {
		PREFS.putInt(PREF_FONT_SIZE, clampSize(size));
	}

	/**
	 * @return the selectable color schemes, not including the automatic choice
	 */
	public static List<Scheme> schemes() {
		return SCHEMES;
	}

	/**
	 * @return the id of the selected scheme, {@link #SCHEME_AUTO} by default
	 */
	public static String schemeId() {
		String saved = PREFS.get(PREF_SCHEME, SCHEME_AUTO);
		return SCHEME_AUTO.equals(saved) || findScheme(saved) != null ? saved : SCHEME_AUTO;
	}

	/**
	 * @param id the id of the scheme to use from now on, or {@link #SCHEME_AUTO}
	 */
	public static void setSchemeId(String id) {
		PREFS.put(PREF_SCHEME, id);
	}

	/**
	 * Loads the selected color scheme.
	 *
	 * @param font the font for the editor and its syntax tokens
	 * @return the theme to apply to the editor
	 * @throws IOException if the theme cannot be read
	 */
	public static Theme loadTheme(Font font) throws IOException {
		return loadTheme(resolveScheme(schemeId(), FlatLaf.isLafDark()), font);
	}

	/**
	 * Loads a color scheme.
	 *
	 * @param scheme the scheme to load
	 * @param font   the font for the editor and its syntax tokens
	 * @return the theme to apply to the editor
	 * @throws IOException if the theme cannot be read
	 */
	static Theme loadTheme(Scheme scheme, Font font) throws IOException {
		try (InputStream in = EditorAppearance.class.getResourceAsStream(scheme.resource())) {
			if (in == null) {
				throw new IOException("Missing theme resource " + scheme.resource());
			}
			return Theme.load(in, font);
		}
	}

	/**
	 * @param id   a scheme id or {@link #SCHEME_AUTO}
	 * @param dark whether the look and feel is dark; used for {@link #SCHEME_AUTO}
	 * @return the scheme to use
	 */
	static Scheme resolveScheme(String id, boolean dark) {
		Scheme scheme = SCHEME_AUTO.equals(id) ? null : findScheme(id);
		return scheme != null ? scheme : dark ? DARK : LIGHT;
	}

	private static Scheme findScheme(String id) {
		for (Scheme scheme : SCHEMES) {
			if (scheme.id().equals(id)) {
				return scheme;
			}
		}
		return null;
	}

	private static int clampSize(int size) {
		return Math.max(MIN_FONT_SIZE, Math.min(MAX_FONT_SIZE, size));
	}

	private static synchronized Set<String> installedFamilies() {
		if (installedFamilies == null) {
			installedFamilies = new HashSet<>(
					List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
		}
		return installedFamilies;
	}
}
