"""SQLite 迁移：notes.title 去唯一约束 + 业务表 seq 游标列。

幂等、迁移前备份 DB、失败时从备份恢复。
在应用启动时调用（notes 迁移在 create_all 前，seq 迁移在 create_all 后）。
"""
import logging
import shutil
import sqlite3
import time
from pathlib import Path

from sqlalchemy import inspect, text

from . import config

logger = logging.getLogger("home_cloud.migration")

# 需要 seq 游标列的业务表
_SEQ_TABLES = ["members", "notes", "bills", "reminders", "contracts", "certs", "welfare_cards", "property"]


def _backup_db(db_path, tag):
    """用 SQLite 官方 backup API 备份（含 WAL 未 checkpoint 帧，逻辑一致）。

    shutil.copy2 只复制主库文件，WAL 有未落盘帧时会备份出缺表/空表。
    """
    backup_dir = config.DATA_DIR / "backup"
    backup_dir.mkdir(parents=True, exist_ok=True)
    backup_path = backup_dir / f"home-cloud-{tag}-{int(time.time())}.db"
    src = sqlite3.connect(str(db_path))
    dst = sqlite3.connect(str(backup_path))
    try:
        with dst:
            src.backup(dst)
    finally:
        dst.close()
        src.close()
    return backup_path


def _restore_db(engine, db_path, backup_path):
    """从备份恢复：先 dispose 连接、清 WAL sidecar，再覆盖主库。

    只覆盖主库而 -wal/-shm 还在的话，回放会把失败迁移的中间态（如 notes_new）带回。
    """
    engine.dispose()
    for suffix in ("-wal", "-shm"):
        sidecar = Path(str(db_path) + suffix)
        if sidecar.exists():
            sidecar.unlink()
    shutil.copy2(str(backup_path), str(db_path))
    logger.info("已从备份恢复 DB：%s", backup_path)


def _cleanup_notes_new(engine):
    """清理上次迁移失败的残留 notes_new 表（续做或丢弃，带行数保护）。"""
    tables = set(inspect(engine).get_table_names())
    if "notes_new" not in tables:
        return
    with engine.begin() as conn:
        if "notes" not in tables:
            # notes 缺失：上次 DROP 后 RENAME 失败，用 notes_new 续做
            conn.execute(text("ALTER TABLE notes_new RENAME TO notes"))
            logger.warning("检测到残留 notes_new（notes 缺失），已 RENAME 续做")
        else:
            notes_count = conn.execute(text("SELECT COUNT(*) FROM notes")).scalar()
            new_count = conn.execute(text("SELECT COUNT(*) FROM notes_new")).scalar()
            if notes_count >= new_count:
                # notes 是完整主数据，notes_new 是残留
                conn.execute(text("DROP TABLE notes_new"))
                logger.warning("检测到残留 notes_new，已清理（notes %d >= notes_new %d）",
                               notes_count, new_count)
            else:
                # notes 不完整（空/少于 notes_new），保留数据更多的一方：用 notes_new 续做
                conn.execute(text("DROP TABLE notes"))
                conn.execute(text("ALTER TABLE notes_new RENAME TO notes"))
                logger.warning("检测到 notes 不完整（%d < notes_new %d），用 notes_new 续做",
                               notes_count, new_count)


def _rebuild_notes(conn, before_count, before_ids):
    """重建 notes 表（title 去唯一 + 加 seq 列）。

    采用「建 notes_new → 拷贝 → 校验 → 替换」顺序：校验失败发生在 DROP 之前，
    此时原 notes 表完好；最后一步 DROP+RENAME 前数据已确认一致。
    """
    conn.execute(text("""
        CREATE TABLE notes_new (
            id VARCHAR(36) NOT NULL PRIMARY KEY,
            client_id VARCHAR,
            updated_at INTEGER NOT NULL,
            deleted_at INTEGER,
            seq INTEGER NOT NULL DEFAULT 0,
            title VARCHAR NOT NULL DEFAULT '',
            body TEXT,
            author VARCHAR,
            time VARCHAR,
            attachments JSON,
            blocks JSON
        )
    """))
    conn.execute(text("""
        INSERT INTO notes_new (id, client_id, updated_at, deleted_at, seq, title, body, author, time, attachments, blocks)
        SELECT id, client_id, updated_at, deleted_at, 0, title, body, author, time, attachments, blocks
        FROM notes
    """))
    after_count = conn.execute(text("SELECT COUNT(*) FROM notes_new")).scalar()
    after_ids = set(conn.execute(text("SELECT id FROM notes_new")).scalars())
    if after_count != before_count or after_ids != before_ids:
        raise RuntimeError(f"notes 迁移数据不一致：行数 {before_count}→{after_count}")
    # 校验通过后替换
    conn.execute(text("DROP TABLE notes"))
    conn.execute(text("ALTER TABLE notes_new RENAME TO notes"))
    conn.execute(text("CREATE INDEX ix_notes_client_id ON notes (client_id)"))
    conn.execute(text("CREATE INDEX ix_notes_updated_at ON notes (updated_at)"))
    conn.execute(text("CREATE INDEX ix_notes_deleted_at ON notes (deleted_at)"))
    conn.execute(text("CREATE INDEX ix_notes_title ON notes (title)"))
    conn.execute(text("CREATE INDEX ix_notes_seq ON notes (seq)"))


def migrate_notes_title_unique(engine, db_path=None) -> bool:
    """去掉 notes.title 的唯一约束（幂等、迁移前备份、失败从备份恢复）。

    返回 True=执行了迁移，False=无需迁移（空库/已迁移）。
    """
    if db_path is None:
        db_path = config.DB_PATH
    # 清理上次失败残留（WAL 回放可能把 notes_new 带回来）
    _cleanup_notes_new(engine)
    insp = inspect(engine)
    if "notes" not in insp.get_table_names():
        return False  # 空库：create_all 会直接建新表（title 已非唯一）

    with engine.connect() as conn:
        rows = conn.execute(text("PRAGMA index_list('notes')")).fetchall()
        has_unique_title = False
        for row in rows:
            # row = (seq, name, unique, origin, partial)
            if row[2] == 1:  # unique=1
                idx_name = row[1]
                cols = conn.execute(text(f"PRAGMA index_info('{idx_name}')")).fetchall()
                if "title" in [c[2] for c in cols]:
                    has_unique_title = True
                    break
        if not has_unique_title:
            return False  # 已迁移，幂等跳过
        before_count = conn.execute(text("SELECT COUNT(*) FROM notes")).scalar()
        before_ids = set(conn.execute(text("SELECT id FROM notes")).scalars())

    backup_path = _backup_db(db_path, "pre-notes-migration")
    logger.info("notes 迁移前已备份 DB：%s", backup_path)

    try:
        with engine.begin() as conn:
            _rebuild_notes(conn, before_count, before_ids)
    except Exception as e:
        logger.error("notes 迁移失败，尝试从备份恢复：%s", e)
        try:
            _restore_db(engine, db_path, backup_path)
        except Exception as restore_err:
            logger.error("从备份恢复失败：%s", restore_err)
        raise RuntimeError(f"notes 迁移失败（已尝试从备份 {backup_path} 恢复）：{e}")

    logger.info("notes 迁移完成：title 去唯一，行数 %d 不变", before_count)
    return True


def migrate_seq_columns(engine, db_path=None) -> int:
    """为业务表补 seq 列（幂等 ALTER）+ 为 seq=0 存量记录 backfill 服务端游标。

    返回 backfill 的记录数。
    """
    if db_path is None:
        db_path = config.DB_PATH
    insp = inspect(engine)

    # 1. ALTER 加 seq 列（幂等）
    for t in _SEQ_TABLES:
        if t not in insp.get_table_names():
            continue
        cols = [c["name"] for c in insp.get_columns(t)]
        if "seq" not in cols:
            with engine.begin() as conn:
                conn.execute(text(f"ALTER TABLE {t} ADD COLUMN seq INTEGER NOT NULL DEFAULT 0"))

    # 2. backfill seq=0 的存量记录（用 sync_seq 表分配单调序号）
    backfilled = 0
    with engine.begin() as conn:
        for t in _SEQ_TABLES:
            if t not in insp.get_table_names():
                continue
            rows = conn.execute(text(f"SELECT id FROM {t} WHERE seq = 0 ORDER BY updated_at")).fetchall()
            for (rid,) in rows:
                conn.execute(text("INSERT INTO sync_seq DEFAULT VALUES"))
                new_seq = conn.execute(text("SELECT last_insert_rowid()")).scalar()
                conn.execute(text(f"UPDATE {t} SET seq = :s WHERE id = :i"), {"s": new_seq, "i": rid})
                backfilled += 1

    if backfilled:
        logger.info("seq backfill：为 %d 条存量记录补服务端游标", backfilled)
    return backfilled
