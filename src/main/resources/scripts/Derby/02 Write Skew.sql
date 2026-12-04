-- Derby: write skew, the "doctor on call" scenario.
--
-- Connect both panels to the same Derby database.
-- This script is self-contained, it does not need "00 Setup.sql".
--
-- The hospital rule: at least one doctor must be on call.
-- Alice and Bob are both on call. Both feel sick and ask to go off call.
-- Each transaction checks the rule, sees that the other doctor is still on call,
-- and updates only its own row. The two transactions write different rows, so
-- there is no write/write conflict. Together they break the rule.
--
-- Derby locks readers. Whether write skew happens depends on how long the
-- read locks are held, so set the isolation level of both panels in the GUI
-- before the first statement of a run, and roll back or commit first.

-- 0. Setup. Run once on either side. Derby has no DROP TABLE IF EXISTS:
-- to run it again, run DROP TABLE doctor first.
CREATE TABLE doctor(
      name    VARCHAR(20) PRIMARY KEY
    , on_call BOOLEAN     NOT NULL
);

INSERT INTO doctor(name, on_call) VALUES ('Alice', TRUE), ('Bob', TRUE);

COMMIT;

-- 1. Write skew at Read committed (CS). Set both panels to Read committed.
-- The read locks are released at the end of the SELECT, so nobody waits
-- and both commits succeed. Execute the steps in the order 1 to 6.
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

-- 2. No write skew at Serializable (RR). Set both panels to Serializable and
-- repeat the steps of 1. Both SELECTs keep their shared locks until the end
-- of the transaction. Step 3 waits for the lock of the right transaction,
-- step 4 waits for the lock of the left one: a deadlock. Derby detects it after
-- about 20 seconds (derby.locks.deadlockTimeout) and aborts one of the two
-- statements (SQLSTATE 40001); roll that transaction back and run it again.
-- It now sees that the other doctor is off call, so it must stay on call.
/* 1 L */ SELECT COUNT(*) AS on_call FROM doctor WHERE on_call;
/* 2 R */ SELECT COUNT(*) AS on_call FROM doctor WHERE on_call;
/* 3 L */ UPDATE doctor SET on_call = FALSE WHERE name = 'Alice';
/* 4 R */ UPDATE doctor SET on_call = FALSE WHERE name = 'Bob';
/* 5 L */ COMMIT;
/* 6 R */ COMMIT;

SELECT * FROM doctor;

UPDATE doctor SET on_call = TRUE;
COMMIT;

-- 3. Fix at Read committed: lock what you read, with an update lock.
-- Set both panels to Read committed. FOR UPDATE makes the second transaction
-- wait at its SELECT, so there is no deadlock, and it then sees the committed
-- state: only Bob is on call, so Bob must stay.
/* 1 L */ SELECT name FROM doctor WHERE on_call FOR UPDATE;
/* 2 R */ SELECT name FROM doctor WHERE on_call FOR UPDATE;
/* 3 L */ UPDATE doctor SET on_call = FALSE WHERE name = 'Alice';
/* 4 L */ COMMIT;
/* 5 R */ ROLLBACK;

SELECT * FROM doctor;

UPDATE doctor SET on_call = TRUE;
COMMIT;
