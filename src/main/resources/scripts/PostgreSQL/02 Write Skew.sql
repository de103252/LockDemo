-- PostgreSQL: write skew, the "doctor on call" scenario.
--
-- Connect both panels to the same database with the same user.
-- This script is self-contained, it does not need "00 Setup.sql".
--
-- The hospital rule: at least one doctor must be on call.
-- Alice and Bob are both on call. Both feel sick and ask to go off call.
-- Each transaction checks the rule, sees that the other doctor is still on call,
-- and updates only its own row. The two transactions write different rows, so
-- there is no write/write conflict and nobody waits. Together they break the rule.
--
-- PostgreSQL does not prevent this at Read committed or at Repeatable read
-- (snapshot isolation). Set the isolation level of both panels in the GUI
-- before the first statement of a run, and roll back or commit first.

-- 0. Setup. Run once on either side. It can be run again.
DROP TABLE IF EXISTS doctor;

CREATE TABLE doctor(
      name    VARCHAR(20) PRIMARY KEY
    , on_call BOOLEAN     NOT NULL
);

INSERT INTO doctor(name, on_call) VALUES ('Alice', TRUE), ('Bob', TRUE);

COMMIT;

-- 1. Write skew. Set both panels to Repeatable read (or Read committed).
-- Execute the steps in the order 1 to 6. Nobody waits, and both commits succeed.
/* 1 L */ SELECT COUNT(*) AS on_call FROM doctor WHERE on_call;
/* 2 R */ SELECT COUNT(*) AS on_call FROM doctor WHERE on_call;
/* 3 L */ UPDATE doctor SET on_call = FALSE WHERE name = 'Alice';
/* 4 R */ UPDATE doctor SET on_call = FALSE WHERE name = 'Bob';
/* 5 L */ COMMIT;
/* 6 R */ COMMIT;

-- Nobody is on call now: the rule is broken, although each transaction kept it.
SELECT * FROM doctor;

-- Put both doctors back on call for the next run.
UPDATE doctor SET on_call = TRUE;
COMMIT;

-- 2. Fix 1: Serializable. Set both panels to Serializable and repeat the steps
-- of 1. PostgreSQL (SSI) detects the dangerous pattern of reads and writes, and
-- aborts one transaction with SQLSTATE 40001 (serialization failure), at the
-- latest at COMMIT. Roll that transaction back and run it again: it now sees that
-- the other doctor is off call, so it must stay on call.
/* 1 L */ SELECT COUNT(*) AS on_call FROM doctor WHERE on_call;
/* 2 R */ SELECT COUNT(*) AS on_call FROM doctor WHERE on_call;
/* 3 L */ UPDATE doctor SET on_call = FALSE WHERE name = 'Alice';
/* 4 R */ UPDATE doctor SET on_call = FALSE WHERE name = 'Bob';
/* 5 L */ COMMIT;
/* 6 R */ COMMIT;

SELECT * FROM doctor;

UPDATE doctor SET on_call = TRUE;
COMMIT;

-- 3. Fix 2: lock what you read. Works at Read committed and Repeatable read.
-- SELECT ... FOR UPDATE locks the rows of both doctors, so the second
-- transaction waits at its SELECT until the first one ends.
-- Under Repeatable read, the waiting transaction then fails with SQLSTATE 40001
-- (could not serialize access due to concurrent update). At Read committed,
-- it continues and sees that the other doctor is already off call.
/* 1 L */ SELECT name FROM doctor WHERE on_call FOR UPDATE;
/* 2 R */ SELECT name FROM doctor WHERE on_call FOR UPDATE;
/* 3 L */ UPDATE doctor SET on_call = FALSE WHERE name = 'Alice';
/* 4 L */ COMMIT;
/* 5 R */ ROLLBACK;

SELECT * FROM doctor;

UPDATE doctor SET on_call = TRUE;
COMMIT;
