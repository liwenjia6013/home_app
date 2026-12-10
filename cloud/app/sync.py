"""同步端点（§3.3 / §4）：push / pull / status。

冲突规则：按 updated_at 新覆盖旧；相等时云端优先（已定稿）。
settings 白名单：仅 upcomingMode（§2.4）。
"""
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from . import models
from .catalog import CATEGORIES, apply_fields, make_client_id, serialize
from .database import get_db
from .deps import get_current_user

router = APIRouter(prefix="/sync", tags=["sync"])

# 同步类别：7 类通用 + 3 个单对象/键值类别（updates 不同步）
SYNC_SETTING_KEYS = {"upcomingMode"}  # settings 同步白名单


def now_ms() -> int:
    return int(datetime.now(timezone.utc).timestamp() * 1000)


def _find(spec, db: Session, cloud_id: str, client_id: str):
    """按 cloud_id 优先、client_id 次之找同一条。"""
    Model = spec.model
    if cloud_id:
        obj = db.query(Model).filter(Model.id == cloud_id).first()
        if obj:
            return obj
    if client_id:
        return db.query(Model).filter(Model.client_id == client_id).first()
    return None


@router.post("/push")
def push(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
    """App -> 云端：上传本地变更，逐条返回 accepted/conflict。"""
    result = {"categories": {}}
    categories = body.get("categories", {})
    for cat, payload in categories.items():
        cat_result = {"upsert": [], "deleted": []}
        spec = CATEGORIES.get(cat)
        upserts = payload.get("upsert", []) if isinstance(payload, dict) else []
        deleteds = payload.get("deleted", []) if isinstance(payload, dict) else []

        if spec is not None:
            for rec in upserts:
                cloud_id = rec.get("cloudId") or rec.get("cloud_id")
                client_id = rec.get("clientId") or rec.get("client_id")
                updated_at = rec.get("updatedAt") or rec.get("updated_at") or 0
                fields = rec.get("fields", rec)  # fields 缺省即整条
                obj = _find(spec, db, cloud_id, client_id)
                if obj is not None and obj.updated_at >= updated_at:
                    # 云端新（或相等，相等云端优先）：返回云端值让 App 采纳
                    cat_result["upsert"].append({"status": "conflict", "data": serialize(spec, obj)})
                    continue
                if obj is None:
                    obj = spec.model()
                    if cloud_id:
                        obj.id = cloud_id
                    db.add(obj)
                    # 新建：生成 client_id（业务键派生或请求回显）
                    apply_fields(spec, obj, fields)
                    if client_id:
                        obj.client_id = client_id
                else:
                    # 已同步记录（按 cloudId 优先匹配到）：只更新业务字段，client_id 保持不变
                    apply_fields(spec, obj, fields, keep_client_id=True)
                obj.updated_at = updated_at or now_ms()
                obj.deleted_at = None
                db.flush()
                cat_result["upsert"].append({"status": "accepted", "cloudId": obj.id})
            for rec in deleteds:
                cloud_id = rec.get("cloudId") or rec.get("cloud_id")
                client_id = rec.get("clientId") or rec.get("client_id")
                obj = _find(spec, db, cloud_id, client_id)
                deleted_at = now_ms()
                if obj is not None:
                    obj.deleted_at = deleted_at
                    obj.updated_at = deleted_at
                # 回显 clientId（+at），让客户端按本地清单精确清理对应墓碑
                cat_result["deleted"].append({
                    "status": "accepted",
                    "cloudId": obj.id if obj else cloud_id,
                    "clientId": client_id or (obj.client_id if obj else ""),
                    "deletedAt": deleted_at,
                })

        elif cat == "property":
            for rec in upserts:
                p = db.query(models.Property).first()
                if p is None:
                    p = models.Property()
                    db.add(p)
                in_at = rec.get("updatedAt") or rec.get("updated_at") or 0
                if (p.updated_at or 0) >= in_at:  # 新建对象 default 未 flush 为 None，用 or 0 兜底
                    cat_result["upsert"].append({"status": "conflict", "data": {
                        **{f: getattr(p, f, None) for f in ["name", "room", "area", "layout", "address"]},
                        "updatedAt": p.updated_at}})
                    continue
                for f in ["name", "room", "area", "layout", "address"]:
                    if f in rec:
                        setattr(p, f, rec[f])
                p.updated_at = in_at or now_ms()
                cat_result["upsert"].append({"status": "accepted"})

        elif cat == "me":
            for rec in upserts:
                m = db.query(models.Me).first()
                if m is None:
                    m = models.Me()
                    db.add(m)
                in_at = rec.get("updatedAt") or rec.get("updated_at") or 0
                if (m.updated_at or 0) >= in_at:  # 新建对象 default 未 flush 为 None，用 or 0 兜底
                    cat_result["upsert"].append({"status": "conflict", "data": {"name": m.name, "updatedAt": m.updated_at}})
                    continue
                if "name" in rec:
                    m.name = rec["name"] or "我"
                m.updated_at = in_at or now_ms()
                cat_result["upsert"].append({"status": "accepted"})

        elif cat == "settings":
            for rec in upserts:
                for k, v in rec.items():
                    if k in SYNC_SETTING_KEYS:
                        r = db.query(models.Setting).filter(models.Setting.key == k).first()
                        in_at = v.get("updatedAt", 0) if isinstance(v, dict) else 0
                        val = v.get("value") if isinstance(v, dict) else v
                        if r is None:
                            r = models.Setting(key=k, value=val, updated_at=in_at or now_ms())
                            db.add(r)
                        elif r.updated_at < in_at:
                            r.value = val
                            r.updated_at = in_at or now_ms()
                cat_result["upsert"].append({"status": "accepted"})

        result["categories"][cat] = cat_result
    db.commit()
    return {"code": 0, "data": result}


@router.post("/pull")
def pull(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
    """云端 -> App：返回 since 之后变更 + 新游标。"""
    result = {"categories": {}}
    categories = body.get("categories", {})
    for cat, meta in categories.items():
        since = meta.get("since", 0) if isinstance(meta, dict) else 0
        spec = CATEGORIES.get(cat)
        cat_result = {"upsert": [], "deleted": [], "cursor": 0}

        if spec is not None:
            Model = spec.model
            rows = db.query(Model).filter(Model.updated_at > since).all()
            for o in rows:
                if o.deleted_at is not None:
                    cat_result["deleted"].append({"cloudId": o.id, "clientId": o.client_id or "",
                                                  "deletedAt": o.deleted_at})
                else:
                    cat_result["upsert"].append(serialize(spec, o))
            if rows:
                cat_result["cursor"] = max(o.updated_at for o in rows)

        elif cat == "property":
            p = db.query(models.Property).first()
            if p is not None and p.updated_at > since:
                cat_result["upsert"].append({f: getattr(p, f, None) for f in
                                             ["name", "room", "area", "layout", "address"]}
                                            | {"updatedAt": p.updated_at})
                cat_result["cursor"] = p.updated_at

        elif cat == "me":
            m = db.query(models.Me).first()
            if m is not None and m.updated_at > since:
                cat_result["upsert"].append({"name": m.name, "updatedAt": m.updated_at})
                cat_result["cursor"] = m.updated_at

        elif cat == "settings":
            for k in SYNC_SETTING_KEYS:
                r = db.query(models.Setting).filter(models.Setting.key == k).first()
                if r is not None and r.updated_at > since:
                    cat_result["upsert"].append({k: {"value": r.value, "updatedAt": r.updated_at}})
                    cat_result["cursor"] = max(cat_result["cursor"], r.updated_at)

        result["categories"][cat] = cat_result
    return {"code": 0, "data": result}


@router.get("/status")
def status(db: Session = Depends(get_db), user=Depends(get_current_user)):
    """各类别最大 updated_at（用于「有更新」角标）。"""
    out = {}
    for key, spec in CATEGORIES.items():
        row = db.query(spec.model).order_by(spec.model.updated_at.desc()).first()
        out[key] = row.updated_at if row else 0
    p = db.query(models.Property).first()
    out["property"] = p.updated_at if p else 0
    m = db.query(models.Me).first()
    out["me"] = m.updated_at if m else 0
    s = db.query(models.Setting).order_by(models.Setting.updated_at.desc()).first()
    out["settings"] = s.updated_at if s else 0
    return {"code": 0, "data": out}
