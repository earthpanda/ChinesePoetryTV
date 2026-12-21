PRAGMA foreign_keys = ON;
PRAGMA user_version = 2;

CREATE TABLE works (
    id TEXT NOT NULL PRIMARY KEY,
    title TEXT NOT NULL,
    author TEXT NOT NULL,
    body TEXT NOT NULL,
    review_status TEXT NOT NULL,
    source_json TEXT NOT NULL
);
CREATE INDEX index_works_author ON works(author);
CREATE INDEX index_works_title ON works(title);

CREATE TABLE categories (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    display_order INTEGER NOT NULL
);
CREATE INDEX index_categories_kind_display_order ON categories(kind, display_order);

CREATE TABLE work_categories (
    work_id TEXT NOT NULL,
    category_id TEXT NOT NULL,
    display_order INTEGER NOT NULL,
    PRIMARY KEY(work_id, category_id),
    FOREIGN KEY(work_id) REFERENCES works(id) ON DELETE CASCADE,
    FOREIGN KEY(category_id) REFERENCES categories(id) ON DELETE CASCADE
);
CREATE INDEX index_work_categories_category_id_display_order ON work_categories(category_id, display_order);

CREATE TABLE dataset_metadata (
    key TEXT NOT NULL PRIMARY KEY,
    value TEXT NOT NULL
);

CREATE TABLE game_questions (
    id TEXT NOT NULL PRIMARY KEY,
    category_id TEXT NOT NULL,
    work_id TEXT NOT NULL,
    prompt TEXT NOT NULL,
    answer TEXT NOT NULL,
    choices_json TEXT NOT NULL,
    explanation TEXT NOT NULL,
    FOREIGN KEY(category_id) REFERENCES categories(id) ON DELETE CASCADE,
    FOREIGN KEY(work_id) REFERENCES works(id) ON DELETE CASCADE
);
CREATE INDEX index_game_questions_category_id ON game_questions(category_id);
CREATE INDEX index_game_questions_work_id ON game_questions(work_id);
