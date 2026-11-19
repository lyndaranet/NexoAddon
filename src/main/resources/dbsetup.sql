CREATE SCHEMA IF NOT EXISTS nexoaddon;

CREATE TABLE IF NOT EXISTS nexoaddon.mob_capture_balls
(
    id          VARCHAR(36)  NOT NULL PRIMARY KEY,
    profile     VARCHAR(128) NOT NULL,
    generation  INT          NOT NULL,
    remaining   INT          NOT NULL,
    maximum     INT          NOT NULL,
    on_empty    VARCHAR(16)  NOT NULL,
    bound_owner VARCHAR(36),
    capture_id  VARCHAR(36),
    next_use    BIGINT       NOT NULL
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS nexoaddon.mob_captures
(
    id           VARCHAR(36)  NOT NULL PRIMARY KEY,
    source_uuid  VARCHAR(36)  NOT NULL UNIQUE,
    ball_id      VARCHAR(36)  NOT NULL,
    generation   INT          NOT NULL,
    owner_uuid   VARCHAR(36)  NOT NULL,
    source_server VARCHAR(128) NOT NULL,
    source_world VARCHAR(128) NOT NULL,
    source_x     INT          NOT NULL,
    source_z     INT          NOT NULL,
    state        VARCHAR(16)  NOT NULL,
    operation_id VARCHAR(36),
    payload      MEDIUMBLOB   NOT NULL,
    UNIQUE (ball_id, generation)
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS nexoaddon.mob_capture_attempts
(
    id            VARCHAR(36)  NOT NULL PRIMARY KEY,
    capture_id    VARCHAR(36)  NOT NULL,
    target_uuid   VARCHAR(36)  NOT NULL UNIQUE,
    target_server VARCHAR(128) NOT NULL,
    target_world  VARCHAR(128) NOT NULL,
    target_x      INT          NOT NULL,
    target_z      INT          NOT NULL,
    state         VARCHAR(16)  NOT NULL
) ENGINE = InnoDB;
