package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.folding.Fold;
import org.junit.jupiter.api.Test;

class SqlFoldParserTest {

	private static List<Fold> folds(String sql) {
		RSyntaxTextArea area = new RSyntaxTextArea();
		area.setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_SQL);
		area.setText(sql);
		return new SqlFoldParser().getFolds(area);
	}

	/** The number of folds including the nested ones. */
	private static int count(List<Fold> folds) {
		int count = 0;
		for (Fold fold : folds) {
			count += 1 + count(fold);
		}
		return count;
	}

	private static int count(Fold fold) {
		int count = 0;
		for (int i = 0; i < fold.getChildCount(); i++) {
			count += 1 + count(fold.getChild(i));
		}
		return count;
	}

	@Test
	void foldsABeginEndBlock() {
		assertEquals(1, folds("begin\n  select 1;\nend;\n").size());
	}

	@Test
	void endIfAndEndLoopDoNotLeaveAnOpenFold() {
		String sql = "begin\n  if 1 = 1 then\n    select 1;\n  end if;\n  loop\n    select 2;\n  end loop;\nend;\n"
				+ "begin\n  select 3;\nend;\n";
		List<Fold> folds = folds(sql);
		// The first block contains the loop; the second block is a fold of its own
		assertEquals(2, folds.size());
		assertEquals(1, folds.get(0).getChildCount());
		assertEquals(0, folds.get(1).getChildCount());
	}

	@Test
	void multiLineStatementIsFolded() {
		assertEquals(1, count(folds("select 1\n  from t\n where a = 1;\n")));
		assertEquals(0, count(folds("select 1 from t;\n")));
	}
}
