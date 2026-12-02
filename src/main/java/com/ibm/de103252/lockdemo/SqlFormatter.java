package com.ibm.de103252.lockdemo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Basic SQL formatter: puts the major clauses on their own line and indents
 * some of them. String literals, quoted identifiers and comments are copied
 * unchanged, so formatting never alters the meaning of a statement or turns
 * code into a comment.
 */
final class SqlFormatter {

	/** Text that must not be touched: literals, quoted identifiers, comments. */
	private static final Pattern PROTECTED = Pattern.compile("'(?:[^']|'')*'|\"(?:[^\"]|\"\")*\"|--[^\\n]*|/\\*.*?\\*/",
			Pattern.DOTALL);

	/**
	 * Keywords that start a new line. LEFT and RIGHT are also functions, and ON is
	 * also part of ON DELETE and ON UPDATE of a foreign key. INTO stays on the line
	 * of INSERT.
	 */
	private static final Pattern CLAUSE = Pattern.compile(
			"(\\s+)(SELECT|FROM|WHERE|JOIN|INNER|LEFT(?!\\s*\\()|RIGHT(?!\\s*\\()|OUTER|ON(?!\\s+(?:DELETE|UPDATE)\\b)"
					+ "|GROUP\\s+BY|ORDER\\s+BY|HAVING|UNION|INSERT|VALUES|UPDATE|SET|DELETE|BEGIN|COMMIT|ROLLBACK)\\b",
			Pattern.CASE_INSENSITIVE);

	/** The words that make a following UPDATE or DELETE part of the same clause. */
	private static final Pattern CONTINUES_CLAUSE = Pattern.compile("(?i)\\b(?:FOR|ON)\\s*$");

	/** Keywords that are indented when they start a line. */
	private static final Pattern INDENTED = Pattern.compile("(?i)WHERE|ON|SET|VALUES");

	private SqlFormatter() {
	}

	/**
	 * Formats SQL text.
	 *
	 * @param sql the SQL text
	 * @return the formatted text
	 */
	static String format(String sql) {
		StringBuilder result = new StringBuilder();
		Matcher m = PROTECTED.matcher(sql);
		int end = 0;
		while (m.find()) {
			result.append(formatCode(sql.substring(end, m.start()))).append(m.group());
			end = m.end();
		}
		result.append(formatCode(sql.substring(end)));
		return result.toString().strip();
	}

	private static String formatCode(String code) {
		String text = code
				// Collapse runs of blanks inside a line, but keep leading indentation
				.replaceAll("(?<=\\S)[ \\t]{2,}", " ")
				// Remove trailing blanks
				.replaceAll("[ \\t]+(?=\\n)", "");
		return CLAUSE.matcher(text).replaceAll(mr -> {
			String keyword = mr.group(2).replaceAll("\\s+", " ");
			boolean updateOrDelete = keyword.equalsIgnoreCase("UPDATE") || keyword.equalsIgnoreCase("DELETE");
			if (updateOrDelete && CONTINUES_CLAUSE.matcher(text.substring(0, mr.start())).find()) {
				// FOR UPDATE, ON DELETE: not the start of a statement
				return Matcher.quoteReplacement(mr.group());
			}
			// Keep blank lines, for example between statements
			long newlines = mr.group(1).chars().filter(ch -> ch == '\n').count();
			String indent = INDENTED.matcher(keyword).matches() ? "  " : "";
			return Matcher.quoteReplacement("\n".repeat((int) Math.max(1, newlines)) + indent + keyword);
		});
	}
}
