#!/usr/bin/env python3
"""Exercise the release verifier with deterministic mock signing-tool output."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

VERIFIER = Path(__file__).with_name("verify_release.sh").resolve()
DIGEST = hashlib.sha256(b"test certificate").hexdigest()
WRONG = "0" * 64

class ReleaseVerifierTest(unittest.TestCase):
    def run_case(self, report, *, apk_rc=0, aab_rc=0, missing=False):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            sdk = root / "sdk"
            bin_dir = root / "bin"
            bin_dir.mkdir()
            signer = sdk / "build-tools/36.0.0/apksigner"
            signer.parent.mkdir(parents=True)
            tools = {
                signer: '#!/bin/sh\nprintf "%s\\n" "$MOCK_REPORT"\nexit "$APK_RC"\n',
                bin_dir / "keytool": "#!/bin/sh\nprintf 'test certificate'\n",
                bin_dir / "jarsigner": '#!/bin/sh\nexit "$AAB_RC"\n',
            }
            for path, content in tools.items():
                path.write_text(content)
                path.chmod(0o755)
            for relative in ("app/build/outputs/apk/release/test.apk",
                             "app/build/outputs/bundle/release/test.aab"):
                path = root / relative
                path.parent.mkdir(parents=True)
                if not missing or path.suffix != ".aab":
                    path.write_bytes(b"test")
            env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ["PATH"],
                       ANDROID_HOME=str(sdk), ANDROID_KEYSTORE_PATH=str(root / "test.jks"),
                       ANDROID_KEYSTORE_PASSWORD="test-only", ANDROID_KEY_ALIAS="test",
                       MOCK_REPORT=report, APK_RC=str(apk_rc), AAB_RC=str(aab_rc))
            return subprocess.run(["bash", str(VERIFIER)], cwd=root, env=env,
                                  capture_output=True, text=True).returncode

    def test_legacy_and_scheme_specific_formats(self):
        for signer in ("Signer #1", "V2 Signer:", "V3.1 Signer:"):
            with self.subTest(signer=signer):
                self.assertEqual(self.run_case(
                    f"Number of signers: 1\n{signer} certificate SHA-256 digest: {DIGEST}"), 0)

    def test_same_certificate_in_multiple_schemes(self):
        self.assertEqual(self.run_case(
            f"Number of signers: 1\nV1 Signer: certificate SHA-256 digest: {DIGEST}\n"
            f"V2 Signer: certificate SHA-256 digest: {DIGEST.upper()}"), 0)

    def test_rejects_mismatches_and_unknown_output(self):
        for report in (
            f"Number of signers: 1\nV2 Signer: certificate SHA-256 digest: {WRONG}",
            f"Number of signers: 1\nV2 Signer: certificate SHA-256 digest: {DIGEST}\n"
            f"V1 Signer: certificate SHA-256 digest: {WRONG}",
            f"Number of signers: 2\nSigner #1 certificate SHA-256 digest: {DIGEST}",
            f"Number of signers: 1\nUnknown signer: certificate SHA-256 digest: {DIGEST}",
            f"V2 Signer: certificate SHA-256 digest: {DIGEST}",
        ):
            with self.subTest(report=report):
                self.assertNotEqual(self.run_case(report), 0)

    def test_rejects_unrecognized_certificate_alongside_expected_signer(self):
        for label in ("Unknown signer:", "Signer #2", "V2 Signer #2:"):
            with self.subTest(label=label):
                report = (f"Number of signers: 1\nSigner #1 certificate SHA-256 digest: {DIGEST}\n"
                          f"{label} certificate SHA-256 digest: {DIGEST}")
                self.assertNotEqual(self.run_case(report), 0)

    def test_rejects_tool_failure_and_missing_artifact(self):
        report = f"Number of signers: 1\nV2 Signer: certificate SHA-256 digest: {DIGEST}"
        self.assertNotEqual(self.run_case(report, apk_rc=1), 0)
        self.assertNotEqual(self.run_case(report, aab_rc=1), 0)
        self.assertNotEqual(self.run_case(report, missing=True), 0)

if __name__ == "__main__":
    unittest.main()
