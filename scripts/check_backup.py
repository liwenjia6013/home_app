#!/usr/bin/env python3
import json
import sys
import zipfile

REQUIRED = ["schema", "app", "savedAt", "property", "contracts", "certs", "updates",
            "notes", "members", "reminders", "bills"]
PROPERTY = ["name", "room", "area", "layout", "deliver", "certNo", "address"]
DOC = ["id", "name", "note", "date", "size", "file", "remind"]


def check(path):
    z = zipfile.ZipFile(path)
    names = z.namelist()
    assert "family.json" in names, "缺少 family.json"
    root = json.loads(z.read("family.json").decode("utf-8"))
    for k in REQUIRED:
        assert k in root, f"缺少字段 {k}"
    assert isinstance(root["schema"], int) and root["schema"] <= 2, root["schema"]
    assert root["app"] == "home.assistant", root["app"]
    for k in PROPERTY:
        assert k in root["property"], f"property 缺少 {k}"

    ids = set()
    files = set(names)
    docs = root["contracts"] + root["certs"]
    for d in docs:
        for k in DOC:
            assert k in d, f"{d.get('name')} 缺少 {k}"
        assert d["id"] not in ids, f"id 重复 {d['id']}"
        ids.add(d["id"])
        if d["file"]:
            assert d["file"] in files, f"{d['name']} 的原文件 {d['file']} 不在包里"
            assert z.getinfo(d["file"]).file_size == d["size"], f"{d['name']} 大小对不上"
    referenced = {d["file"] for d in docs if d["file"]}
    referenced |= {n.get("attachFile", "") for n in root["notes"] if n.get("attachFile")}
    for n in files:
        if n.startswith("docs/"):
            assert n in referenced, f"{n} 没有对应的档案记录"
    print(f"ok  {path}: schema={root['schema']} 合同={len(root['contracts'])} "
          f"证件={len(root['certs'])} 笔记={len(root['notes'])} 原文件={len([n for n in files if n.startswith('docs/')])}")


if __name__ == "__main__":
    for p in sys.argv[1:]:
        check(p)
