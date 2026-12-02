-- PostgreSQL locking demo.
--
-- Connect both panels to the same database with the same user.
-- Run "00 Setup.sql" first.
--
-- PostgreSQL uses MVCC, so readers do not block writers. Only table-level locks
-- appear in the lock display (the modes of pg_locks, mapped to IS, IX, U, S, SIX
-- and X; the PG_LOCK column shows the original mode). Row locks are stored in the
-- row itself and are not listed. A statement that waits for a row is shown as a
-- WAIT row (orange) on the table, and the table is highlighted red.
-- PostgreSQL has no WITH UR/CS/RS/RR clause, so set the isolation level in the GUI.
-- Read uncommitted behaves like Read committed.
-- The sessions wait until the lock is released, unless the URL sets lock_timeout.

-- 1. No dirty read, not even at Read uncommitted.
/* L */ UPDATE emp SET salary = salary + 200 WHERE eid = 103;
/* R */ SELECT salary FROM emp WHERE eid = 103;
/* L */ ROLLBACK;
/* R */ ROLLBACK;

-- 2. Write/write conflict: the right side waits until the left side ends.
/* L */ UPDATE emp SET salary = salary + 200 WHERE eid = 103;
/* R */ UPDATE emp SET salary = salary + 300 WHERE eid = 103;
/* L */ COMMIT;
/* R */ COMMIT;

-- 3. Deadlock: PostgreSQL detects it after one second (deadlock_timeout)
-- and aborts one of the two statements.
/* 1 L */ UPDATE emp  SET salary = salary * 1.1 WHERE eid = 103;
/* 2 R */ UPDATE dept SET name = 'Handling' WHERE did = 50;
/* 3 L */ UPDATE dept SET name = 'Handling 2' WHERE did = 50;
/* 4 R */ UPDATE emp  SET salary = salary * 1.1 WHERE eid = 103;

-- 4. Explicit row locks. FOR UPDATE makes a reader wait like a writer,
-- NOWAIT and SKIP LOCKED do not wait.
/* L */ SELECT * FROM emp WHERE eid = 103 FOR UPDATE;
/* R */ SELECT * FROM emp WHERE eid = 103 FOR UPDATE NOWAIT;
/* R */ ROLLBACK;
/* R */ SELECT * FROM emp WHERE did = 60 FOR UPDATE SKIP LOCKED;
/* L */ ROLLBACK;
/* R */ ROLLBACK;

-- 5. Table lock: LOCK TABLE is listed with its mode, a waiting request as WAIT.
/* L */ UPDATE emp SET salary = salary + 1 WHERE eid = 103;
/* R */ LOCK TABLE emp IN SHARE MODE;
/* L */ COMMIT;
/* R */ ROLLBACK;
