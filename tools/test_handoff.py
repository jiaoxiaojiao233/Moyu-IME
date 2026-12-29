"""Synthetic checkout fixtures. Do not touch live task cards or Git state."""
import io
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import patch

import handoff


class HandoffTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.write("app/build.gradle", "versionName '1.0'\nversionCode 1")
        self.write("settings.gradle", "include ':app'")
        self.status = "# 示例 · 1.0（versionCode 1）\n[验证记录](../04-testing/example.md)"
        self.write(handoff.STATUS, self.status)
        self.write("docs/04-testing/example.md", "# 示例 1.0\n待验证")
        for name in ("AGENTS.md", "README.md", "docs/README.md",
                     "docs/00-project/ROADMAP.md", "docs/00-project/COLLABORATION.md"):
            self.write(name, "")

    def write(self, name, data):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(data, encoding="utf-8")

    def card(self, name, paths, state="进行中"):
        self.write(f"{handoff.ACTIVE}/{name}.md",
                   f"- 负责人：{name}\n- 状态：{state}\n- 写入：{paths}\n"
                   "- 基线：1.0\n- 进展：已登记\n- 验证：未开始\n- 下一步：检查")

    def problems(self):
        with redirect_stdout(io.StringIO()), patch.object(handoff, "git_summary", return_value=[]):
            return "\n".join(handoff.check(self.root))

    def test_clean_without_cards(self):
        self.assertEqual(self.problems(), "")

    def test_wrong_code_and_report(self):
        self.write(handoff.STATUS, self.status.replace("versionCode 1", "versionCode 2"))
        self.write("docs/04-testing/example.md", "# 示例 1.01")
        errors = self.problems()
        self.assertIn("首行", errors)
        self.assertIn("标题版本", errors)

    def test_broken_link_and_missing_module(self):
        self.write("README.md", "[交接](遗漏.md)")
        self.write("settings.gradle", "include ':app', ':keyboard'")
        errors = self.problems()
        self.assertIn("链接失效", errors)
        self.assertIn("keyboard/build.gradle", errors)

    def test_overlapping_scopes(self):
        self.card("甲", "app/src/ | docs/记录.md", "待接手")
        self.card("乙", "APP/src/main/Test.kt | docs/记录.md")
        self.assertEqual(self.problems().count("写入范围重叠"), 2)

    def test_distinct_scopes_and_archived_card(self):
        self.card("甲", "app/src/")
        self.card("乙", "app/srcTest/")
        self.write("docs/progress/done.md", "- 写入：app/")
        self.assertEqual(self.problems(), "")

    def test_incomplete_and_invalid_cards(self):
        self.write(f"{handoff.ACTIVE}/未完.md", "- 状态：阻塞")
        self.card("错误", "../other", "已完成")
        errors = self.problems()
        for expected in ("缺少", "相对路径", "归档"):
            self.assertIn(expected, errors)

    @patch("handoff.subprocess.check_output")
    def test_dirty_git_baseline(self, git):
        git.side_effect = [str(self.root).encode(), b"abc123", b"main",
                           b"versionName '0.9'\nversionCode 0", b" M app/a\0?? docs/b\0"]
        summary = "\n".join(handoff.git_summary(self.root, ("1.0", "1")))
        for expected in ("0.9", "未跟踪 1", "app=1", "docs=1", "worktree"):
            self.assertIn(expected, summary)
