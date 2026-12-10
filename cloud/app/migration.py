"""SQLite 迁移：notes.title 去唯一约束（方案 B）。

幂等、迁移前备份 DB、事务内重建表失败自动回滚。
在应用启动时、create_all 之前调用一次。
"""
import logging
import shutil
import time

from sqlalchemy import inspect, text

from . import config

logger = logging.getLogger("home_cloud.migration")

# 与 models.Note 对齐的新表列（title 非唯一、默认空串）
_NOTES_COLUMNS = (
    "id", "client_id", "updated_at", "deleted_at",
    "title", "body", "author", "time", "attachments", "blocks",
)


def migrate_notes_title_unique(engine, db_path=None) -> bool:
    """去掉 notes.title 的唯一约束。

    返回 True=执行了迁移，False=无需迁移（空库/已迁移）。
    db_path：DB 文件路径（默认 config.DB_PATH），测试可注入临时路径。
    """
    if db_path is None:
        db_path = config.DB_PATH
    insp = inspect(engine)
    if "notes" not in insp.get_table_names():
        return False  # 空库：create_all 会直接建新表（title 已非唯一）

    # 探测 title 的唯一索引
    with engine.connect() as conn:
        rows = conn.execute(text("PRAGMA index_list('notes')")).fetchall()
        has_unique_title = False
        for row in rows:
            # row = (seq, name, unique, origin, partial)
            if row[2] == 1:  # unique=1
                idx_name = row[1]
                cols = conn.execute(text(f"PRAGMA index_info('{idx_name}')")).fetchall()
                col_names = [c[2] for c in cols]
                if "title" in col_names:
                    has_unique_title = True
                    break
        if not has_unique_title:
            return False  # 已迁移（无唯一 title 索引），幂等跳过

        before_count = conn.execute(text("SELECT COUNT(*) FROM notes")).scalar()
        before_ids = set(conn.execute(text("SELECT id FROM notes")).scalars())

    # 迁移前备份 DB 文件
    backup_dir = config.DATA_DIR / "backup"
    backup_dir.mkdir(parents=True, exist_ok=True)
    backup_path = backup_dir / f"home-cloud-pre-notes-migration-{int(time.time())}.db"
    shutil.copy2(str(db_path), backup_path)
    logger.info("notes 迁移前已备份 DB：%s", backup_path)

    # 事务内重建表（SQLite DDL 事务性：任一步失败整体回滚，notes 回到原状）
    with engine.begin() as conn:
        conn.execute(text("ALTER TABLE notes RENAME TO notes_old"))
        conn.execute(text("""
            CREATE TABLE notes (
                id VARCHAR(36) NOT NULL PRIMARY KEY,
                client_id VARCHAR,
                updated_at INTEGER NOT NULL,
                deleted_at INTEGER,
                title VARCHAR NOT NULL DEFAULT '',
                body TEXT,
                author VARCHAR,
                time VARCHAR,
                attachments JSON,
                blocks JSON
            )
        """))
        conn.execute(text("""
            INSERT INTO notes (id, client_id, updated_at, deleted_at, title, body, author, time, attachments, blocks)
            SELECT id, client_id, updated_at, deleted_at, title, body, author, time, attachments, blocks
            FROM notes_old
        """))
        # 迁移后行数与 id 必须在事务内核对，不一致即抛异常触发回滚
        after_count = conn.execute(text("SELECT COUNT(*) FROM notes")).scalar()
        after_ids = set(conn.execute(text("SELECT id FROM notes")).scalars())
        if after_count != before_count or after_ids != before_ids:
            raise RuntimeError(
                f"notes 迁移数据不一致：行数 {before_count}→{after_count}，id 集合变化"
            )
        conn.execute(text("DROP TABLE notes_old"))
        # 重建索引（title 改为普通索引）
        conn.execute(text("CREATE INDEX ix_notes_client_id ON notes (client_id)"))
        conn.execute(text("CREATE INDEX ix_notes_updated_at ON notes (updated_at)"))
        conn.execute(text("CREATE INDEX ix_notes_deleted_at ON notes (deleted_at)"))
        conn.execute(text("CREATE INDEX ix_notes_title ON notes (title)"))

    logger.info("notes 迁移完成：title 去唯一约束，行数 %d 不变，备份 %s", before_count, backup_path)
    return True
