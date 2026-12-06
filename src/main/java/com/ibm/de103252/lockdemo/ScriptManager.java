package com.ibm.de103252.lockdemo;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;
import java.util.stream.Stream;

/**
 * Manages loading and saving of SQL scripts.
 * Provides functionality to parse multi-statement scripts and handle file operations.
 */
public class ScriptManager {
    private File currentFile;
    private String lastLoadedContent;
    private static final String PREF_LAST_DIRECTORY = "lastDirectory";
    static final String RESOURCE_ROOT = "/scripts";
    private static Path extractedDirectory;
    
    /**
     * Load a SQL script from a file.
     *
     * @param file The file to load
     * @return The content of the file
     * @throws IOException if the file cannot be read
     */
    public String loadScript(File file) throws IOException {
        if (file == null || !file.exists()) {
            throw new IOException(String.format("File does not exist: %s", file));
        }
        
        Path path = file.toPath();
        lastLoadedContent = Files.readString(path, StandardCharsets.UTF_8);
        currentFile = file;
        
        // Save the directory for next time
        saveLastDirectory(file.getParentFile());
        
        return lastLoadedContent;
    }
    
    /**
     * Load a SQL script from a copy of a packaged script (see {@link #extractResources()}).
     * The copy is not a file of the user, so it is not remembered as the current file
     * (Save then asks for a file name) and its directory is not saved as the last directory.
     *
     * @param file The copy to load
     * @return The content of the file
     * @throws IOException if the file cannot be read
     */
    public String loadCopy(File file) throws IOException {
        String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        clearCurrentFile();
        lastLoadedContent = content;
        return content;
    }

    /**
     * Copy the scripts that are packaged below {@value #RESOURCE_ROOT} to a temporary
     * directory, so that they can be chosen in a regular file dialog. This works whether
     * the resources are in a directory (IDE, tests) or in a jar. The directory is created
     * once per session and deleted when the JVM exits.
     *
     * @return The temporary directory that contains the copies
     * @throws IOException if the scripts cannot be copied
     */
    public static synchronized Path extractResources() throws IOException {
        if (extractedDirectory != null && Files.isDirectory(extractedDirectory)) {
            return extractedDirectory;
        }
        URL root = ScriptManager.class.getResource(RESOURCE_ROOT);
        if (root == null) {
            throw new IOException("The application contains no example scripts");
        }
        Path target = Files.createTempDirectory("lockdemo-scripts");
        target.toFile().deleteOnExit();
        try {
            URI uri = root.toURI();
            if ("jar".equals(uri.getScheme())) {
                try (FileSystem fs = FileSystems.newFileSystem(uri, Map.of())) {
                    copyTree(fs.getPath(RESOURCE_ROOT), target);
                } catch (FileSystemAlreadyExistsException e) {
                    copyTree(FileSystems.getFileSystem(uri).getPath(RESOURCE_ROOT), target);
                }
            } else {
                copyTree(Path.of(uri), target);
            }
        } catch (URISyntaxException e) {
            throw new IOException(e);
        }
        extractedDirectory = target;
        return target;
    }

    /** Copy the tree, and register every copy for deletion; parents are registered before their children. */
    private static void copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path p : (Iterable<Path>) paths::iterator) {
                Path copy = target.resolve(source.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(copy);
                } else {
                    Files.copy(p, copy);
                }
                copy.toFile().deleteOnExit();
            }
        }
    }

    /**
     * Save SQL script content to a file.
     *
     * @param file The file to save to
     * @param content The SQL content to save
     * @throws IOException if the file cannot be written
     */
    public void saveScript(File file, String content) throws IOException {
        if (file == null) {
            throw new IOException("File cannot be null");
        }
        
        Path path = file.toPath();
        Files.writeString(path, content, StandardCharsets.UTF_8);
        currentFile = file;
        lastLoadedContent = content;
        
        // Save the directory for next time
        saveLastDirectory(file.getParentFile());
    }
    
    /**
     * Save content to the currently open file.
     * 
     * @param content The SQL content to save
     * @throws IOException if no file is currently open or if the file cannot be written
     */
    public void save(String content) throws IOException {
        if (currentFile == null) {
            throw new IOException("No file is currently open. Use saveAs instead.");
        }
        saveScript(currentFile, content);
    }
    
    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '#' || c == '@';
    }

    /** The word that starts at the index, or null if a word does not start there. */
    private static String wordAt(char[] chars, int i) {
        if (!Character.isLetter(chars[i]) || (i > 0 && isWordChar(chars[i - 1]))) {
            return null;
        }
        int end = i;
        while (end < chars.length && isWordChar(chars[end])) {
            end++;
        }
        return new String(chars, i, end - i);
    }

    /** The first word at or after the index, skipping blanks. */
    private static String nextWord(char[] chars, int i) {
        while (i < chars.length && Character.isWhitespace(chars[i])) {
            i++;
        }
        return i < chars.length ? wordAt(chars, i) : null;
    }

    /**
     * Parse a SQL script into individual statements.
     * Statements are separated by semicolons, but semicolons within quotes are ignored.
     * The body of a CREATE statement (procedure, function, trigger) is not split at the
     * semicolons inside its BEGIN ... END and CASE ... END blocks.
     *
     * @param script The SQL script to parse
     * @return List of individual SQL statements
     */
    public static List<String> parseStatements(String script) {
        List<String> statements = new ArrayList<>();
        for (StatementSpan span : parseStatementSpans(script)) {
            statements.add(span.text(script));
        }
        return statements;
    }

    /**
     * Where a statement of a script is. The statement text is {@code [start, end)}
     * without surrounding blanks and without the terminating semicolon.
     *
     * @param start the offset of the first character of the statement
     * @param end   the offset after the last character of the statement
     * @param limit the offset after the semicolon that terminates the statement, or
     *              the length of the script if there is none
     */
    public record StatementSpan(int start, int end, int limit) {
        public String text(String script) {
            return script.substring(start, end);
        }
    }

    /**
     * Whether the text contains nothing but comments and blanks, for example the
     * comment after the last semicolon of a script.
     */
    public static boolean isCommentOnly(String sql) {
        return sql.replaceAll("(?s)/\\*.*?\\*/|--[^\\n]*", "").isBlank();
    }

    /** The panel that a statement is meant for, see {@link #sideOf}. */
    public enum Side {
        LEFT, RIGHT
    }

    /**
     * The panel that a statement is meant for: the last non-blank character of the
     * block comment that precedes the statement on the same line decides, {@code L}
     * for the left and {@code R} for the right panel. A comment such as "3 L" in
     * block comment delimiters before the statement marks it for the left panel.
     *
     * @return the side, or null if the statement is not marked
     */
    public static Side sideOf(String script, StatementSpan span) {
        int codeStart = codeStart(script, span);
        int closeOfLast = -1;
        int openOfLast = -1;
        int i = span.start();
        while (i < codeStart) {
            if (script.startsWith("--", i)) {
                int eol = script.indexOf('\n', i);
                i = eol < 0 ? codeStart : eol + 1;
            } else if (script.startsWith("/*", i)) {
                int close = script.indexOf("*/", i + 2);
                if (close < 0) {
                    break;
                }
                openOfLast = i;
                closeOfLast = close;
                i = close + 2;
            } else {
                i++;
            }
        }
        // Only a comment on the line of the statement counts
        if (closeOfLast < 0 || script.substring(closeOfLast + 2, codeStart).indexOf('\n') >= 0) {
            return null;
        }
        String text = script.substring(openOfLast + 2, closeOfLast).stripTrailing();
        if (text.endsWith("L")) {
            return Side.LEFT;
        }
        return text.endsWith("R") ? Side.RIGHT : null;
    }

    /** Whether the statement is marked for the other panel than the given one. */
    private static boolean isForOtherSide(String script, StatementSpan span, Side side) {
        Side marked = side == null ? null : sideOf(script, span);
        return marked != null && marked != side;
    }

    /**
     * The statement that the caret is on: the one that contains it, including its
     * semicolon, or the next one if the caret is between statements. Statements that
     * consist of comments only are not considered.
     *
     * @return the statement, or null if there is none at or after the caret
     */
    public static StatementSpan statementAt(String script, int caret) {
        List<StatementSpan> spans = parseStatementSpans(script);
        for (int i = 0; i < spans.size(); i++) {
            StatementSpan span = spans.get(i);
            if (isCommentOnly(span.text(script))) {
                continue;
            }
            // A caret right behind the semicolon belongs to the statement, unless the
            // next one starts there.
            boolean nextStartsHere = i + 1 < spans.size() && spans.get(i + 1).start() == caret;
            if (caret < span.limit() || (caret == span.limit() && !nextStartsHere)) {
                return span;
            }
        }
        return null;
    }

    /**
     * The offset of the first character of the statement that is neither blank nor
     * part of a comment, or the end of the statement if it has only comments.
     */
    public static int codeStart(String script, StatementSpan span) {
        int i = span.start();
        while (i < span.end()) {
            char c = script.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (script.startsWith("--", i)) {
                int eol = script.indexOf('\n', i);
                i = eol < 0 ? span.end() : eol + 1;
            } else if (script.startsWith("/*", i)) {
                int close = script.indexOf("*/", i + 2);
                i = close < 0 ? span.end() : close + 2;
            } else {
                return i;
            }
        }
        return span.end();
    }

    /**
     * The offset of the SQL text of the first statement that a panel executes, after
     * the comments in front of it. Statements that consist of comments only are
     * skipped, and so are statements that are marked for the other panel.
     *
     * @param side the panel that asks, or null to consider every statement
     * @return the offset, or 0 if there is no such statement
     */
    public static int firstStatementStart(String script, Side side) {
        for (StatementSpan span : parseStatementSpans(script)) {
            if (!isCommentOnly(span.text(script)) && !isForOtherSide(script, span, side)) {
                return codeStart(script, span);
            }
        }
        return 0;
    }

    /**
     * The offset where the statement after the given one starts, or the end of the
     * script if there is none. Statements that consist of comments only are skipped,
     * and so are statements that are marked for the other panel.
     *
     * @param side the panel that asks, or null to consider every statement
     */
    public static int nextStatementStart(String script, StatementSpan span, Side side) {
        for (StatementSpan next : parseStatementSpans(script)) {
            if (next.start() >= span.limit() && !isCommentOnly(next.text(script))
                    && !isForOtherSide(script, next, side)) {
                return next.start();
            }
        }
        return script.length();
    }

    /**
     * Parse a SQL script into the positions of its statements, see
     * {@link #parseStatements(String)}.
     *
     * @param script The SQL script to parse
     * @return the positions of the statements, in script order
     */
    static List<StatementSpan> parseStatementSpans(String script) {
        if (script == null || script.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        List<StatementSpan> statements = new ArrayList<>();
        int segmentStart = 0;
        StringBuilder currentStatement = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        boolean startsWithCreate = false;
        boolean firstWordSeen = false;
        int blockDepth = 0;
        
        char[] chars = script.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            char c = chars[i];
            char next = (i + 1 < chars.length) ? chars[i + 1] : '\0';
            
            // Handle line comments
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && c == '-' && next == '-') {
                inLineComment = true;
                currentStatement.append(c);
                continue;
            }
            
            if (inLineComment) {
                currentStatement.append(c);
                if (c == '\n') {
                    inLineComment = false;
                }
                continue;
            }
            
            // Handle block comments. The opening "/*" is copied as a whole, so that its
            // asterisk cannot be taken for the start of the closing "*/".
            if (!inSingleQuote && !inDoubleQuote && !inLineComment && c == '/' && next == '*') {
                inBlockComment = true;
                currentStatement.append(c).append(next);
                i++; // Skip the asterisk
                continue;
            }
            
            if (inBlockComment) {
                currentStatement.append(c);
                if (c == '*' && next == '/') {
                    currentStatement.append(next);
                    i++; // Skip next character
                    inBlockComment = false;
                }
                continue;
            }
            
            // Handle quotes
            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                currentStatement.append(c);
                continue;
            }
            
            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                currentStatement.append(c);
                continue;
            }
            
            // Handle the words that matter for the structure of a statement
            String word = (inSingleQuote || inDoubleQuote) ? null : wordAt(chars, i);
            if (word != null) {
                if (!firstWordSeen) {
                    firstWordSeen = true;
                    startsWithCreate = word.equalsIgnoreCase("create");
                } else if (startsWithCreate) {
                    if (word.equalsIgnoreCase("begin") || word.equalsIgnoreCase("case")) {
                        blockDepth++;
                    } else if (word.equalsIgnoreCase("end") && blockDepth > 0) {
                        String following = nextWord(chars, i + word.length());
                        // END IF, END LOOP, ... close blocks that were not counted
                        boolean closesOther = following != null && (following.equalsIgnoreCase("if")
                                || following.equalsIgnoreCase("loop") || following.equalsIgnoreCase("while")
                                || following.equalsIgnoreCase("repeat") || following.equalsIgnoreCase("for"));
                        if (!closesOther) {
                            blockDepth--;
                        }
                    }
                }
            }
            
            // Handle statement separator
            if (c == ';' && !inSingleQuote && !inDoubleQuote && blockDepth == 0) {
                addSpan(statements, currentStatement.toString(), segmentStart, i + 1);
                segmentStart = i + 1;
                currentStatement = new StringBuilder();
                firstWordSeen = false;
                startsWithCreate = false;
                continue;
            }
            
            currentStatement.append(c);
        }
        
        // Add the last statement if it doesn't end with semicolon
        addSpan(statements, currentStatement.toString(), segmentStart, chars.length);
        
        return statements;
    }

    /** Adds the statement, unless it is blank, with its position trimmed of blanks. */
    private static void addSpan(List<StatementSpan> spans, String raw, int rawStart, int limit) {
        String trimmed = raw.trim();
        if (!trimmed.isEmpty()) {
            int start = rawStart + raw.indexOf(trimmed.charAt(0));
            spans.add(new StatementSpan(start, start + trimmed.length(), limit));
        }
    }
    
    /**
     * Get the currently open file.
     * 
     * @return The current file, or null if no file is open
     */
    public File getCurrentFile() {
        return currentFile;
    }
    
    /**
     * Get the name of the currently open file.
     * 
     * @return The file name, or "Untitled" if no file is open
     */
    public String getCurrentFileName() {
        return currentFile != null ? currentFile.getName() : "Untitled";
    }
    
    /**
     * Check if the content has been modified since last load/save.
     * 
     * @param currentContent The current content to compare
     * @return true if content has been modified
     */
    public boolean isModified(String currentContent) {
        if (lastLoadedContent == null) {
            return currentContent != null && !currentContent.isEmpty();
        }
        return !lastLoadedContent.equals(currentContent);
    }
    
    /**
     * Clear the current file reference.
     */
    public void clearCurrentFile() {
        currentFile = null;
        lastLoadedContent = null;
    }
    
    /**
     * Get a file extension filter for SQL files.
     *
     * @return Array of SQL file extensions
     */
    public static String[] getSqlFileExtensions() {
        return new String[] { "sql", "ddl", "dml" };
    }
    
    /**
     * Save the last used directory to preferences.
     */
    private void saveLastDirectory(File directory) {
        if (directory != null && directory.isDirectory()) {
            Preferences prefs = Preferences.userRoot().node(ScriptManager.class.getName());
            prefs.put(PREF_LAST_DIRECTORY, directory.getAbsolutePath());
            try {
                prefs.flush();
            } catch (Exception e) {
                // Ignore preference save errors
            }
        }
    }
    
    /**
     * Get the last used directory from preferences.
     * 
     * @return The last used directory, or user's home directory if none saved
     */
    public static File getLastDirectory() {
        Preferences prefs = Preferences.userRoot().node(ScriptManager.class.getName());
        String lastDir = prefs.get(PREF_LAST_DIRECTORY, System.getProperty("user.home"));
        File dir = new File(lastDir);
        
        // Verify directory still exists
        if (dir.exists() && dir.isDirectory()) {
            return dir;
        }
        
        // Fall back to user home if saved directory no longer exists
        return new File(System.getProperty("user.home"));
    }
     
    /**
     * Check if a file has a SQL extension.
     *
     * @param file The file to check
     * @return true if the file has a SQL extension
     */
    public static boolean isSqlFile(File file) {
        if (file == null) {
            return false;
        }
        String name = file.getName().toLowerCase();
        return Arrays.stream(getSqlFileExtensions())
                     .anyMatch(ext -> name.endsWith("." + ext));
    }
}

