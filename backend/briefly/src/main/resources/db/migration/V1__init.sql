CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE teams (
                       id BIGSERIAL PRIMARY KEY,
                       name VARCHAR(100) NOT NULL,
                       created_at TIMESTAMP DEFAULT now()
);

CREATE TABLE users (
                       id BIGSERIAL PRIMARY KEY,
                       email VARCHAR(255) UNIQUE NOT NULL,
                       password_hash VARCHAR(255) NOT NULL,
                       team_id BIGINT REFERENCES teams(id),
                       role VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
                       created_at TIMESTAMP DEFAULT now()
);