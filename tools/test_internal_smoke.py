"""Device-free regressions for the emulator smoke script."""
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, patch


class SmokeTest(unittest.TestCase):
    def setUp(self):
        # Load the helpers only. The remainder installs the APK on a device.
        script = Path(__file__).with_name("internal_smoke.py")
        helpers, marker, _ = script.read_text().partition('\nassert adb("shell", "getprop"')
        self.assertTrue(marker)
        self.env = {}
        with patch.object(sys, "argv", [str(script), "unused.apk", "29"]), patch.object(sys, "excepthook"):
            exec(compile(helpers, str(script), "exec"), self.env)

    @patch("time.sleep")
    def test_failed_dump_does_not_read_previous_screen(self, _sleep):
        adb = Mock(side_effect=["", "UI hierchary dumped to: /sdcard/sentinel-smoke.xml",
                                '<hierarchy><node package="dev.sentinel.android" text="new"/></hierarchy>'])
        self.env["adb"] = adb
        self.assertEqual("new", self.env["dump"]()[0]["text"])
        self.assertEqual("uiautomator", adb.call_args_list[1].args[1])

    @patch("time.sleep")
    def test_scrolls_control_clear_of_navigation_bar_before_tapping(self, _sleep):
        adb = Mock()
        button = {"text": "Refresh device profile", "bounds": "[40,1830][1040,1920]"}
        self.env.update(adb=adb, dump=lambda: [dict(button, bounds="[40,1330][1040,1420]")])
        self.env["tap"](button)
        self.assertEqual("swipe", adb.call_args_list[0].args[2])
        adb.assert_called_with("shell", "input", "tap", "540", "1375")

    @patch("time.sleep")
    def test_scrolls_control_out_from_under_status_bar(self, _sleep):
        adb = Mock()
        button = {"text": "Refresh cell information", "bounds": "[344,0][737,42]"}
        self.env.update(adb=adb, dump=lambda: [dict(button, bounds="[344,500][737,542]")])
        self.env["tap"](button)
        self.assertEqual("swipe", adb.call_args_list[0].args[2])
        adb.assert_called_with("shell", "input", "tap", "540", "521")

    @patch("time.sleep")
    def test_overview_button_does_not_match_description(self, _sleep):
        button = {"text": "Overview"}
        screens = [[{"text": "Overview · technical data is available in detailed mode."}], [button]]
        self.env.update(adb=Mock(), dump=Mock(side_effect=screens))
        self.assertEqual(button, self.env["seek"]("Overview", toward_top=True, exact=True))


if __name__ == "__main__":
    unittest.main()
