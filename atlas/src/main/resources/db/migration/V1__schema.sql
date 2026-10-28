CREATE TABLE article (
                         page_id            BIGINT        PRIMARY KEY,
                         title              VARCHAR(255)  NOT NULL UNIQUE,
                         is_disambiguation  BOOLEAN       NOT NULL DEFAULT FALSE,
                         description        VARCHAR(500),
                         extract            TEXT,
                         thumbnail_url      VARCHAR(1000),
                         wikipedia_url      VARCHAR(1000),
                         last_modified_at   TIMESTAMPTZ,
                         links_fetched_at   TIMESTAMPTZ,
                         summary_fetched_at TIMESTAMPTZ,
                         created_at         TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE link (
                      source_page_id BIGINT NOT NULL REFERENCES article(page_id) ON DELETE CASCADE,
                      target_page_id BIGINT NOT NULL REFERENCES article(page_id) ON DELETE CASCADE,
                      PRIMARY KEY (source_page_id, target_page_id),
                      CHECK (source_page_id <> target_page_id)
);

CREATE INDEX idx_link_target ON link(target_page_id);

CREATE TABLE redirect (
                          from_title VARCHAR(255) PRIMARY KEY,
                          to_page_id BIGINT       NOT NULL REFERENCES article(page_id) ON DELETE CASCADE,
                          fetched_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);