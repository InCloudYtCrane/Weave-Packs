"""用真正的 SQLite 打开我们自己写的 .db，验证二进制格式没有自说自话。

单测只能证明"写出去再读回来一致"——两边用同一套假设，一起错也会自洽。
这个脚本是外部裁判：它让 libsqlite3 自己解析文件，所以能抓出格式细节上的错误。

用法：
    python docs/sqlite-verify.py build/sqlite-sample/sample.db
"""
import sqlite3
import sys

def main(path):
    con = sqlite3.connect(path)
    ok = True

    tables = sorted(r[0] for r in con.execute(
        "select name from sqlite_master where type='table' order by name"))
    print("tables:", tables)
    if tables != ["pack_files", "profiles"]:
        ok = False

    rows = con.execute("select id, name, created_at, hash_algo from profiles order by id").fetchall()
    print("profiles:", len(rows), rows[0] if rows else None)
    if len(rows) != 2 or rows[0][1] != "生存整合包" or rows[0][3] != "sha256-content-v1":
        ok = False

    count = con.execute("select count(*) from pack_files").fetchone()[0]
    print("pack_files rows:", count)
    if count != 41:
        ok = False

    big = con.execute("select data from pack_files where relative_path='assets/big.bin'").fetchone()[0]
    print("big blob bytes:", len(big))
    if len(big) != 70000:
        ok = False

    # 完整性检查：SQLite 自己的校验器会真的把每一页读一遍
    check = con.execute("pragma integrity_check").fetchone()[0]
    print("integrity_check:", check)
    if check != "ok":
        ok = False

    total = con.execute("select sum(length(data)) from pack_files").fetchone()[0]
    print("total payload bytes:", total)

    con.close()
    print("RESULT:", "OK" if ok else "MISMATCH")
    return 0 if ok else 1

if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
