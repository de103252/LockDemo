package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ScriptManagerTest {

	@Test
	void splitsAtSemicolons() {
		assertEquals(List.of("select 1", "select 2"), ScriptManager.parseStatements("select 1; select 2;"));
	}

	@Test
	void lastStatementNeedsNoSemicolon() {
		assertEquals(List.of("select 1", "select 2"), ScriptManager.parseStatements("select 1;\nselect 2"));
	}

	@Test
	void ignoresSemicolonsInLiteralsAndComments() {
		assertEquals(List.of("insert into t values ('a;b')", "select \"x;y\" from t -- one; two"),
				ScriptManager.parseStatements("insert into t values ('a;b'); select \"x;y\" from t -- one; two\n"));
		assertEquals(List.of("select /* a; b */ 1"), ScriptManager.parseStatements("select /* a; b */ 1;"));
	}

	@Test
	void blankScriptHasNoStatements() {
		assertTrue(ScriptManager.parseStatements(null).isEmpty());
		assertTrue(ScriptManager.parseStatements(" \n ").isEmpty());
		assertTrue(ScriptManager.parseStatements(";;").isEmpty());
	}
}
