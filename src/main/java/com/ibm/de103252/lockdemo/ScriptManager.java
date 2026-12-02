package com.ibm.de103252.lockdemo;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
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
import java.util.stream.Collectors;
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
     * Load a SQL script that is packaged as a resource below {@value #RESOURCE_ROOT}.
     * The script has no file, so it cannot be saved back; Save then asks for a file name.
     *
     * @param name The name of the script as returned by {@link #listResources()}
     * @return The content of the script
     * @throws IOException if the resource does not exist or cannot be read
     */
    public String loadResource(String name) throws IOException {
        try (InputStream in = ScriptManager.class.getResourceAsStream(RESOURCE_ROOT + "/" + name)) {
            if (in == null) {
                throw new IOException(String.format("Resource does not exist: %s", name));
            }
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            clearCurrentFile();
            lastLoadedContent = content;
            return content;
        }
    }

    /**
     * List the SQL scripts that are packaged as resources below {@value #RESOURCE_ROOT},
     * whether they are in a directory (IDE, tests) or in a jar.
     *
     * @return The names of the scripts, relative to the resource root and with "/"
     *         as separator, in alphabetical order
     * @throws IOException if the resources cannot be scanned
     */
    public static List<String> listResources() throws IOException {
        URL root = ScriptManager.class.getResource(RESOURCE_ROOT);
        if (root == null) {
            return new ArrayList<>();
        }
        try {
            URI uri = root.toURI();
            if ("jar".equals(uri.getScheme())) {
                try (FileSystem fs = FileSystems.newFileSystem(uri, Map.of())) {
                    return scan(fs.getPath(RESOURCE_ROOT));
                } catch (FileSystemAlreadyExistsException e) {
                    return scan(FileSystems.getFileSystem(uri).getPath(RESOURCE_ROOT));
                }
            }
            return scan(Path.of(uri));
        } catch (URISyntaxException e) {
            throw new IOException(e);
        }
    }

    private static List<String> scan(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> hasSqlExtension(p.getFileName().toString()))
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .collect(Collectors.toList());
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
        if (script == null || script.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        List<String> statements = new ArrayList<>();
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
                String statement = currentStatement.toString().trim();
                if (!statement.isEmpty()) {
                    statements.add(statement);
                }
                currentStatement = new StringBuilder();
                firstWordSeen = false;
                startsWithCreate = false;
                continue;
            }
            
            currentStatement.append(c);
        }
        
        // Add the last statement if it doesn't end with semicolon
        String lastStatement = currentStatement.toString().trim();
        if (!lastStatement.isEmpty()) {
            statements.add(lastStatement);
        }
        
        return statements;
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
        return file != null && hasSqlExtension(file.getName());
    }

    private static boolean hasSqlExtension(String fileName) {
        String name = fileName.toLowerCase();
        return Arrays.stream(getSqlFileExtensions())
                     .anyMatch(ext -> name.endsWith("." + ext));
    }
}

