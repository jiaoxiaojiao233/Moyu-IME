"""Read-only checkout and handoff checks. Python 3.9+, standard library only."""
import re
import subprocess
import sys
from collections import Counter
from itertools import combinations
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[1]
STATUS = "docs/00-project/CURRENT_STATUS.md"
ACTIVE = "docs/progress/active"
FIELDS = ("负责人", "状态", "基线", "写入", "进展", "验证", "下一步")


def read(path):
    return path.read_text(encoding="utf-8-sig")


def version(source):
    name = re.search(r"""(?m)^\s*versionName\s+['"]([^'"]+)['"]""", source)
    code = re.search(r"(?m)^\s*versionCode\s+(\d+)\b", source)
    if not name or not code:
        raise ValueError("无法解析 app/build.gradle 中的 versionName 和 versionCode")
    return name[1], code[1]


def git_summary(root, current):
    def git(*args):
        return subprocess.check_output(
            ["git", "--no-optional-locks", *args], cwd=root, stderr=subprocess.PIPE
        ).decode("utf-8", errors="replace").rstrip("\n")

    try:
        if Path(git("rev-parse", "--show-toplevel")).resolve() != root.resolve():
            return ["当前目录不是 Git 根目录，跳过 HEAD 和改动统计。"]
        head = git("rev-parse", "--short", "HEAD")
        branch = git("branch", "--show-current") or "detached"
        base = version(git("show", "HEAD:app/build.gradle"))
        changes = git("status", "--porcelain=v1", "-z", "--no-renames", "-uall")
    except (OSError, subprocess.CalledProcessError, ValueError):
        return ["无法核对 Git 基线，请检查 Git 或确认源码归档版本。"]
    rows = [s for s in changes.split("\0") if s]
    new = sum(s.startswith("??") for s in rows)
    groups = Counter(s[3:].partition("/")[0] if "/" in s else "根目录" for s in rows)
    result = [f"HEAD {branch} {head} · {base[0]} ({base[1]})",
              f"已跟踪变更 {len(rows)-new}，未跟踪 {new}（不含忽略文件）"]
    if groups:
        result.append("涉及 " + " ".join(f"{k}={n}" for k, n in sorted(groups.items())))
    if base != current or rows:
        result.append("注意：HEAD 与工作区有差异。新 worktree 不会带入未提交内容。")
    return result


def check_cards(root):
    claims, errors = {}, []
    for path in sorted((root / ACTIVE).glob("*.md")):
        fields = {}
        for line in read(path).splitlines():
            key, sep, value = line.removeprefix("- ").partition("：")
            if sep and key in FIELDS:
                if key in fields:
                    errors.append(f"{path.name} 重复字段 {key}")
                fields[key] = value.strip()
        missing = [k for k in FIELDS if not fields.get(k)]
        if missing:
            errors.append(f"{path.name} 缺少 {', '.join(missing)}")
        if fields.get("状态") not in ("进行中", "待接手", "阻塞"):
            errors.append(f"{path.name} 状态无效，已完成的卡请归档")
        scopes = []
        for raw in fields.get("写入", "").split("|"):
            raw = raw.strip()
            scope = PurePosixPath(raw.casefold())
            if (not scope.parts or scope.is_absolute() or ".." in scope.parts
                    or any(c in raw for c in "\\:*?[]")):
                errors.append(f"{path.name} 写入范围应为仓库相对路径，使用 / 分隔")
            else:
                scopes.append(scope)
        claims[path.name] = scopes
        print(f"{path.name} · {fields.get('负责人')} · {fields.get('状态')} · {fields.get('写入')}")
    for a, b in combinations(claims, 2):
        for x in claims[a]:
            for y in claims[b]:
                if x == y or x in y.parents or y in x.parents:
                    errors.append(f"写入范围重叠 {a} ({x}) 与 {b} ({y})")
    if not claims:
        print("无已登记的活动任务")
    return errors


def check_docs(root, current):
    name, code = current
    status = read(root / STATUS)
    errors = []
    if f"· {name}（versionCode {code}）" not in status.partition("\n")[0]:
        errors.append(f"{STATUS} 首行与 app/build.gradle 不一致")
    report = re.search(r"\[验证记录\]\((\.\./04-testing/[\w.-]+\.md)\)", status)
    if not report:
        errors.append("当前状态缺少指向 docs/04-testing 的验证记录")
    else:
        path = (root / STATUS).parent / report[1]
        if not path.is_file() or not re.search(
                rf"^# .*{re.escape(name)}(?![\w.-])", read(path)):
            errors.append("验证记录缺失或标题版本不符")
    for doc in ["AGENTS.md", "README.md", "docs/README.md", STATUS,
                "docs/00-project/ROADMAP.md", "docs/00-project/COLLABORATION.md"]:
        path = root / doc
        for link in re.findall(r"\]\(([^)]+)\)", read(path)):
            if link.startswith(("#", "https://", "http://")):
                continue
            if not (path.parent / link.split("#")[0]).exists():
                errors.append(f"{doc} 链接失效 {link}")
    return errors


def check(root):
    current = version(read(root / "app/build.gradle"))
    print(f"工作区 {current[0]} ({current[1]})")
    print(*git_summary(root, current), sep="\n")
    modules = re.findall(r"""['"]:([\w-]+)['"]""", read(root / "settings.gradle"))
    print("模块 " + ", ".join(modules))
    errors = [f"缺少 {m}/build.gradle" for m in modules if not (root / m / "build.gradle").is_file()]
    if not modules:
        errors.append("未从 settings.gradle 识别模块")
    return errors + check_docs(root, current) + check_cards(root)


if __name__ == "__main__":
    if sys.platform == "win32":
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stderr.reconfigure(encoding="utf-8")
    try:
        problems = check(ROOT)
    except (OSError, ValueError) as exc:
        problems = [str(exc)]
    for problem in problems:
        print("错误：" + problem, file=sys.stderr)
    sys.exit(1 if problems else 0)
