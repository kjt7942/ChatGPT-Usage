import unittest

from claude_usage_collector import merge

NOW = 1_000


def window(used, resets_at):
    return {"used_percentage": float(used), "resets_at": resets_at}


class MergeTest(unittest.TestCase):
    def test_stale_session_does_not_lower_usage(self):
        result = merge({"five_hour": window(40, 2000)}, {"five_hour": window(10, 2000)}, NOW)
        self.assertEqual(window(40, 2000), result["five_hour"])

    def test_new_window_replaces_old(self):
        result = merge({"five_hour": window(90, 2000)}, {"five_hour": window(3, 3000)}, NOW)
        self.assertEqual(window(3, 3000), result["five_hour"])

    def test_missing_window_is_kept_until_reset(self):
        previous = {"seven_day": window(20, 2000), "five_hour": window(50, 900)}
        self.assertEqual({"seven_day": window(20, 2000)}, merge(previous, {}, NOW))


if __name__ == "__main__":
    unittest.main()
