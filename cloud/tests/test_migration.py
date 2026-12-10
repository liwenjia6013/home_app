"""SQLite 迁移测试：notes.title 去唯一约束（幂等、数据保留、可重名）。"""
from sqlalchemy import create_engine, text

from app.migration import migrate_notes_title_unique


def _old_schema_engine(tmp_path):
    db_file = tmp_path / "old.db"
    engine = create_engine(f"sqlite:///{db_file}")
    with engine.begin() as conn:
        conn.execute(text("""
            CREATE TABLE notes (
                id VARCHAR(36) NOT NULL PRIMARY KEY,
                client_id VARCHAR,
                updated_at INTEGER NOT NULL,
                deleted_at INTEGER,
                title VARCHAR NOT NULL UNIQUE,
                body TEXT,
                author VARCHAR,
                time VARCHAR,
                attachments JSON,
                blocks JSON
            )
        """))
        conn.execute(text("INSERT INTO notes VALUES ('id1', '旧标题1', 100, NULL, '笔记A', 'body1', '', '', NULL, NULL)"))
        conn.execute(text("INSERT INTO notes VALUES ('id2', '旧标题2', 200, NULL, '笔记B', 'body2', '', '', NULL, NULL)"))
    return engine, db_file


def test_migration_removes_unique_and_keeps_data(tmp_path):
    engine, db_file = _old_schema_engine(tmp_path)
    assert migrate_notes_title_unique(engine, db_path=db_file) is True

    with engine.connect() as conn:
        # 无 title 唯一索引
        for row in conn.execute(text("PRAGMA index_list('notes')")).fetchall():
            if row[2] == 1:  # unique
                cols = conn.execute(text(f"PRAGMA index_info('{row[1]}')")).fetchall()
                assert "title" not in [c[2] for c in cols]
        # 数据保留：行数与 id 不变
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 2
        assert set(conn.execute(text("SELECT id FROM notes")).scalars()) == {"id1", "id2"}
        titles = dict(conn.execute(text("SELECT id, title FROM notes")).fetchall())
        assert titles["id1"] == "笔记A"
        assert titles["id2"] == "笔记B"


def test_migration_idempotent(tmp_path):
    engine, db_file = _old_schema_engine(tmp_path)
    assert migrate_notes_title_unique(engine, db_path=db_file) is True
    assert migrate_notes_title_unique(engine, db_path=db_file) is False  # 第二次跳过


def test_migration_allows_duplicate_title_after(tmp_path):
    engine, db_file = _old_schema_engine(tmp_path)
    migrate_notes_title_unique(engine, db_path=db_file)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, title) VALUES ('id3', 'uid3', 300, '笔记A')"))
    with engine.connect() as conn:
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 3


def test_migration_skips_empty_db(tmp_path):
    db_file = tmp_path / "empty.db"
    engine = create_engine(f"sqlite:///{db_file}")
    assert migrate_notes_title_unique(engine, db_path=db_file) is False  # 表不存在，跳过
