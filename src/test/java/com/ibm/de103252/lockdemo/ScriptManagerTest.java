package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

	@Test
	void doesNotSplitTheBodyOfACreateStatement() {
		String trigger = "create trigger tr after insert on t for each row begin insert into log values (1); "
				+ "update t set a = 1; end";
		assertEquals(List.of(trigger, "select 1"), ScriptManager.parseStatements(trigger + "; select 1;"));
	}

	@Test
	void nestedBlocksAndEndIfInACreateStatement() {
		String proc = "create procedure p() begin if 1 = 1 then select 1; end if; "
				+ "set x = case when 1 = 1 then 1 else 2 end; end";
		assertEquals(List.of(proc, "select 2"), ScriptManager.parseStatements(proc + ";\nselect 2"));
	}

	@Test
	void beginInAnotherStatementDoesNotSwallowTheScript() {
		assertEquals(List.of("begin", "select 1"), ScriptManager.parseStatements("begin; select 1"));
		assertEquals(List.of("select 'begin'", "select 1"), ScriptManager.parseStatements("select 'begin'; select 1"));
	}

	@Test
	void slashStarSlashDoesNotCloseTheComment() {
		assertEquals(List.of("select /*/ ; */ 1", "select 2"),
				ScriptManager.parseStatements("select /*/ ; */ 1; select 2"));
	}

	private static String statementAt(String script, int caret) {
		ScriptManager.StatementSpan span = ScriptManager.statementAt(script, caret);
		return span == null ? null : span.text(script);
	}

	@Test
	void statementAtTheCaretIsTheOneThatContainsIt() {
		String script = "select 1;\nselect\n  2;\nselect 3";
		assertEquals("select 1", statementAt(script, 0));
		assertEquals("select 1", statementAt(script, 5));
		assertEquals("select\n  2", statementAt(script, script.indexOf("  2")));
		assertEquals("select 3", statementAt(script, script.length()));
	}

	@Test
	void statementAtBetweenStatementsIsTheNextOne() {
		String script = "select 1;\n\n-- two\nselect 2;";
		assertEquals("-- two\nselect 2", statementAt(script, 10));
		// Right behind the semicolon is still the first statement
		assertEquals("select 1", statementAt(script, 9));
	}

	@Test
	void statementAtIgnoresCommentsAfterTheLastStatement() {
		String script = "select 1;\n-- the end\n";
		assertEquals("select 1", statementAt(script, 3));
		assertNull(statementAt(script, 10));
		assertNull(statementAt("  ", 1));
		assertNull(statementAt(null, 0));
	}

	@Test
	void statementAtKeepsBlocksTogether() {
		String proc = "create procedure p() begin select 1; select 2; end";
		String script = "select 0;\n" + proc + ";\nselect 3;";
		assertEquals(proc, statementAt(script, script.indexOf("select 2")));
	}

	@Test
	void nextStatementStartSkipsToTheFollowingStatement() {
		String script = "select 1;\n\nselect 2;\n-- end";
		ScriptManager.StatementSpan first = ScriptManager.statementAt(script, 0);
		assertEquals(script.indexOf("select 2"), ScriptManager.nextStatementStart(script, first, null));
		ScriptManager.StatementSpan last = ScriptManager.statementAt(script, script.indexOf("select 2"));
		assertEquals(script.length(), ScriptManager.nextStatementStart(script, last, null));
	}

	@Test
	void nextStatementStartSkipsStatementsForTheOtherPanel() {
		String script = "select 0;\n/* 1 L */ select 1;\n/* 2 R */ select 2;\n-- note\n/* L */ select 3;\nselect 4;";
		ScriptManager.StatementSpan first = ScriptManager.statementAt(script, 0);
		assertEquals(script.indexOf("/* 1 L */"),
				ScriptManager.nextStatementStart(script, first, ScriptManager.Side.LEFT));
		assertEquals(script.indexOf("/* 2 R */"),
				ScriptManager.nextStatementStart(script, first, ScriptManager.Side.RIGHT));
		ScriptManager.StatementSpan one = ScriptManager.statementAt(script, script.indexOf("/* 1 L */"));
		assertEquals(script.indexOf("/* 2 R */"),
				ScriptManager.nextStatementStart(script, one, ScriptManager.Side.RIGHT));
		// The statement starts at the comment that precedes the marked one
		ScriptManager.StatementSpan two = ScriptManager.statementAt(script, script.indexOf("/* 2 R */"));
		assertEquals(script.indexOf("-- note"),
				ScriptManager.nextStatementStart(script, two, ScriptManager.Side.LEFT));
		assertEquals(script.indexOf("select 4"),
				ScriptManager.nextStatementStart(script, two, ScriptManager.Side.RIGHT));
		ScriptManager.StatementSpan three = ScriptManager.statementAt(script, script.indexOf("/* L */"));
		assertEquals(script.indexOf("select 4"),
				ScriptManager.nextStatementStart(script, three, ScriptManager.Side.RIGHT));
		// The last statement is not marked, so it is for both panels
		ScriptManager.StatementSpan four = ScriptManager.statementAt(script, script.indexOf("select 4"));
		assertEquals(script.length(), ScriptManager.nextStatementStart(script, four, ScriptManager.Side.LEFT));
	}

	@Test
	void firstStatementStartIsTheSqlOfTheFirstStatementForThePanel() {
		String script = "-- intro\n\n/* L */ select 1;\n/* R */ select 2;\nselect 3;";
		assertEquals(script.indexOf("select 1"), ScriptManager.firstStatementStart(script, null));
		assertEquals(script.indexOf("select 1"), ScriptManager.firstStatementStart(script, ScriptManager.Side.LEFT));
		assertEquals(script.indexOf("select 2"), ScriptManager.firstStatementStart(script, ScriptManager.Side.RIGHT));
		assertEquals(0, ScriptManager.firstStatementStart("-- only a comment", ScriptManager.Side.LEFT));
	}

	@Test
	void sideOfIsTheLastNonBlankCharacterOfTheCommentOnTheSameLine() {
		assertSide(ScriptManager.Side.LEFT, "/* 3 L */ select 1");
		assertSide(ScriptManager.Side.LEFT, "/* L */select 1");
		assertSide(ScriptManager.Side.LEFT, "/* some text L  */ select 1");
		assertSide(ScriptManager.Side.RIGHT, "/* 4 R */ select 1");
		assertSide(ScriptManager.Side.LEFT, "-- before\n/* R */ /* L */ select 1");
		// Not marked: other last character, no comment, comment on another line
		assertSide(null, "/* LR 1 */ select 1");
		assertSide(null, "/* left */ select 1");
		assertSide(null, "select 1 /* L */");
		assertSide(null, "/* L */\nselect 1");
		assertSide(null, "-- L\nselect 1");
		assertSide(null, "/* L */ -- note\nselect 1");
	}

	private static void assertSide(ScriptManager.Side expected, String script) {
		ScriptManager.StatementSpan span = ScriptManager.parseStatementSpans(script).get(0);
		assertEquals(expected, ScriptManager.sideOf(script, span), script);
	}

	@Test
	void codeStartSkipsLeadingComments() {
		String script = "select 1;\n-- note\n/* more\n text */ -- again\n  select 2;";
		ScriptManager.StatementSpan second = ScriptManager.statementAt(script, script.indexOf("-- note"));
		assertEquals(script.indexOf("select 2"), ScriptManager.codeStart(script, second));
		ScriptManager.StatementSpan first = ScriptManager.statementAt(script, 0);
		assertEquals(0, ScriptManager.codeStart(script, first));
	}

	@Test
	void extractsThePackagedScripts() throws IOException {
		Path dir = ScriptManager.extractResources();
		assertTrue(Files.isRegularFile(dir.resolve("H2/00 Setup.sql")));
		assertTrue(Files.isRegularFile(dir.resolve("Derby/01 Demo.sql")));
		assertTrue(Files.isRegularFile(dir.resolve("Db2/01.sql")));
		assertTrue(Files.isRegularFile(dir.resolve("PostgreSQL/00 Setup.sql")));
		assertEquals(dir, ScriptManager.extractResources());
	}

	@Test
	void loadsACopyWithoutRememberingTheFile() throws IOException {
		ScriptManager manager = new ScriptManager();
		String content = manager.loadCopy(ScriptManager.extractResources().resolve("H2/00 Setup.sql").toFile());
		assertFalse(content.isBlank());
		assertNull(manager.getCurrentFile());
		assertFalse(manager.isModified(content));
	}

	@Test
	void missingCopyIsAnError() {
		assertThrows(IOException.class, () -> new ScriptManager().loadCopy(new File("nope.sql")));
	}
}
