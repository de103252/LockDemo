-- PostgreSQL setup: same HR sample tables as "Scripts/Derby/00 Setup.sql".
--
-- PostgreSQL needs a server and its JDBC driver (see the user's guide).
-- Connect both panels to the same database, with the same user, using the
-- PostgreSQL entry of the URL list.
-- Run this script once on either side. It can be run again: the tables
-- are dropped first, because a PostgreSQL database is not lost when LockDemo ends.

DROP TABLE IF EXISTS emp;
DROP TABLE IF EXISTS dept;

CREATE TABLE dept(
      did    DECIMAL(4)  CONSTRAINT dept_id_pk   PRIMARY KEY
    , name   VARCHAR(30) NOT NULL
);

CREATE TABLE emp(
      eid    DECIMAL(6)    CONSTRAINT  emp_emp_id_pk
                           PRIMARY KEY
    , name   VARCHAR(25)   NOT NULL
    , salary DECIMAL(9, 2) NOT NULL
                           CONSTRAINT emp_sal_positive
                           CHECK (SALARY >= 0)
    , did    DECIMAL(4)    CONSTRAINT emp_dept_fk
                           REFERENCES dept
);

INSERT INTO dept(did, name) VALUES
  ( 30, 'Purchasing')
, ( 50, 'Shipping')
, ( 60, 'IT')
, ( 90, 'Executive')
, ( 100, 'Finance')
;

INSERT INTO emp(eid, name, salary, did)
VALUES
  ( 100, 'King',       24000,  90)
, ( 101, 'Kochhar',    17000,  90)
, ( 103, 'Hunold',      9000,  60)
, ( 104, 'Ernst',       6000,  60)
, ( 108, 'Greenberg',  12008, 100)
, ( 114, 'Raphaely',   11000,  30)
, ( 120, 'Weiss',       8000,  50)
;

COMMIT;
