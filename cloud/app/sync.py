"""同步端点（§3.3 / §4）：push / pull / status。

冲突规则：按 updated_at 新覆盖旧；相等时云端优先（已定稿）。
"""
import logging
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from . import models
from .catalog import CATEGORIES, apply_fields, make_client_id, serialize
from .database import get_db
from .deps import get_current_user
from .seq import touch_seq

logger = logging.getLogger("home_cloud.sync")

router = APIRouter(prefix="/sync", tags=["sync"])

# 同步类别：7 类通用 + 1 个单对象（property）；
# updates、me（昵称）、settings（设置）不参与同步，App 推送它们会被安全忽略（返回空结果）

# 未来时间戳容差：客户端 updated_at 超过服务端 now + 该容差，视为脏时间钳到 now（防毒化冲突）
_FUTURE_TOLERANCE_MS = 5 * 60 * 1000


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


def _clamp_updated_at(updated_at: int) -> int:
    """把客户端时间戳钳到合理范围：0 或未来超容差都按服务端时刻。"""
    if updated_at <= 0:
        return now_ms()
    if updated_at > now_ms() + _FUTURE_TOLERANCE_MS:
        return now_ms()
    return updated_at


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
                raw_updated_at = rec.get("updatedAt") or rec.get("updated_at") or 0
                updated_at = _clamp_updated_at(raw_updated_at)
                fields = rec.get("fields", rec)  # fields 缺省即整条
                obj = _find(spec, db, cloud_id, client_id)
                # 已存在记录缺时间戳（raw<=0）时不得当最新覆盖（防 SPOOF），返回云端值
                if obj is not None and (raw_updated_at <= 0 or obj.updated_at >= updated_at):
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
                obj.updated_at = updated_at
                obj.deleted_at = None
                touch_seq(db, obj)  # 服务端游标推进（新增/更新都推进）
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
                    touch_seq(db, obj)  # 删除也推进游标，让对端能拉到墓碑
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
                raw_in_at = rec.get("updatedAt") or rec.get("updated_at") or 0
                in_at = _clamp_updated_at(raw_in_at)
                # 新建对象 p.updated_at 为 None 视为不存在，接受首次写入；
                # 已存在且缺时间戳（raw<=0）不覆盖，返回云端值
                if p.updated_at is not None and (raw_in_at <= 0 or p.updated_at >= in_at):
                    cat_result["upsert"].append({"status": "conflict", "data": {
                        **{f: getattr(p, f, None) for f in ["name", "room", "area", "layout", "address"]},
                        "updatedAt": p.updated_at}})
                    continue
                for f in ["name", "room", "area", "layout", "address"]:
                    if f in rec:
                        setattr(p, f, rec[f])
                p.updated_at = in_at
                touch_seq(db, p)  # 服务端游标推进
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
        # 参数校验：since 必须是非负整数（bool 是 int 子类，排除），否则 400
        if not isinstance(since, int) or isinstance(since, bool) or since < 0:
            raise HTTPException(status_code=400, detail=f"类别 {cat} 的 since 参数非法（须为非负整数）")
        # 旧游标归一：旧 App 的 cursor 是毫秒时间戳（~1.7e12），seq 是自增小整数；
        # since 远大于任何 seq 会恒为空，这里兜底按 0 全量拉一次
        if since > 1_000_000_000_000:
            logger.warning("pull %s since=%d 疑似旧时间戳游标，按 0 全量处理", cat, since)
            since = 0
        spec = CATEGORIES.get(cat)
        cat_result = {"upsert": [], "deleted": [], "cursor": 0}

        if spec is not None:
            Model = spec.model
            rows = db.query(Model).filter(Model.seq > since).all()
            for o in rows:
                if o.deleted_at is not None:
                    cat_result["deleted"].append({"cloudId": o.id, "clientId": o.client_id or "",
                                                  "deletedAt": o.deleted_at})
                else:
                    cat_result["upsert"].append(serialize(spec, o))
            if rows:
                cat_result["cursor"] = max(o.seq for o in rows)

        elif cat == "property":
            p = db.query(models.Property).first()
            if p is not None and p.seq > since:
                cat_result["upsert"].append({f: getattr(p, f, None) for f in
                                             ["name", "room", "area", "layout", "address"]}
                                            | {"updatedAt": p.updated_at})
                cat_result["cursor"] = p.seq

        result["categories"][cat] = cat_result
    return {"code": 0, "data": result}


@router.get("/status")
def status(db: Session = Depends(get_db), user=Depends(get_current_user)):
    """各类别最大服务端游标 seq（用于「有更新」角标）。"""
    out = {}
    for key, spec in CATEGORIES.items():
        row = db.query(spec.model).order_by(spec.model.seq.desc()).first()
        out[key] = row.seq if row else 0
    p = db.query(models.Property).first()
    out["property"] = p.seq if p else 0
    return {"code": 0, "data": out}
