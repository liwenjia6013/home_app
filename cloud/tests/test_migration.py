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


def test_migration_failure_recovers_from_backup(tmp_path, monkeypatch):
    """P1-4：迁移中途失败时从备份恢复，数据不丢。"""
    import pytest
    from app import migration

    engine, db_file = _old_schema_engine(tmp_path)

    # 注入失败：重建逻辑中途抛异常
    def boom(*args, **kwargs):
        raise RuntimeError("模拟迁移中途失败")

    monkeypatch.setattr(migration, "_rebuild_notes", boom)

    with pytest.raises(RuntimeError):
        migration.migrate_notes_title_unique(engine, db_path=db_file)

    # 从备份恢复后，新连接读到原数据（2 条、id 不变）
    engine2 = create_engine(f"sqlite:///{db_file}")
    with engine2.connect() as conn:
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 2
        assert set(conn.execute(text("SELECT id FROM notes")).scalars()) == {"id1", "id2"}
    engine2.dispose()


def test_migrate_seq_columns_backfills(tmp_path):
    """migrate_seq_columns：旧表加 seq 列 + 存量记录 backfill 单调游标（幂等）。"""
    from app.migration import migrate_seq_columns

    db_file = tmp_path / "seq.db"
    engine = create_engine(f"sqlite:///{db_file}")
    # 建旧表（无 seq 列）+ sync_seq 表
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE members (id VARCHAR PRIMARY KEY, updated_at INTEGER NOT NULL)"))
        conn.execute(text("INSERT INTO members VALUES ('id1', 100)"))
        conn.execute(text("INSERT INTO members VALUES ('id2', 200)"))
        conn.execute(text("CREATE TABLE sync_seq (id INTEGER PRIMARY KEY AUTOINCREMENT)"))

    n = migrate_seq_columns(engine, db_path=db_file)
    assert n == 2  # 两条存量记录 backfill
    with engine.connect() as conn:
        seqs = [r[0] for r in conn.execute(text("SELECT seq FROM members ORDER BY seq")).fetchall()]
        assert seqs[0] > 0 and seqs[1] > seqs[0]  # 单调递增

    # 幂等：再跑 backfill=0
    assert migrate_seq_columns(engine, db_path=db_file) == 0
    engine.dispose()


def test_migration_failure_recovers_wal(tmp_path, monkeypatch):
    """P1：WAL 引擎下迁移失败，从备份恢复数据不丢（含 -wal 未 checkpoint 帧）。"""
    import pytest
    from app import migration

    engine, db_file = _old_schema_engine(tmp_path)
    # 切 WAL 并产生未 checkpoint 帧
    with engine.begin() as conn:
        conn.execute(text("PRAGMA journal_mode=WAL"))
        conn.execute(text("UPDATE notes SET title = '笔记A改' WHERE id = 'id1'"))

    def boom(*args, **kwargs):
        raise RuntimeError("模拟迁移中途失败")

    monkeypatch.setattr(migration, "_rebuild_notes", boom)

    with pytest.raises(RuntimeError):
        migration.migrate_notes_title_unique(engine, db_path=db_file)

    # 从备份恢复（sqlite3 backup 含 WAL 帧），新连接读到完整数据
    engine2 = create_engine(f"sqlite:///{db_file}")
    with engine2.connect() as conn:
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 2
        assert set(conn.execute(text("SELECT id FROM notes")).scalars()) == {"id1", "id2"}
        titles = dict(conn.execute(text("SELECT id, title FROM notes")).fetchall())
        assert titles["id1"] == "笔记A改"  # WAL 帧里的更新被备份并恢复
    engine2.dispose()
    engine.dispose()


def test_cleanup_notes_new_residue(tmp_path):
    """P1：启动检测残留 notes_new 表并清理（notes 完整时丢弃 notes_new）。"""
    from app.migration import _cleanup_notes_new

    db_file = tmp_path / "residue.db"
    engine = create_engine(f"sqlite:///{db_file}")
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE notes (id VARCHAR PRIMARY KEY, title VARCHAR)"))
        conn.execute(text("CREATE TABLE notes_new (id VARCHAR PRIMARY KEY, title VARCHAR)"))
        conn.execute(text("INSERT INTO notes VALUES ('id1', '主表')"))
    _cleanup_notes_new(engine)
    with engine.connect() as conn:
        tables = set(conn.execute(text("SELECT name FROM sqlite_master WHERE type='table'")).scalars())
        assert "notes" in tables and "notes_new" not in tables
    engine.dispose()


def test_cleanup_notes_new_rename_when_notes_missing(tmp_path):
    """P2-2：notes 缺失时，notes_new RENAME 续做，数据保留。"""
    from app.migration import _cleanup_notes_new

    db_file = tmp_path / "rename.db"
    engine = create_engine(f"sqlite:///{db_file}")
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE notes_new (id VARCHAR PRIMARY KEY, title VARCHAR)"))
        conn.execute(text("INSERT INTO notes_new VALUES ('id1', '数据')"))
    _cleanup_notes_new(engine)
    with engine.connect() as conn:
        tables = set(conn.execute(text("SELECT name FROM sqlite_master WHERE type='table'")).scalars())
        assert "notes" in tables and "notes_new" not in tables
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 1
    engine.dispose()


def test_cleanup_notes_new_keeps_new_when_notes_fewer(tmp_path):
    """P2-1：notes 行数少于 notes_new 时，不丢 notes_new 数据（行数保护）。"""
    from app.migration import _cleanup_notes_new

    db_file = tmp_path / "fewer.db"
    engine = create_engine(f"sqlite:///{db_file}")
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE notes (id VARCHAR PRIMARY KEY, title VARCHAR)"))
        conn.execute(text("CREATE TABLE notes_new (id VARCHAR PRIMARY KEY, title VARCHAR)"))
        # notes 空、notes_new 2 条
        conn.execute(text("INSERT INTO notes_new VALUES ('id1', 'A')"))
        conn.execute(text("INSERT INTO notes_new VALUES ('id2', 'B')"))
    _cleanup_notes_new(engine)
    with engine.connect() as conn:
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 2  # 数据不丢
        assert set(conn.execute(text("SELECT id FROM notes")).scalars()) == {"id1", "id2"}
    engine.dispose()


def test_restore_db_cleans_sidecar(tmp_path):
    """P2-2：_restore_db 清 WAL sidecar 并从备份恢复数据。"""
    from pathlib import Path
    from app.migration import _backup_db, _restore_db

    db_file = tmp_path / "restore.db"
    engine = create_engine(f"sqlite:///{db_file}")
    with engine.begin() as conn:
        conn.execute(text("PRAGMA journal_mode=WAL"))
        conn.execute(text("CREATE TABLE notes (id VARCHAR PRIMARY KEY, title VARCHAR)"))
        conn.execute(text("INSERT INTO notes VALUES ('id1', 'A')"))
    backup = _backup_db(db_file, "test")
    # 产生 WAL 帧（sidecar 存在）
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO notes VALUES ('id2', 'B')"))
    assert Path(str(db_file) + "-wal").exists()

    _restore_db(engine, db_file, backup)
    # sidecar 已清、数据回到备份（只有 id1）
    assert not Path(str(db_file) + "-wal").exists()
    assert not Path(str(db_file) + "-shm").exists()
    engine2 = create_engine(f"sqlite:///{db_file}")
    with engine2.connect() as conn:
        assert conn.execute(text("SELECT COUNT(*) FROM notes")).scalar() == 1
        assert conn.execute(text("SELECT id FROM notes")).scalar() == "id1"
    engine2.dispose()
    engine.dispose()
