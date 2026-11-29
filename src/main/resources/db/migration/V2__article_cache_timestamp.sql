ALTER TABLE article
    ADD COLUMN article_fetched_at TIMESTAMPTZ;

UPDATE article
SET article_fetched_at = created_at;

ALTER TABLE article
    ALTER COLUMN article_fetched_at SET DEFAULT now(),
    ALTER COLUMN article_fetched_at SET NOT NULL;
