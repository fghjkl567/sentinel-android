"""Cross-check component inventory and local links without making network requests."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"


class DocumentationTest(unittest.TestCase):
    def test_components_exist_or_are_marked_as_planned(self):
        source_roots = [ROOT / "app/src/main", *(ROOT / "core").glob("*/src/main")]
        names = {path.stem for root in source_roots if root.exists() for path in root.rglob("*.kt")}
        for doc in (DOCS / "ARCHITECTURE.md", DOCS / "ARCHITECTURE.en.md"):
            rows = re.findall(r"^\| `(\w+)` (.*)$", doc.read_text(encoding="utf-8"), re.M)
            self.assertTrue(rows)
            for name, row in rows:
                with self.subTest(file=doc.name, component=name):
                    self.assertTrue(name in names or "[план]" in row or "[planned]" in row)

    def test_decision_registers_match(self):
        def decisions(name):
            text = (DOCS / name).read_text(encoding="utf-8")
            return re.findall(r"^\| (ADR-\d+) \| [^|]+ \| ([A-Z]+) \|", text, re.M)

        entries = decisions("ARCHITECTURE_DECISIONS.md")
        self.assertTrue(entries)
        self.assertEqual(entries, decisions("ARCHITECTURE_DECISIONS.en.md"))
        self.assertEqual(len(entries), len({key for key, _ in entries}))

    def test_relative_links(self):
        for doc in [*ROOT.glob("README*.md"), *DOCS.rglob("*.md")]:
            for link in re.findall(r"\]\(([^)#]+)", doc.read_text(encoding="utf-8")):
                if not link.startswith(("https://", "http://", "mailto:")):
                    with self.subTest(file=doc.name, link=link):
                        self.assertTrue((doc.parent / link).exists())


if __name__ == "__main__":
    unittest.main()
