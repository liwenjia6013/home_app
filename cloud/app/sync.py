"""同步端点（§3.3 / §4）：push / pull / status。

冲突规则：按 updated_at 新覆盖旧；相等时云端优先（已定稿）。
"""
import hashlib
import logging
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import JSONResponse
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from . import models
from .catalog import CATEGORIES, apply_fields, find_by_business_key, serialize
from .database import get_db
from .deps import get_current_user
from .seq import touch_seq

logger = logging.getLogger("home_cloud.sync")

# 稳定短原因文案（A1：不向客户端暴露 SQLAlchemy 异常原文/表名列名）
REASON_BAD_FIELD = "字段格式不合法"
REASON_MISSING = "必填字段缺失"
REASON_CONFLICT = "身份冲突"
REASON_GENERIC = "处理失败"


def _cid_hash(client_id) -> str:
    """client_id 脱敏摘要（日志用，不落业务明文）。"""
    if not client_id:
        return ""
    return hashlib.sha1(str(client_id).encode("utf-8")).hexdigest()[:8]


def _log_failure(cat: str, op: str, rec, exc_type: str):
    """脱敏记录失败日志：只记类别/op/clientId 摘要/异常类型，不打印原文与业务数据。"""
    cid = ""
    if isinstance(rec, dict):
        cid = rec.get("clientId") or rec.get("client_id") or ""
    logger.warning("push 记录处理失败 category=%s op=%s clientId_hash=%s exc=%s",
                   cat, op, _cid_hash(cid), exc_type)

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


def _clamp_updated_at(updated_at) -> int:
    """把客户端时间戳钳到合理范围：0 或未来超容差都按服务端时刻。

    调用方须先保证 updated_at 是数值（int/float，非 bool）；否则应先做类型校验。
    """
    updated_at = int(updated_at)
    if updated_at <= 0:
        return now_ms()
    if updated_at > now_ms() + _FUTURE_TOLERANCE_MS:
        return now_ms()
    return updated_at


def _is_valid_timestamp(x) -> bool:
    """updatedAt 必须是数值且非 bool。"""
    return isinstance(x, (int, float)) and not isinstance(x, bool)


def _record_error(errors: list, cat: str, rec, reason: str, op: str = "upsert"):
    """把一条坏记录信息收集进响应 errors[]（带类别/身份/原因/op）。"""
    if isinstance(rec, dict):
        client_id = rec.get("clientId") or rec.get("client_id") or ""
        cloud_id = rec.get("cloudId") or rec.get("cloud_id") or ""
    else:
        client_id = cloud_id = ""
    errors.append({"category": cat, "clientId": client_id, "cloudId": cloud_id,
                   "reason": reason, "op": op})


def _handle_upsert(spec, db, cat, rec, cat_result, errors):
    """处理单条 upsert：坏记录隔离进 errors[]，好记录照常落库；唯一键竞争降级为 conflict。"""
    if not isinstance(rec, dict):
        _record_error(errors, cat, rec, REASON_BAD_FIELD)
        cat_result["upsert"].append({"status": "error", "reason": REASON_BAD_FIELD})
        return
    cloud_id = rec.get("cloudId") or rec.get("cloud_id")
    client_id = rec.get("clientId") or rec.get("client_id")
    raw_updated_at = rec.get("updatedAt") or rec.get("updated_at") or 0
    if not _is_valid_timestamp(raw_updated_at):
        _record_error(errors, cat, rec, REASON_BAD_FIELD)
        cat_result["upsert"].append({"status": "error", "clientId": client_id or "",
                                     "reason": REASON_BAD_FIELD})
        return
    fields = rec.get("fields", rec)
    if not isinstance(fields, dict):
        _record_error(errors, cat, rec, REASON_BAD_FIELD)
        cat_result["upsert"].append({"status": "error", "clientId": client_id or "",
                                     "reason": REASON_BAD_FIELD})
        return
    # 业务唯一键（members/bills/welfare 的 name）不能为空
    if spec.business_key:
        bv = fields.get(spec.business_key)
        if bv is None or (isinstance(bv, str) and bv.strip() == ""):
            _record_error(errors, cat, rec, REASON_MISSING)
            cat_result["upsert"].append({"status": "error", "clientId": client_id or "",
                                         "reason": REASON_MISSING})
            return
    updated_at = _clamp_updated_at(raw_updated_at)
    obj = _find(spec, db, cloud_id, client_id)
    # 已存在记录缺时间戳（raw<=0）时不得当最新覆盖（防 SPOOF），返回云端值
    if obj is not None and (raw_updated_at <= 0 or obj.updated_at >= updated_at):
        cat_result["upsert"].append({"status": "conflict", "data": serialize(spec, obj)})
        return
    try:
        with db.begin_nested():  # SAVEPOINT：单条失败不影响整批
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
    except IntegrityError:
        _handle_unique_conflict(spec, db, cat, rec, cloud_id, client_id,
                                raw_updated_at, cat_result, errors)
    except Exception as e:  # noqa: BLE001 —— 单条隔离，任何坏记录都不拖垮整批
        _log_failure(cat, "upsert", rec, type(e).__name__)
        _record_error(errors, cat, rec, REASON_GENERIC)
        cat_result["upsert"].append({"status": "error", "clientId": client_id or "",
                                     "reason": REASON_GENERIC})


def _handle_unique_conflict(spec, db, cat, rec, cloud_id, client_id, raw_updated_at,
                            cat_result, errors):
    """唯一键竞争（name 或 client_id）：回查同身份行，按更新时间 conflict / 就地更新。"""
    obj = _find(spec, db, cloud_id, client_id)
    if obj is None and spec.business_key:
        fields = rec.get("fields", rec)
        if isinstance(fields, dict):
            active, tomb = find_by_business_key(spec, db, fields)
            obj = active or tomb
    if obj is None:
        _record_error(errors, cat, rec, REASON_CONFLICT)
        cat_result["upsert"].append({"status": "error", "clientId": client_id or "",
                                     "reason": REASON_CONFLICT})
        return
    updated_at = _clamp_updated_at(raw_updated_at)
    if raw_updated_at <= 0 or obj.updated_at >= updated_at:
        cat_result["upsert"].append({"status": "conflict", "data": serialize(spec, obj)})
        return
    # 客户端更新：就地更新同一条（可能是墓碑，需复活）
    fields = rec.get("fields", rec)
    try:
        with db.begin_nested():
            apply_fields(spec, obj, fields, keep_client_id=True)
            obj.updated_at = updated_at
            obj.deleted_at = None
            touch_seq(db, obj)
            db.flush()
        cat_result["upsert"].append({"status": "accepted", "cloudId": obj.id})
    except Exception as e:  # noqa: BLE001
        _log_failure(cat, "upsert", rec, type(e).__name__)
        _record_error(errors, cat, rec, REASON_GENERIC)
        cat_result["upsert"].append({"status": "error", "clientId": client_id or "",
                                     "reason": REASON_GENERIC})


def _handle_deleted(spec, db, cat, rec, cat_result, errors):
    """处理单条 deleted（软删墓碑），坏记录隔离进 errors[]（op=delete）。"""
    if not isinstance(rec, dict):
        _record_error(errors, cat, rec, REASON_BAD_FIELD, op="delete")
        cat_result["deleted"].append({"status": "error", "reason": REASON_BAD_FIELD})
        return
    cloud_id = rec.get("cloudId") or rec.get("cloud_id")
    client_id = rec.get("clientId") or rec.get("client_id")
    deleted_at = now_ms()
    try:
        with db.begin_nested():
            obj = _find(spec, db, cloud_id, client_id)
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
    except Exception as e:  # noqa: BLE001
        _log_failure(cat, "delete", rec, type(e).__name__)
        _record_error(errors, cat, rec, REASON_GENERIC, op="delete")
        cat_result["deleted"].append({"status": "error", "clientId": client_id or "",
                                      "reason": REASON_GENERIC})


def _handle_property(db, cat, rec, cat_result, errors):
    """处理单条 property upsert，坏记录隔离进 errors[]。"""
    if not isinstance(rec, dict):
        _record_error(errors, cat, rec, REASON_BAD_FIELD)
        cat_result["upsert"].append({"status": "error", "reason": REASON_BAD_FIELD})
        return
    raw_in_at = rec.get("updatedAt") or rec.get("updated_at") or 0
    if not _is_valid_timestamp(raw_in_at):
        _record_error(errors, cat, rec, REASON_BAD_FIELD)
        cat_result["upsert"].append({"status": "error", "reason": REASON_BAD_FIELD})
        return
    in_at = _clamp_updated_at(raw_in_at)
    try:
        with db.begin_nested():
            p = db.query(models.Property).first()
            if p is None:
                p = models.Property()
                db.add(p)
            # 新建对象 p.updated_at 为 None 视为不存在，接受首次写入；
            # 已存在且缺时间戳（raw<=0）不覆盖，返回云端值
            if p.updated_at is not None and (raw_in_at <= 0 or p.updated_at >= in_at):
                cat_result["upsert"].append({"status": "conflict", "data": {
                    **{f: getattr(p, f, None) for f in ["name", "room", "area", "layout", "address"]},
                    "updatedAt": p.updated_at}})
                return
            for f in ["name", "room", "area", "layout", "address"]:
                if f in rec:
                    setattr(p, f, rec[f])
            p.updated_at = in_at
            touch_seq(db, p)  # 服务端游标推进
        cat_result["upsert"].append({"status": "accepted"})
    except Exception as e:  # noqa: BLE001
        _log_failure(cat, "upsert", rec, type(e).__name__)
        _record_error(errors, cat, rec, REASON_GENERIC)
        cat_result["upsert"].append({"status": "error", "reason": REASON_GENERIC})


@router.post("/push")
def push(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
    """App -> 云端：上传本地变更，逐条返回 accepted/conflict/error。

    坏记录逐条隔离进 data.errors[]，好记录照常落库，绝不因单条坏记录整批 500（P1-2）。
    信封级畸形（categories/upsert/deleted 类型错）在任何 DB 写之前整批 400，一条不落库。
    """
    result = {"categories": {}, "errors": []}
    errors = result["errors"]
    categories = body.get("categories", {}) if isinstance(body, dict) else None
    if not isinstance(categories, dict):
        raise HTTPException(status_code=400, detail="categories 必须为对象")

    # 信封校验前置：先整体校验结构，畸形直接 400（此时尚未写任何数据）
    for cat, payload in categories.items():
        if not isinstance(payload, dict):
            raise HTTPException(status_code=400, detail=f"类别 {cat} 的载荷必须为对象")
        if not isinstance(payload.get("upsert", []), list):
            raise HTTPException(status_code=400, detail=f"类别 {cat} 的 upsert 必须为数组")
        if not isinstance(payload.get("deleted", []), list):
            raise HTTPException(status_code=400, detail=f"类别 {cat} 的 deleted 必须为数组")

    # 结构校验通过后才逐条写（业务级坏记录仍逐条隔离）
    for cat, payload in categories.items():
        cat_result = {"upsert": [], "deleted": []}
        spec = CATEGORIES.get(cat)
        upserts = payload.get("upsert", [])
        deleteds = payload.get("deleted", [])

        if spec is not None:
            for rec in upserts:
                _handle_upsert(spec, db, cat, rec, cat_result, errors)
            for rec in deleteds:
                _handle_deleted(spec, db, cat, rec, cat_result, errors)
        elif cat == "property":
            for rec in upserts:
                _handle_property(db, cat, rec, cat_result, errors)
        # 未知类别（me/settings/updates 等不参与同步）：安全忽略，返回空结果

        result["categories"][cat] = cat_result
    db.commit()
    return _sync_response(result)


def _sync_response(result: dict):
    """构造 push 响应：顶层带 errorsCount/partial，删除失败返回非 2xx（P1-A/P1-B/A2）。"""
    errors = result.get("errors", [])
    n = len(errors)
    delete_failures = [e for e in errors if e.get("op") == "delete"]
    partial = n > 0
    if delete_failures:
        code = 1003
        message = f"{len(delete_failures)} 条删除未同步，请重试"
        status = 409
    elif n > 0:
        code = 1002  # 部分成功业务码（非 0）
        message = f"{n} 条记录未同步"
        status = 200
    else:
        code = 0  # 仅全成功时为 0
        message = "ok"
        status = 200
    body = {
        "code": code,
        "message": message,
        "data": result,
        "errorsCount": n,
        "errors_count": n,  # 一版兼容别名（A2）
        "partial": partial,
    }
    if status == 409:
        return JSONResponse(status_code=409, content=body)
    return body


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
