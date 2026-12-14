"""Offline promotion tests: fake credentials and HTTP session, never Play API calls."""

import os
from pathlib import Path
import sys
import unittest
from unittest.mock import MagicMock, mock_open, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from play_store_promote import main, validate_version_code


def response(payload=None, status=200):
    result = MagicMock(status_code=status, text="test response")
    result.json.return_value = payload or {}
    if status >= 400:
        result.raise_for_status.side_effect = RuntimeError("HTTP failure")
    return result


class PlayStorePromoteTest(unittest.TestCase):
    def setUp(self):
        self.session = MagicMock()
        self.session.post.side_effect = [response({"id": "edit1"}), response()]
        self.session.put.return_value = response()
        self.session.get.return_value = response({"releases": [{
            "name": "4.79.0.1", "versionCodes": [123, "124"], "status": "draft",
            "releaseNotes": [{"language": "en-US", "text": "Weekly improvements."}],
        }]})
        auth = MagicMock()
        auth.AuthorizedSession.return_value = self.session
        self.enterContext(patch.dict(sys.modules, {
            "google": MagicMock(), "google.oauth2": MagicMock(),
            "google.auth": MagicMock(), "google.auth.transport": MagicMock(),
            "google.auth.transport.requests": auth,
        }))
        self.enterContext(patch.dict(os.environ, {
            "PACKAGE_NAME": "example.demo", "SOURCE_TRACK": "internal",
            "TARGET_TRACK": "production", "VERSION_CODE": "123",
            "SERVICE_ACCOUNT_JSON": "{}", "ALLOW_AAB_FALLBACK": "false",
        }, clear=True))

    def test_promotes_only_requested_code_and_copies_name_notes_and_priority(self):
        main()
        payload = self.session.put.call_args.kwargs["json"]
        self.assertEqual(payload, {"releases": [{
            "name": "4.79.0.1", "versionCodes": ["123"], "status": "completed",
            "releaseNotes": [{"language": "en-US", "text": "Weekly improvements."}],
            "inAppUpdatePriority": 3,
        }]})
        self.assertTrue(self.session.get.call_args.args[0].endswith("/tracks/internal"))
        self.assertTrue(self.session.put.call_args.args[0].endswith("/tracks/production"))
        self.assertEqual(self.session.post.call_count, 2)
        self.assertTrue(self.session.post.call_args.args[0].endswith(":commit"))
        self.session.delete.assert_not_called()

    def test_code_never_uploaded_fails_and_rolls_back_without_upload(self):
        self.session.get.side_effect = [response({"releases": [{"versionCodes": [999]}]}),
                                        response({"bundles": [{"versionCode": 999}]})]
        with self.assertRaisesRegex(ValueError, "never uploaded"):
            main()
        self.session.put.assert_not_called()
        self.assertEqual(self.session.post.call_count, 1)
        self.session.delete.assert_called_once()

    def test_code_replaced_on_internal_is_promoted_from_the_library(self):
        os.environ["VERSION_NAME"] = "4.79.0.1"
        self.session.get.side_effect = [response({"releases": [{"versionCodes": [999]}]}),
                                        response({"bundles": [{"versionCode": 123}, {"versionCode": 999}]})]
        with patch("os.path.isfile", return_value=True), \
             patch("builtins.open", mock_open(read_data="Weekly improvements.")):
            main()
        self.assertEqual(self.session.put.call_args.kwargs["json"], {"releases": [{
            "name": "4.79.0.1", "versionCodes": ["123"], "status": "completed",
            "releaseNotes": [{"language": "en-US", "text": "Weekly improvements."}],
            "inAppUpdatePriority": 3,
        }]})
        self.assertEqual(self.session.post.call_count, 2)

    def test_library_promotion_carries_every_written_locale(self):
        os.environ["VERSION_NAME"] = "4.79.0.10"
        self.session.get.side_effect = [response({"releases": [{"versionCodes": [999]}]}),
                                        response({"bundles": [{"versionCode": 123}, {"versionCode": 999}]})]
        with patch("os.path.isfile", return_value=True), \
             patch("os.path.isdir", return_value=True), \
             patch("os.listdir", return_value=["whatsnew-fr-FR", "whatsnew-en-US"]), \
             patch("builtins.open", mock_open(read_data="Notes.")):
            main()
        notes = self.session.put.call_args.kwargs["json"]["releases"][0]["releaseNotes"]
        self.assertEqual(notes, [{"language": "en-US", "text": "Notes."},
                                 {"language": "fr-FR", "text": "Notes."}])

    def test_failed_commit_rolls_back_and_propagates_error(self):
        self.session.post.side_effect = [response({"id": "edit1"}), response(status=403)]
        with self.assertRaisesRegex(RuntimeError, "HTTP failure"):
            main()
        self.session.delete.assert_called_once()

    def test_existing_build_path_retains_direct_upload_fallback(self):
        os.environ.update(ALLOW_AAB_FALLBACK="true", VERSION_NAME="4.79.0")
        self.session.get.return_value = response({"releases": []})
        self.session.post.side_effect = [
            response({"id": "edit1"}), response({"id": "edit2"}),
            response({"versionCode": 123}), response(),
        ]
        with patch("glob.glob", return_value=["aab/test.aab"]), \
             patch("os.path.getsize", return_value=42), patch("builtins.open", mock_open(read_data=b"bundle")):
            with self.assertRaises(SystemExit) as result:
                main()
        self.assertEqual(result.exception.code, 0)
        self.assertEqual(self.session.post.call_count, 4)
        self.assertIn("/bundles?uploadType=media", self.session.post.call_args_list[2].args[0])
        self.assertEqual(self.session.put.call_args.kwargs["json"]["releases"][0]["versionCodes"], ["123"])

    def test_invalid_codes_fail_before_authentication(self):
        for value in ("", "0", "-1", "1.2", "123\n", "$(id)", "2100000001"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                os.environ["VERSION_CODE"] = value
                main()
        self.session.post.assert_not_called()
        self.assertEqual(validate_version_code("2100000000"), 2100000000)


if __name__ == "__main__":
    unittest.main()
