"""SQLite 迁移：notes.title 去唯一约束 + 业务表 seq 游标列。

幂等、迁移前备份 DB、失败时从备份恢复。
在应用启动时调用（notes 迁移在 create_all 前，seq 迁移在 create_all 后）。
"""
import hashlib
import logging
import shutil
import sqlite3
import time
from pathlib import Path

from sqlalchemy import inspect, text

from . import config

logger = logging.getLogger("home_cloud.migration")

# 启动迁移产生的告警（供 /api/health 暴露，B1/B2）
_MIGRATION_WARNINGS = []


def migration_warnings() -> list:
    """返回启动迁移告警（只读，供 health 端点）。"""
    return list(_MIGRATION_WARNINGS)


def _warn(issue: str, **fields):
    _MIGRATION_WARNINGS.append({"issue": issue, **fields})


def _cid_hash(cid) -> str:
    """client_id 脱敏摘要（日志用，不落业务明文，B1）。"""
    if not cid:
        return ""
    return hashlib.sha1(str(cid).encode("utf-8")).hexdigest()[:12]


def setup_migration_logging():
    """给 home_cloud.migration 配 INFO 文件 handler，迁移日志落盘（B3）。"""
    logger.setLevel(logging.INFO)
    if any(isinstance(h, logging.FileHandler) for h in logger.handlers):
        return
    log_path = config.DATA_DIR / "migration.log"
    fh = logging.FileHandler(log_path, encoding="utf-8")
    fh.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s %(message)s"))
    logger.addHandler(fh)
    logger.propagate = False  # 落盘即可，避免与 uvicorn 重复
    logger.info("迁移日志 handler 已初始化：%s", log_path)

# 需要 seq 游标列的业务表
_SEQ_TABLES = ["members", "notes", "bills", "reminders", "contracts", "certs", "welfare_cards", "property"]

# 有 deleted_at 墓碑语义的业务表（90 天清理 + client_id 唯一约束）
_TOMBSTONE_TABLES = ["members", "notes", "bills", "reminders", "contracts", "certs", "welfare_cards"]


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


def migrate_none_identities(engine, db_path=None) -> int:
    """修复 P1-3 存量：client_id 为 None/""/"None"/"None:…" 的提醒与证件，补稳定身份。

    返回修复条数（不改 seq，避免触发全量重同步）。
    执行前备份 DB，并日志列出将被修改的行（P2-F）。
    """
    import uuid as _uuid

    if db_path is None:
        db_path = config.DB_PATH
    # 先 SELECT 出将修改的行
    pending = []
    with engine.connect() as conn:
        rows = conn.execute(text(
            "SELECT id, client_id FROM reminders "
            "WHERE client_id IS NULL OR client_id = '' OR client_id = 'None' OR client_id LIKE 'None:%'"
        )).fetchall()
        for rid, cid in rows:
            pending.append(("reminders", rid, cid))
        for t in ("contracts", "certs"):
            rows = conn.execute(text(
                f"SELECT id, client_id FROM {t} "
                "WHERE client_id IS NULL OR client_id = '' OR client_id = 'None'"
            )).fetchall()
            for rid, cid in rows:
                pending.append((t, rid, cid))
    if not pending:
        return 0
    backup_path = _backup_db(db_path, "pre-none-identity")
    for t, rid, cid in pending:
        logger.info("None 身份修复将改：%s id=%s old_client_id_hash=%s", t, rid, _cid_hash(cid))
    fixed = 0
    with engine.begin() as conn:
        for t, rid, _cid in pending:
            if t == "reminders":
                conn.execute(text("UPDATE reminders SET client_id = :c WHERE id = :i"),
                             {"c": _uuid.uuid4().hex, "i": rid})
            else:
                conn.execute(text(f"UPDATE {t} SET client_id = :c WHERE id = :i"),
                             {"c": _uuid.uuid4().hex[:8], "i": rid})
            fixed += 1
    if fixed:
        logger.info("P1-3 存量 None 身份修复：%d 条（备份 %s）", fixed, backup_path)
    return fixed


# client_id 唯一部分索引覆盖的类别：notes（无业务键）+ 三个 id_from_client 类别。
# members/bills/welfare_cards 已由 name 业务唯一键覆盖。
_CLIENT_ID_UNIQUE_TABLES = ["notes", "reminders", "contracts", "certs"]


def migrate_client_id_unique(engine, db_path=None) -> int:
    """为 client_id 加唯一部分索引（notes/reminders/contracts/certs），幂等。

    返回成功创建的索引数；遇存量重复时：日志输出冲突行（用 hash 脱敏，不打印明文 client_id），
    并登记到 _MIGRATION_WARNINGS 供 /api/health 暴露（B1）。
    """
    insp = inspect(engine)
    created = 0
    for t in _CLIENT_ID_UNIQUE_TABLES:
        if t not in insp.get_table_names():
            continue
        idx_name = f"ux_{t}_client_id"
        with engine.connect() as conn:
            names = [r[1] for r in conn.execute(text(f"PRAGMA index_list('{t}')")).fetchall()]
            if idx_name in names:
                continue  # 已迁移
            dups = conn.execute(text(
                f"SELECT client_id, COUNT(*) c FROM {t} "
                "WHERE client_id IS NOT NULL AND client_id != '' "
                "GROUP BY client_id HAVING c > 1"
            )).fetchall()
            if dups:
                conflict_groups = len(dups)
                for cid, cnt in dups:
                    rows = conn.execute(text(
                        f"SELECT id, updated_at, deleted_at FROM {t} WHERE client_id = :c "
                        "ORDER BY updated_at DESC"
                    ), {"c": cid}).fetchall()
                    detail = "; ".join(
                        f"id={r[0]} updated_at={r[1]} deleted_at={r[2]}" for r in rows)
                    logger.error(
                        "client_id 唯一索引跳过：%s 表冲突组 %d 行 client_id_hash=%s（%s）",
                        t, cnt, _cid_hash(cid), detail)
                _warn("client_id 唯一索引未建", table=t, conflict_groups=conflict_groups)
                continue
        try:
            with engine.begin() as conn:
                conn.execute(text(
                    f"CREATE UNIQUE INDEX {idx_name} ON {t}(client_id) "
                    "WHERE client_id IS NOT NULL AND client_id != ''"
                ))
            created += 1
            logger.info("client_id 唯一索引已创建：%s", idx_name)
        except Exception as e:
            logger.error("client_id 唯一索引创建失败：%s（%s）", idx_name, e)
    return created


def drop_redundant_client_id_indexes(engine, db_path=None) -> int:
    """删除与 ux_*_client_id 唯一索引重复的 ix_*_client_id 普通索引（B4）。

    仅当对应 ux_*_client_id 已建成时才删 ix_*（否则会删得一个索引都不剩）；
    可回滚（重新 CREATE INDEX 即可恢复）。返回删除的索引数。
    """
    insp = inspect(engine)
    dropped = 0
    for t in _CLIENT_ID_UNIQUE_TABLES:
        if t not in insp.get_table_names():
            continue
        plain = f"ix_{t}_client_id"
        ux = f"ux_{t}_client_id"
        with engine.connect() as conn:
            names = [r[1] for r in conn.execute(text(f"PRAGMA index_list('{t}')")).fetchall()]
        if plain not in names:
            continue  # 普通索引本来就不在，无需处理
        if ux not in names:
            # 唯一索引未建成：保留普通索引，避免删后无索引可查（B4 修复）
            logger.warning("保留普通索引 %s：唯一索引 %s 未建成，跳过删除", plain, ux)
            continue
        with engine.begin() as conn:
            conn.execute(text(f"DROP INDEX IF EXISTS {plain}"))
        dropped += 1
        logger.info("删除冗余普通索引：%s（唯一索引 %s 已覆盖非空查询）", plain, ux)
    return dropped


def purge_expired_tombstones(engine, now=None, db_path=None) -> int:
    """物理删除 deleted_at 早于 90 天（TOMBSTONE_TTL_SECONDS）的墓碑行（架构 §4.5）。

    执行前备份 DB 并日志列出将被删的行；备份失败时不阻断启动，跳过清理并告警（B2）。
    """
    if now is None:
        now = int(time.time() * 1000)
    if db_path is None:
        db_path = config.DB_PATH
    cutoff = now - config.TOMBSTONE_TTL_SECONDS * 1000
    insp = inspect(engine)
    # 先 SELECT 出将被删的行
    pending = []
    with engine.connect() as conn:
        for t in _TOMBSTONE_TABLES:
            if t not in insp.get_table_names():
                continue
            rows = conn.execute(text(
                f"SELECT id, deleted_at FROM {t} WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff"
            ), {"cutoff": cutoff}).fetchall()
            for rid, dat in rows:
                pending.append((t, rid, dat))
    if not pending:
        return 0
    try:
        backup_path = _backup_db(db_path, "pre-tombstone-purge")
    except Exception as e:
        logger.error("90 天墓碑清理备份失败，跳过清理（待清理 %d 条）：%s", len(pending), e)
        _warn("墓碑清理备份失败，已跳过", pending=len(pending))
        return 0
    for t, rid, dat in pending:
        logger.info("90 天墓碑清理将删：%s id=%s deleted_at=%s", t, rid, dat)
    removed = 0
    with engine.begin() as conn:
        for t, rid, _dat in pending:
            conn.execute(text(f"DELETE FROM {t} WHERE id = :i"), {"i": rid})
            removed += 1
    if removed:
        logger.info("90 天墓碑清理：删除 %d 行（备份 %s）", removed, backup_path)
    return removed


def migrate_members_medical(engine, db_path=None) -> bool:
    """为 members 表加 medical TEXT 列（幂等、迁移前备份）。

    返回 True=执行了 ALTER，False=无需迁移（空库/已迁移）。
    """
    if db_path is None:
        db_path = config.DB_PATH
    insp = inspect(engine)
    if "members" not in insp.get_table_names():
        return False
    cols = [c["name"] for c in insp.get_columns("members")]
    if "medical" in cols:
        return False  # 已迁移，幂等跳过

    backup_path = _backup_db(db_path, "pre-members-medical")
    logger.info("members 迁移前已备份 DB：%s", backup_path)
    with engine.begin() as conn:
        conn.execute(text("ALTER TABLE members ADD COLUMN medical TEXT"))
    logger.info("members 迁移完成：加 medical 列（备份 %s）", backup_path)
    return True
