"""seq 服务端游标并发单调性测试。"""
import threading


def test_next_seq_unique_under_concurrency():
    """并发分配 seq 不重复（SQLite 写锁 + WAL 串行保证）。"""
    from app.database import SessionLocal
    from app.seq import next_seq

    seqs = []
    lock = threading.Lock()

    def worker():
        db = SessionLocal()
        try:
            s = next_seq(db)
            db.commit()
            with lock:
                seqs.append(s)
        finally:
            db.close()

    threads = [threading.Thread(target=worker) for _ in range(20)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()

    assert len(seqs) == 20
    assert len(set(seqs)) == 20  # 全部唯一


def test_seq_monotonic_serial():
    """串行多次分配 seq 单调递增。"""
    from app.database import SessionLocal
    from app.seq import next_seq

    db = SessionLocal()
    try:
        a = next_seq(db)
        b = next_seq(db)
        c = next_seq(db)
        db.commit()
        assert a < b < c
    finally:
        db.close()
