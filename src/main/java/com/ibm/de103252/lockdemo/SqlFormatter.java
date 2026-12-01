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

	/** Keywords that start a new line. */
	private static final Pattern CLAUSE = Pattern.compile(
			"\\s+(SELECT|FROM|WHERE|JOIN|INNER|LEFT|RIGHT|OUTER|ON|GROUP\\s+BY|ORDER\\s+BY|HAVING|UNION"
					+ "|INSERT|INTO|VALUES|UPDATE|SET|DELETE|BEGIN|COMMIT|ROLLBACK)\\b",
			Pattern.CASE_INSENSITIVE);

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
		return CLAUSE.matcher(code
				// Collapse runs of blanks inside a line, but keep leading indentation
				.replaceAll("(?<=\\S)[ \\t]{2,}", " ")
				// Remove trailing blanks
				.replaceAll("[ \\t]+(?=\\n)", "")).replaceAll(mr -> {
					String keyword = mr.group(1).replaceAll("\\s+", " ");
					String indent = INDENTED.matcher(keyword).matches() ? "  " : "";
					return Matcher.quoteReplacement("\n" + indent + keyword);
				});
	}
}
