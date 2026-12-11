"""类别目录：family.json 字段名 <-> 云端模型列名 的映射，以及统一序列化。

约定（全类别统一）：
- 业务字段保持 family.json 原始命名（camelCase）。
- 云端主键统一输出为 `cloudId`（uuid）。
- 同步元数据输出 `clientId` / `updatedAt` / `deletedAt`。
"""
from dataclasses import dataclass, field
from typing import Optional
import uuid

from . import models


@dataclass
class CategorySpec:
    key: str                       # 类别键（family.json 键名 / 路由段名）
    model: type
    json_keys: list[str]           # 输出给客户端的业务字段（family.json 顺序）
    col_of: dict[str, str]         # json 业务字段 -> 模型列名
    business_key: Optional[str] = None          # 模型业务唯一键列名
    syncable: bool = True
    # 特殊：业务字段 "id" 是 client_id 的一部分，需特殊序列化
    id_from_client: bool = False   # json "id" 值取自 client_id（reminder 本地自增 id、doc 8位随机）


def _cid(model, cid: Optional[str]) -> str:
    return cid or ""


CATEGORIES: dict[str, CategorySpec] = {
    "members": CategorySpec(
        key="members", model=models.Member,
        json_keys=["name", "role", "birth", "birthCal", "birthLunar", "birthLeap",
                   "birthAheadIdx", "id", "note", "phones", "medical"],
        col_of={"name": "name", "role": "role", "birth": "birth", "birthCal": "birth_cal",
                "birthLunar": "birth_lunar", "birthLeap": "birth_leap",
                "birthAheadIdx": "birth_ahead_idx", "id": "id_no", "note": "note",
                "phones": "phones", "medical": "medical"},
        business_key="name",
    ),
    "notes": CategorySpec(
        key="notes", model=models.Note,
        json_keys=["title", "body", "author", "time", "attachments", "blocks"],
        col_of={"title": "title", "body": "body", "author": "author", "time": "time",
                "attachments": "attachments", "blocks": "blocks"},
        # 无 business_key：标题不再作身份键；client_id 由 App 的 uid 或服务端 UUID 生成
    ),
    "bills": CategorySpec(
        key="bills", model=models.Bill,
        json_keys=["name", "status", "due", "day", "method", "paid"],
        col_of={"name": "name", "status": "status", "due": "due", "day": "day",
                "method": "method", "paid": "paid"},
        business_key="name",
    ),
    "reminders": CategorySpec(
        key="reminders", model=models.Reminder,
        json_keys=["id", "title", "note", "when", "repeat", "repeatIndex", "repeatN",
                   "repeatUnit", "aheadIdx", "date", "time", "tail", "member"],
        col_of={"title": "title", "note": "note", "when": "when", "repeat": "repeat",
                "repeatIndex": "repeat_index", "repeatN": "repeat_n",
                "repeatUnit": "repeat_unit", "aheadIdx": "ahead_idx", "date": "date",
                "time": "time", "tail": "tail", "member": "member"},
        id_from_client=True,  # json "id" = 本地自增 id，存于 client_id 前缀
    ),
    "contracts": CategorySpec(
        key="contracts", model=models.Contract,
        json_keys=["id", "name", "note", "date", "size", "file", "members"],
        col_of={"name": "name", "note": "note", "date": "date", "size": "size",
                "file": "file_ref", "members": "members"},
        id_from_client=True,  # json "id" = Doc.id（8 位随机）
    ),
    "certs": CategorySpec(
        key="certs", model=models.Cert,
        json_keys=["id", "name", "note", "date", "size", "file", "members"],
        col_of={"name": "name", "note": "note", "date": "date", "size": "size",
                "file": "file_ref", "members": "members"},
        id_from_client=True,
    ),
    "welfare_cards": CategorySpec(
        key="welfare_cards", model=models.WelfareCard,
        json_keys=["name", "link", "cardNo", "password"],
        col_of={"name": "name", "link": "link", "cardNo": "card_no", "password": "password"},
        business_key="name",
    ),
}

# 单对象类别（property / me）与 settings 单独处理，不走 CategorySpec 通用 CRUD


def repeat_text(repeat_index, repeat_n, repeat_unit) -> str:
    """提醒重复展示文案（与 App Data.repeatText 同规则）。"""
    if repeat_index == 1:
        return "每天"
    if repeat_index == 2:
        return "每周"
    if repeat_index == 3:
        unit = {0: "天", 1: "周", 2: "月", 3: "年"}.get(repeat_unit, "年")
        return f"每 {repeat_n or 1} {unit}"
    return "不重复"


def serialize(spec: CategorySpec, obj) -> dict:
    """模型 -> 客户端 dict（业务字段 + cloudId + clientId + updatedAt + deletedAt）。"""
    out = {}
    for jk in spec.json_keys:
        if jk == "id" and spec.id_from_client:
            out["id"] = client_id_local(obj.client_id)
        else:
            out[jk] = getattr(obj, spec.col_of[jk], None)
    if spec.key == "reminders":
        # repeat 由 repeatIndex/N/Unit 派生（Web 不产出、App 冗余字段，统一以此为准）
        out["repeat"] = repeat_text(obj.repeat_index, obj.repeat_n, obj.repeat_unit)
    out["cloudId"] = obj.id
    out["clientId"] = obj.client_id or ""
    out["updatedAt"] = obj.updated_at
    out["deletedAt"] = obj.deleted_at
    return out


def _new_uid() -> str:
    """32 位十六进制随机 uid（与 App 提醒 uid / FriendIds.newUid 口径一致）。"""
    return uuid.uuid4().hex


def _new_doc_id() -> str:
    """8 位随机 Doc.id（与 App Doc.id 8 位随机口径一致）。"""
    return uuid.uuid4().hex[:8]


def client_id_local(client_id: Optional[str]):
    """从 client_id 取本地 id 部分（reminder 存 `本地id:title`，doc 存 `8位随机`）。"""
    if not client_id:
        return None
    if ":" in client_id:
        part = client_id.split(":", 1)[0]
        return int(part) if part.isdigit() else part
    return client_id


def make_client_id(spec: CategorySpec, fields: dict, local_id=None) -> Optional[str]:
    """根据业务字段生成 client_id。

    id_from_client 类别（reminder / contracts / certs）在 id 缺失或为空时生成稳定身份，
    绝不产出字符串 "None"（P1-3）。
    """
    if spec.id_from_client:
        if local_id is not None:
            lid = str(local_id)
        else:
            raw = fields.get("id")
            lid = "" if (raw is None or raw == "") else str(raw)
        if spec.key == "reminders":
            if lid == "":
                # 留空自动：生成 32 位 hex uid（App S39 提醒身份口径），clientId 直接存 uid
                return _new_uid()
            title = fields.get("title", "")
            return f"{lid}:{title}" if lid else None
        if lid == "":
            # contracts / certs 留空自动：生成 8 位随机 Doc.id
            lid = _new_doc_id()
        return lid or None
    # 业务唯一键作 client_id（members.name / bills.name / welfare.name）
    if spec.business_key:
        return fields.get(spec.business_key)
    # notes：无业务键（标题不作身份）；优先请求里的 clientId（App 的 uid），
    # 没有则由服务端生成 UUID（Web 新建）
    if spec.key == "notes":
        cid = fields.get("clientId") or fields.get("client_id")
        if cid:
            return cid
        return str(uuid.uuid4())
    return None


def apply_fields(spec: CategorySpec, obj, fields: dict, local_id=None, keep_client_id=False):
    """把客户端 dict 写进模型对象（不含 cloudId/updatedAt/deletedAt 元数据）。

    keep_client_id=True 时跳过 client_id 重算：更新已有记录时保持身份不变
    （业务字段改名后身份不随之改变，跨设备按 cloudId 匹配，client_id 只在创建时生成）。
    """
    for jk in spec.json_keys:
        if jk == "id" and spec.id_from_client:
            continue  # id 走 client_id，由 make_client_id 处理
        if jk in fields:
            setattr(obj, spec.col_of[jk], fields[jk])
    if keep_client_id:
        return
    cid = make_client_id(spec, fields, local_id)
    if cid is not None:
        obj.client_id = cid


def find_by_business_key(spec: CategorySpec, db, fields: dict, exclude_id=None):
    """按业务唯一键查同名记录（含墓碑）。

    返回 (active, tombstone)：activity 为空则 (None, None)。
    business_key 值取自 fields（json 键名，与 col_of 一致）；空值视为无冲突。
    """
    if not spec.business_key:
        return None, None
    val = fields.get(spec.business_key)
    if val is None or (isinstance(val, str) and val.strip() == ""):
        return None, None
    col = getattr(spec.model, spec.business_key)
    q = db.query(spec.model).filter(col == val)
    if exclude_id is not None:
        q = q.filter(spec.model.id != exclude_id)
    active = q.filter(spec.model.deleted_at.is_(None)).first()
    tomb = q.filter(spec.model.deleted_at.isnot(None)).first()
    return active, tomb
