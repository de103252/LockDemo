package com.ibm.de103252.lockdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ExecutorTest {

	@Test
	void resultEndsWithNewline() {
		Executor executor = new Executor(true);
		executor.setResult("a");
		assertEquals("a\n", executor.getResult());
		executor.setResult("b\n");
		assertEquals("b\n", executor.getResult());
	}

	@Test
	void nullOrEmptyResultClearsTheResult() {
		Executor executor = new Executor(true);
		executor.setResult("a");
		executor.setResult(null);
		assertEquals("", executor.getResult());
		executor.setResult("a");
		executor.setResult("");
		assertEquals("", executor.getResult());
	}
}
