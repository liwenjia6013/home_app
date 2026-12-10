"""服务端单调游标 seq 的统一 helper。

任何写路径（CRUD 的 create/update/delete、单对象 put、sync push）都必须推进 seq，
否则 App 端 pull（seq > since）拉不到该变更。这里统一封装，避免漏写。
"""
from . import models


def next_seq(db) -> int:
    """分配一个新的服务端单调序号（插入 sync_seq 行取其自增 id）。

    SQLite 写锁保证并发下 id 唯一（云审实测 24 并发 seq 1..24 无重复）。
    """
    s = models.SyncSeq()
    db.add(s)
    db.flush()
    return s.id


def touch_seq(db, row):
    """给一条业务记录推进 seq 游标。"""
    row.seq = next_seq(db)
