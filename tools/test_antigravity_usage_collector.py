import unittest

from antigravity_usage_collector import convert


def report(*buckets):
    return {"command": {"data": {"groups": [{"name": "Gemini Models", "buckets": list(buckets)}]}}}


class ConvertTest(unittest.TestCase):
    def test_converts_remaining_fraction_to_used_percentage(self):
        result = convert(report(
            {"window": "weekly", "remaining_fraction": 0.75, "reset_time": "1970-01-01T01:00:00Z"},
        ), 5)
        self.assertEqual({"used_percentage": 25.0, "resets_at": 3600}, result["groups"][0]["seven_day"])

    def test_missing_fraction_is_not_reported_as_full(self):
        with self.assertRaises(ValueError):
            convert(report({"window": "weekly", "reset_time": "1970-01-01T01:00:00Z"}), 5)


if __name__ == "__main__":
    unittest.main()
