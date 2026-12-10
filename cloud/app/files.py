"""文件端点：multipart 上传返回 sha256，按 sha256 下载。"""
import hashlib

from fastapi import APIRouter, Depends, HTTPException, UploadFile
from fastapi.responses import FileResponse
from sqlalchemy.orm import Session

from . import config, models
from .database import get_db
from .deps import get_current_user

router = APIRouter(prefix="/files", tags=["files"])


@router.put("")
async def upload(file: UploadFile, db: Session = Depends(get_db),
                 user=Depends(get_current_user)):
    h = hashlib.sha256()
    size = 0
    dest = None
    try:
        import tempfile, os
        fd, tmppath = tempfile.mkstemp(dir=str(config.FILES_DIR))
        os.close(fd)
        with open(tmppath, "wb") as out:
            while True:
                chunk = await file.read(1024 * 1024)
                if not chunk:
                    break
                size += len(chunk)
                if size > config.MAX_UPLOAD_BYTES:
                    os.unlink(tmppath)
                    raise HTTPException(status_code=413, detail="文件超过 20 MB")
                h.update(chunk)
                out.write(chunk)
        sha = h.hexdigest()
        dest = config.FILES_DIR / sha
        if not dest.exists():
            os.replace(tmppath, dest)
        else:
            os.unlink(tmppath)
        # 记录 files 表（去重：同 sha 已存在则只更新元数据）
        row = db.query(models.File).filter(models.File.sha256 == sha).first()
        if row is None:
            db.add(models.File(sha256=sha, size=size, mime=file.content_type,
                               uploader=user.username))
        else:
            row.size = size
            row.mime = file.content_type
        db.commit()
        return {"code": 0, "data": {"sha256": sha, "size": size}}
    finally:
        await file.close()


@router.get("/{sha256}")
def download(sha256: str, db: Session = Depends(get_db), user=Depends(get_current_user)):
    path = config.FILES_DIR / sha256
    if not path.is_file():
        raise HTTPException(status_code=404, detail="文件不存在")
    mime = "application/octet-stream"
    row = db.query(models.File).filter(models.File.sha256 == sha256).first()
    if row and row.mime:
        mime = row.mime
    return FileResponse(str(path), media_type=mime, filename=sha256)
