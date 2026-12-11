"""FastAPI 应用入口。"""
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from . import auth, config, crud, files, sync
from .database import Base, SessionLocal, engine
from .migration import (drop_redundant_client_id_indexes, migrate_client_id_unique,
                        migrate_members_medical, migrate_none_identities,
                        migrate_notes_title_unique, migrate_seq_columns,
                        migration_warnings, purge_expired_tombstones,
                        setup_migration_logging)
from .models import User
from .security import hash_password

# 启动校验：拒绝默认/空凭据（NAS 部署安全），在 init_db 之前执行
config.validate_config()

app = FastAPI(title="家庭小管家云端服务", version="1.1")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],  # 内网自用；生产可收紧
    allow_methods=["*"],
    allow_headers=["*"],
)


def init_db():
    """迁移（如需）+ 建表 + 初始化 admin 账号。"""
    setup_migration_logging()  # B3：迁移日志落盘
    migrate_notes_title_unique(engine)  # 去 notes.title 唯一约束（幂等、迁移前备份）
    Base.metadata.create_all(engine)
    migrate_seq_columns(engine)  # 补 seq 游标列 + 存量记录 backfill
    migrate_members_medical(engine)  # members 加 medical 列（幂等、迁移前备份）
    migrate_none_identities(engine)  # P1-3：存量 "None" 身份修复（幂等）
    migrate_client_id_unique(engine)  # P2-5：client_id 唯一部分索引（幂等）
    drop_redundant_client_id_indexes(engine)  # B4：删与唯一索引重复的普通索引（可回滚）
    purge_expired_tombstones(engine)  # §4.5：90 天墓碑物理清理
    db = SessionLocal()
    try:
        existing = db.query(User).filter(User.username == config.ADMIN_USERNAME).first()
        if existing is None:
            db.add(User(username=config.ADMIN_USERNAME, password_hash=hash_password(config.INITIAL_PASSWORD)))
            db.commit()
    finally:
        db.close()


init_db()

API_PREFIX = "/api/v1"
app.include_router(auth.router, prefix=API_PREFIX)
app.include_router(crud.router, prefix=API_PREFIX)
app.include_router(sync.router, prefix=API_PREFIX)
app.include_router(files.router, prefix=API_PREFIX)


@app.get("/api/health")
def health():
    """健康检查；暴露启动迁移告警（B1：未建唯一索引等）。"""
    warnings = migration_warnings()
    payload = {"status": "ok"}
    if warnings:
        payload["migration_warnings"] = warnings
    return payload


# 前端静态文件（Vue 构建产物，存在则托管）
import os
_dist = os.path.join(os.path.dirname(os.path.dirname(__file__)), "frontend", "dist")
if os.path.isdir(_dist):
    app.mount("/", StaticFiles(directory=_dist, html=True), name="frontend")
