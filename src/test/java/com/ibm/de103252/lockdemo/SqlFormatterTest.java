package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SqlFormatterTest {

	@Test
	void putsClausesOnSeparateLines() {
		assertEquals("select a, b\nfrom t\n  where a = 1\norder by b",
				SqlFormatter.format("select a,   b from t where a = 1 order   by b"));
	}

	@Test
	void keepsStatementsOnSeparateLinesAndKeywordCase() {
		assertEquals("SELECT 1 FROM t".replace(" FROM", "\nFROM"), SqlFormatter.format("SELECT 1 FROM t"));
	}

	@Test
	void doesNotTurnCodeIntoComment() {
		String formatted = SqlFormatter.format("select 1 -- one\nfrom t");
		assertEquals("select 1 -- one\nfrom t", formatted);
	}

	@Test
	void keepsLiteralsAndBlockCommentsUnchanged() {
		assertEquals("select 'a  from   b', \"x  y\" /* where  x */\nfrom t",
				SqlFormatter.format("select 'a  from   b', \"x  y\" /* where  x */ from t"));
	}

	@Test
	void doesNotSplitIdentifiersThatStartWithAKeyword() {
		assertEquals("select one, order_id, onset\nfrom t",
				SqlFormatter.format("select one, order_id, onset from t"));
	}

	@Test
	void keepsExistingIndentationOfOtherLines() {
		assertEquals("select 1\nfrom t\n  where a = 1\n    and b = 2",
				SqlFormatter.format("select 1\nfrom t\n  where a = 1\n    and b = 2"));
	}
}
