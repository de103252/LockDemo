package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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

	@Test
	void listsThePackagedScripts() throws IOException {
		List<String> names = ScriptManager.listResources();
		assertTrue(names.contains("H2/00 Setup.sql"), names.toString());
		assertTrue(names.contains("Derby/01 Demo.sql"), names.toString());
		assertEquals(names.stream().sorted().toList(), names);
	}

	@Test
	void loadsAPackagedScriptWithoutAFile() throws IOException {
		ScriptManager manager = new ScriptManager();
		String content = manager.loadResource("H2/00 Setup.sql");
		assertFalse(content.isBlank());
		assertNull(manager.getCurrentFile());
		assertFalse(manager.isModified(content));
	}

	@Test
	void missingPackagedScriptIsAnError() {
		assertThrows(IOException.class, () -> new ScriptManager().loadResource("nope.sql"));
	}
}
