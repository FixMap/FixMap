ALTER TABLE report ADD (reporter_id NUMBER(19));

CREATE TABLE web_push_subscription (
  id           VARCHAR2(64 CHAR)   NOT NULL,
  account_id   NUMBER(19)          NOT NULL,
  administrator NUMBER(1)          NOT NULL,
  endpoint     VARCHAR2(2048 CHAR) NOT NULL,
  p256dh       VARCHAR2(90 CHAR)   NOT NULL,
  auth_secret  VARCHAR2(24 CHAR)   NOT NULL,
  CONSTRAINT pk_web_push_subscription PRIMARY KEY (id)
);
CREATE INDEX ix_web_push_account ON web_push_subscription (account_id);
