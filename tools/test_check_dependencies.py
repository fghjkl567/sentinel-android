"""Offline regression checks for the optional OSV inventory scanner."""
import io
import json
import unittest
from unittest.mock import patch

from check_dependencies import query


class ScanTest(unittest.TestCase):
    def setUp(self):
        self.row = dict(name="example:public", version="1.0", scopes=["build"])

    @patch("urllib.request.urlopen")
    def test_only_coordinates_are_transmitted(self, post):
        post.return_value = io.BytesIO(b'{"results":[{"vulns":[{"id":"test-id"}]}]}')
        query([self.row])
        self.assertEqual(self.row["ids"], ["test-id"])
        self.assertEqual(json.loads(post.call_args.args[0].data), {
            "queries": [{"package": {"ecosystem": "Maven", "name": "example:public"}, "version": "1.0"}]
        })

    @patch("urllib.request.urlopen")
    def test_partial_responses_are_not_reported_as_clean(self, post):
        for result in ([], [{"next_page_token": "more"}]):
            post.return_value = io.BytesIO(json.dumps({"results": result}).encode())
            with self.assertRaises(RuntimeError):
                query([self.row])
            self.assertNotIn("ids", self.row)


if __name__ == "__main__":
    unittest.main()
