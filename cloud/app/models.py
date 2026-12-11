"""数据模型（对应架构 §2）。

通用列：id（UUID 主键）、client_id、updated_at、deleted_at。
二进制文件走 files 表 SHA-256 内容寻址，元数据表只存 file_ref。
"""
import uuid
from datetime import datetime, timezone

from sqlalchemy import Boolean, Column, Integer, String, Text, JSON
from sqlalchemy.dialects.sqlite import JSON as SQLiteJSON

from .database import Base


def new_id() -> str:
    return str(uuid.uuid4())


def now_ms() -> int:
    return int(datetime.now(timezone.utc).timestamp() * 1000)


class TimestampMixin:
    """业务表通用列。"""
    id = Column(String(36), primary_key=True, default=new_id)
    client_id = Column(String, nullable=True, index=True)
    updated_at = Column(Integer, nullable=False, default=now_ms, index=True)
    deleted_at = Column(Integer, nullable=True, index=True)  # 墓碑：非空=已删除
    seq = Column(Integer, nullable=False, default=0, index=True)  # 服务端单调游标（增量同步用，与客户端时间戳无关）


class User(Base):
    __tablename__ = "users"

    id = Column(String(36), primary_key=True, default=new_id)
    username = Column(String, unique=True, nullable=False, index=True)
    password_hash = Column(String, nullable=False)
    created_at = Column(Integer, nullable=False, default=now_ms)


class Member(TimestampMixin, Base):
    __tablename__ = "members"

    name = Column(String, unique=True, nullable=False, index=True)  # 业务唯一键
    role = Column(String, nullable=True)
    birth = Column(String, nullable=True)
    birth_cal = Column(String, nullable=True)
    birth_lunar = Column(String, nullable=True)
    birth_leap = Column(String, nullable=True)
    birth_ahead_idx = Column(Integer, nullable=True)
    id_no = Column(String, nullable=True)  # 身份证号（family.json 的 id）
    note = Column(String, nullable=True)
    phones = Column(JSON, nullable=True)  # string[]
    medical = Column(Text, nullable=True)  # 医疗病史 JSON 字符串（v/blood/.../note，全空存 ""）


class Note(TimestampMixin, Base):
    __tablename__ = "notes"

    # 标题允许重名：去唯一约束，保留普通索引；空标题默认空串
    title = Column(String, nullable=False, default="", index=True)
    body = Column(Text, nullable=True)
    author = Column(String, nullable=True)
    time = Column(String, nullable=True)
    attachments = Column(JSON, nullable=True)  # Doc[] 元数据
    blocks = Column(JSON, nullable=True)       # NoteBlock[]


class Bill(TimestampMixin, Base):
    __tablename__ = "bills"

    name = Column(String, unique=True, nullable=False, index=True)
    status = Column(String, nullable=True)
    due = Column(String, nullable=True)
    day = Column(Integer, nullable=True)
    method = Column(String, nullable=True)
    paid = Column(Boolean, nullable=True)


class Reminder(TimestampMixin, Base):
    __tablename__ = "reminders"

    title = Column(String, nullable=False, index=True)
    note = Column(String, nullable=True)
    when = Column(String, nullable=True)
    repeat = Column(String, nullable=True)
    repeat_index = Column(Integer, nullable=True)
    repeat_n = Column(Integer, nullable=True)
    repeat_unit = Column(Integer, nullable=True)
    ahead_idx = Column(Integer, nullable=True)
    date = Column(String, nullable=True)
    time = Column(String, nullable=True)
    tail = Column(String, nullable=True)
    member = Column(String, nullable=True)


class Contract(TimestampMixin, Base):
    __tablename__ = "contracts"

    name = Column(String, nullable=True)
    note = Column(String, nullable=True)
    date = Column(String, nullable=True)
    size = Column(Integer, nullable=True)
    members = Column(JSON, nullable=True)
    file_ref = Column(String, nullable=True)


class Cert(TimestampMixin, Base):
    __tablename__ = "certs"

    name = Column(String, nullable=True)
    note = Column(String, nullable=True)
    date = Column(String, nullable=True)
    size = Column(Integer, nullable=True)
    members = Column(JSON, nullable=True)
    file_ref = Column(String, nullable=True)


class WelfareCard(TimestampMixin, Base):
    __tablename__ = "welfare_cards"

    name = Column(String, unique=True, nullable=False, index=True)
    link = Column(String, nullable=True)
    card_no = Column(String, nullable=True)
    password = Column(String, nullable=True)


class Property(Base):
    __tablename__ = "property"

    id = Column(String(36), primary_key=True, default=lambda: "singleton")
    name = Column(String, nullable=True)
    room = Column(String, nullable=True)
    area = Column(String, nullable=True)
    layout = Column(String, nullable=True)
    address = Column(String, nullable=True)
    updated_at = Column(Integer, nullable=False, default=now_ms)
    seq = Column(Integer, nullable=False, default=0, index=True)  # 服务端单调游标


class Me(Base):
    __tablename__ = "me"

    id = Column(String(36), primary_key=True, default=lambda: "singleton")
    name = Column(String, nullable=False, default="我")
    updated_at = Column(Integer, nullable=False, default=now_ms)


class Setting(Base):
    __tablename__ = "settings"

    key = Column(String, primary_key=True)
    value = Column(JSON, nullable=True)
    updated_at = Column(Integer, nullable=False, default=now_ms)


class File(Base):
    __tablename__ = "files"

    sha256 = Column(String(64), primary_key=True)
    size = Column(Integer, nullable=False, default=0)
    mime = Column(String, nullable=True)
    uploader = Column(String, nullable=True)
    uploaded_at = Column(Integer, nullable=False, default=now_ms)


class UpdateLog(Base):
    """云端本地的「最近更新」操作日志（不同步）。"""
    __tablename__ = "updates"

    id = Column(String(36), primary_key=True, default=new_id)
    who = Column(String, nullable=True)
    what = Column(String, nullable=True)
    when = Column(String, nullable=True)
    at = Column(Integer, nullable=False, default=now_ms)


class SyncSeq(Base):
    """服务端单调序列：每次写入业务记录时 insert 一行，取其自增 id 作为 seq 游标。"""
    __tablename__ = "sync_seq"

    id = Column(Integer, primary_key=True, autoincrement=True)
