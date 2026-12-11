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


# ---- P1-3 存量 None 身份修复 / P2-5 client_id 唯一 / P1-1 90 天墓碑清理 ----

def test_migrate_none_identities_fixes_bad_client_ids(tmp_path):
    from app.database import Base
    from app.migration import migrate_none_identities
    import re

    db_file = tmp_path / "none.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO reminders (id, client_id, updated_at, seq, title) VALUES "
                          "('r1', 'None:交水费', 100, 0, '交水费')"))
        conn.execute(text("INSERT INTO reminders (id, client_id, updated_at, seq, title) VALUES "
                          "('r2', 'None', 100, 0, 'x')"))
        conn.execute(text("INSERT INTO reminders (id, client_id, updated_at, seq, title) VALUES "
                          "('r3', '', 100, 0, 'y')"))
        conn.execute(text("INSERT INTO reminders (id, client_id, updated_at, seq, title) VALUES "
                          "('r4', '7:正常', 100, 0, '正常')"))
        conn.execute(text("INSERT INTO contracts (id, client_id, updated_at, seq) VALUES ('c1', 'None', 100, 0)"))
        conn.execute(text("INSERT INTO certs (id, client_id, updated_at, seq) VALUES ('e1', 'None', 100, 0)"))

    fixed = migrate_none_identities(engine, db_path=str(db_file))
    assert fixed == 5  # r1,r2,r3,c1,e1

    with engine.connect() as conn:
        cids = dict(conn.execute(text("SELECT id, client_id FROM reminders")).fetchall())
        assert cids["r4"] == "7:正常"  # 正常身份不动
        for rid in ("r1", "r2", "r3"):
            assert re.fullmatch(r"[0-9a-f]{32}", cids[rid])
        assert re.fullmatch(r"[0-9a-f]{8}",
                            conn.execute(text("SELECT client_id FROM contracts WHERE id='c1'")).scalar())
        assert re.fullmatch(r"[0-9a-f]{8}",
                            conn.execute(text("SELECT client_id FROM certs WHERE id='e1'")).scalar())
    engine.dispose()


def test_migrate_client_id_unique_index(tmp_path):
    from app.database import Base
    from app.migration import migrate_client_id_unique

    db_file = tmp_path / "cidx.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    assert migrate_client_id_unique(engine) == 4  # notes/reminders/contracts/certs
    assert migrate_client_id_unique(engine) == 0  # 幂等
    with engine.connect() as conn:
        for t in ("notes", "reminders", "contracts", "certs"):
            names = [r[1] for r in conn.execute(text(f"PRAGMA index_list('{t}')")).fetchall()]
            assert f"ux_{t}_client_id" in names, t
    engine.dispose()


def test_migrate_client_id_unique_skips_on_dup(tmp_path):
    from app.database import Base
    from app.migration import migrate_client_id_unique

    db_file = tmp_path / "cdup.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, seq, title) VALUES ('n1', 'uid', 100, 0, 'a')"))
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, seq, title) VALUES ('n2', 'uid', 200, 0, 'b')"))
    # notes 有重复跳过，reminders/contracts/certs 仍建索引 → 返回 3
    assert migrate_client_id_unique(engine) == 3
    with engine.connect() as conn:
        names = [r[1] for r in conn.execute(text("PRAGMA index_list('notes')")).fetchall()]
    assert "ux_notes_client_id" not in names  # 重复未清理，不建索引
    engine.dispose()


def test_migrate_client_id_unique_logs_conflict_rows(tmp_path, caplog):
    """B1：遇存量重复时输出冲突行（row id + client_id hash 脱敏），不打印明文。"""
    import logging
    from app.database import Base
    from app.migration import migrate_client_id_unique

    db_file = tmp_path / "clog.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, seq, title) VALUES ('n1', 'secret-uid', 100, 0, 'a')"))
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, seq, title) VALUES ('n2', 'secret-uid', 200, 0, 'b')"))

    with caplog.at_level(logging.ERROR):
        migrate_client_id_unique(engine)
    msgs = [r.message for r in caplog.records]
    # 冲突行用 row id 输出、client_id 用 hash 脱敏
    assert any("n1" in m and "n2" in m and "client_id_hash" in m for m in msgs), msgs
    assert not any("secret-uid" in m for m in msgs), msgs  # 不打印明文 client_id
    engine.dispose()


def test_purge_expired_tombstones(tmp_path):
    from app.database import Base
    from app.migration import purge_expired_tombstones
    import time

    db_file = tmp_path / "purge.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    now = int(time.time() * 1000)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO members (id, client_id, updated_at, deleted_at, seq, name) "
                          "VALUES ('m1', '古', :now, :old, 0, '古')"),
                     {"now": now, "old": now - 91 * 86400 * 1000})
        conn.execute(text("INSERT INTO members (id, client_id, updated_at, deleted_at, seq, name) "
                          "VALUES ('m2', '新', :now, :recent, 0, '新')"),
                     {"now": now, "recent": now - 1000})
        conn.execute(text("INSERT INTO members (id, client_id, updated_at, deleted_at, seq, name) "
                          "VALUES ('m3', '活', :now, NULL, 0, '活')"),
                     {"now": now})

    removed = purge_expired_tombstones(engine, db_path=str(db_file))
    assert removed == 1  # 只有 91 天前的墓碑被清
    with engine.connect() as conn:
        names = set(conn.execute(text("SELECT name FROM members")).scalars())
    assert names == {"新", "活"}  # 近期墓碑与活动记录保留
    engine.dispose()


# ---- B1 / B2 / B4 ----

def test_migrate_client_id_unique_warns_on_dup(tmp_path):
    """B1：存量重复时登记 migration_warnings（表名+冲突组数），供 health 暴露。"""
    from app.database import Base
    from app import migration as M

    M._MIGRATION_WARNINGS.clear()
    db_file = tmp_path / "b1.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, seq, title) VALUES ('n1', 'dup', 100, 0, 'a')"))
        conn.execute(text("INSERT INTO notes (id, client_id, updated_at, seq, title) VALUES ('n2', 'dup', 200, 0, 'b')"))

    M.migrate_client_id_unique(engine)
    warnings = M.migration_warnings()
    assert any(w.get("table") == "notes" and w.get("conflict_groups") == 1 for w in warnings), warnings
    M._MIGRATION_WARNINGS.clear()
    engine.dispose()


def test_purge_backup_failure_skips(tmp_path, monkeypatch):
    """B2：备份失败不阻断，跳过清理 + 告警 + 记录待清理条数。"""
    import time
    from app.database import Base
    from app import migration as M

    M._MIGRATION_WARNINGS.clear()
    db_file = tmp_path / "purgefail.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)
    now = int(time.time() * 1000)
    with engine.begin() as conn:
        conn.execute(text("INSERT INTO members (id, client_id, updated_at, deleted_at, seq, name) "
                          "VALUES ('m1', '古', :now, :old, 0, '古')"),
                     {"now": now, "old": now - 91 * 86400 * 1000})

    def fake_backup(db_path, tag):
        raise RuntimeError("磁盘只读")
    monkeypatch.setattr(M, "_backup_db", fake_backup)

    removed = M.purge_expired_tombstones(engine, db_path=str(db_file))
    assert removed == 0  # 跳过清理，不抛异常
    warnings = M.migration_warnings()
    assert any(w.get("issue") == "墓碑清理备份失败，已跳过" and w.get("pending") == 1 for w in warnings), warnings
    # 墓碑仍在（未删）
    with engine.connect() as conn:
        assert conn.execute(text("SELECT COUNT(*) FROM members WHERE id='m1'")).scalar() == 1
    M._MIGRATION_WARNINGS.clear()
    engine.dispose()


def test_drop_redundant_client_id_indexes(tmp_path):
    """B4：删除四表冗余 ix_*_client_id 普通索引，保留 ux_*_client_id 唯一索引。"""
    from app.database import Base
    from app.migration import migrate_client_id_unique, drop_redundant_client_id_indexes

    db_file = tmp_path / "b4.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)          # 建 ix_*_client_id 普通索引
    migrate_client_id_unique(engine)          # 建 ux_*_client_id
    dropped = drop_redundant_client_id_indexes(engine)
    assert dropped == 4
    with engine.connect() as conn:
        for t in ("notes", "reminders", "contracts", "certs"):
            names = [r[1] for r in conn.execute(text(f"PRAGMA index_list('{t}')")).fetchall()]
            assert f"ix_{t}_client_id" not in names, t  # 普通索引已删
            assert f"ux_{t}_client_id" in names, t       # 唯一索引保留
    engine.dispose()


def test_drop_redundant_index_keeps_when_ux_missing(tmp_path, caplog):
    """B4 修复：ux_* 未建成时保留 ix_*，日志不称「已覆盖」。"""
    import logging
    from app.database import Base
    from app.migration import drop_redundant_client_id_indexes

    db_file = tmp_path / "b4keep.db"
    engine = create_engine(f"sqlite:///{db_file}")
    Base.metadata.create_all(engine)  # 只有 ix_*_client_id，无 ux_*

    with caplog.at_level(logging.WARNING):
        dropped = drop_redundant_client_id_indexes(engine)
    assert dropped == 0  # 不删
    with engine.connect() as conn:
        for t in ("notes", "reminders", "contracts", "certs"):
            names = [r[1] for r in conn.execute(text(f"PRAGMA index_list('{t}')")).fetchall()]
            assert f"ix_{t}_client_id" in names, t  # 普通索引保留
    msgs = [r.message for r in caplog.records]
    assert any("未建成" in m and "跳过删除" in m for m in msgs), msgs
    engine.dispose()


def test_migrate_members_medical_idempotent(tmp_path):
    """members 加 medical 列：迁移幂等、列存在。"""
    from app.migration import migrate_members_medical

    db_file = tmp_path / "med.db"
    engine = create_engine(f"sqlite:///{db_file}")
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE members (id VARCHAR PRIMARY KEY, updated_at INTEGER NOT NULL)"))

    assert migrate_members_medical(engine, db_path=db_file) is True
    with engine.connect() as conn:
        cols = [r[1] for r in conn.execute(text("PRAGMA table_info(members)")).fetchall()]
        assert "medical" in cols

    assert migrate_members_medical(engine, db_path=db_file) is False  # 幂等跳过
    engine.dispose()
